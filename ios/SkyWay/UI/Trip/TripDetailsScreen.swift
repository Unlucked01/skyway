import SwiftUI
import UniformTypeIdentifiers

struct TripDetailsRoute: View {
    let container: AppContainer
    @State private var viewModel: TripDetailsViewModel
    @State private var export: PNGExport?
    @State private var calendarFlight: Flight?
    @Environment(Router.self) private var router
    @Environment(ToastCenter.self) private var toasts
    @Environment(\.currentTab) private var tab
    @Environment(\.scenePhase) private var scenePhase

    private struct PNGExport {
        var document: PNGDocument
        var fileName: String
    }

    init(container: AppContainer, tripId: String) {
        self.container = container
        _viewModel = State(initialValue: container.tripViewModel(tripId))
    }

    var body: some View {
        TripDetailsScreen(state: viewModel.state, send: viewModel.send)
            .task { await viewModel.start() }
            .task {
                for await effect in viewModel.effects {
                    switch effect {
                    case .exportImage(let data, let fileName):
                        export = PNGExport(document: PNGDocument(data: data), fileName: fileName)
                    case .openCalendar(let flight): calendarFlight = flight
                    case .startLiveActivity(let trip):
                        toasts.show(container.liveActivities.start(for: trip) ? "Live Activity запущена" : "Live Activity недоступна")
                    case .showMessage(let text): toasts.show(text)
                    case .navigateBack: router.pop(in: tab)
                    }
                }
            }
            // Max brightness so another phone scans the QR easily; restored when leaving.
            .onAppear { ScreenBrightness.shared.boost() }
            .onDisappear { ScreenBrightness.shared.restore() }
            .onChange(of: scenePhase) { _, phase in
                if phase == .active { ScreenBrightness.shared.boost() } else { ScreenBrightness.shared.restore() }
            }
            // Data placement: the user chooses where the PNG goes.
            .fileExporter(
                isPresented: Binding(get: { export != nil }, set: { if !$0 { export = nil } }),
                document: export?.document,
                contentType: .png,
                defaultFilename: export?.fileName
            ) { result in
                switch result {
                case .success: viewModel.send(.imageSaved(success: true))
                case .failure(let error as CocoaError) where error.code == .userCancelled: break
                case .failure: viewModel.send(.imageSaved(success: false))
                }
            }
            .sheet(item: $calendarFlight) { flight in
                CalendarEventEditor(flight: flight) { saved in
                    calendarFlight = nil
                    if saved { toasts.show("Событие добавлено в календарь") }
                }
                .ignoresSafeArea()
            }
    }
}

/// Mockup "Поездка + QR": the big QR is the hero, then actions and the saved snapshot.
struct TripDetailsScreen: View {
    let state: TripDetailsState
    let send: (TripDetailsEvent) -> Void
    @State private var confirmDelete = false

    var body: some View {
        Group {
            switch state {
            case .loading:
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            case .notFound:
                ContentUnavailableView {
                    Label("Поездка не найдена", systemImage: "suitcase")
                } description: {
                    Text("Поездка не найдена. Возможно, она удалена.")
                } actions: {
                    Button("Назад") { send(.backTapped) }
                }
            case .content(let content):
                list(content)
            }
        }
        .background(Palette.background)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
    }

    private func list(_ content: TripDetailsContent) -> some View {
        let flight = content.trip.flight
        return List {
            Section {
                QRCard(content: content)
                    .listRowInsets(EdgeInsets(top: 20, leading: 16, bottom: 16, trailing: 16))
                    .staggered(0)
            }
            Section {
                TripActions(content: content, send: send)
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
                    .staggered(1)
            }
            Section {
                LabeledContent("Цена при сохранении") { Text(flight.priceLabel).monospacedDigit() }
                if let latest = content.latestPrice {
                    LabeledContent("В последнем поиске") {
                        HStack(spacing: 6) {
                            Text(Format.rubles(latest.priceMinor)).monospacedDigit()
                            if let change = content.priceChangeMinor, change != 0 {
                                Tag(text: change > 0 ? "+\(Format.rubles(change))" : "−\(Format.rubles(-change))", style: change > 0 ? .red : .green)
                            }
                        }
                    }
                }
                if let aircraft = flight.aircraftShortLabel {
                    LabeledContent("Самолёт", value: aircraft)
                }
                LabeledContent("Статус", value: content.isImported ? "Из QR, не сверялась с источником" : "План, билет не куплен")
                LabeledContent("Добавлена", value: "\(Format.deviceDayMonth(content.trip.createdAt)) · \(content.isImported ? "из QR" : "из поиска")")
            }
            .foregroundStyle(Palette.label)
            .staggered(2)
            Section {
                Button("Удалить поездку", role: .destructive) { confirmDelete = true }
                    .frame(maxWidth: .infinity)
                    .foregroundStyle(Palette.redInk)
            }
            .staggered(3)
        }
        .listStyle(.insetGrouped)
        .listSectionSpacing(20)
        .contentMargins(.top, 6, for: .scrollContent)
        .navigationTitle(flight.routeLabel)
        .toolbar {
            ToolbarItem(placement: .principal) {
                VStack(spacing: 2) {
                    Text(flight.routeLabel).font(.headline).lineLimit(1)
                    if let days = content.daysUntil { Tag(text: Format.daysUntil(days), height: 18, fontSize: 11) }
                }
                .accessibilityElement(children: .combine)
            }
            #if DEBUG
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button("Запустить Live Activity", systemImage: "timer") { send(.startLiveActivity) }
                } label: {
                    Image(systemName: "ellipsis.circle")
                }
                .accessibilityLabel("Отладка")
            }
            #endif
        }
        .confirmationDialog("Удалить поездку?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Удалить", role: .destructive) { send(.deleteConfirmed) }
            Button("Отмена", role: .cancel) {}
        } message: {
            Text("Удалится только запись на этом устройстве. Напоминания о вылете отменятся.")
        }
    }
}

/// White QR tile (scans in dark mode too) with the date, times and route under it.
private struct QRCard: View {
    let content: TripDetailsContent
    @State private var revealed = false

    var body: some View {
        let flight = content.trip.flight
        VStack(spacing: 14) {
            Group {
                if let qr = content.qr {
                    Image(uiImage: qr)
                        .interpolation(.none)
                        .resizable()
                        .scaledToFit()
                } else {
                    Image(systemName: "qrcode").resizable().scaledToFit().foregroundStyle(.black.opacity(0.2))
                }
            }
            .frame(width: 216, height: 216)
            .padding(12)
            .background(.white, in: .rect(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(.black.opacity(0.1), lineWidth: 0.5))
            .shadow(color: .black.opacity(0.06), radius: 5, y: 2)
            .scaleEffect(revealed ? 1 : 0.94)
            .opacity(revealed ? 1 : 0)
            .accessibilityElement()
            .accessibilityLabel("QR-код поездки \(flight.routeLabel)")
            .accessibilityAddTraits(.isImage)
            VStack(spacing: 2) {
                Text("\(flight.departureDayLabel) · \(flight.timesLabel)")
                    .fontWeight(.semibold)
                    .monospacedDigit()
                Text("\(flight.origin.iata) → \(flight.destination.iata) · \(flight.airline) \(flight.flightNumber) · \(flight.durationLabel)")
                    .font(.footnote)
                    .foregroundStyle(Palette.label2)
            }
            .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .onAppear {
            withAnimation(.emphasized(0.55).delay(0.15)) { revealed = true }
        }
    }
}

/// Three tonal tiles: Поделиться (ShareLink), Сохранить PNG (.fileExporter), В календарь (EventKit).
private struct TripActions: View {
    let content: TripDetailsContent
    let send: (TripDetailsEvent) -> Void

    var body: some View {
        HStack(spacing: 8) {
            ShareLink(
                item: TripShareImage(trip: content.trip),
                preview: SharePreview("План поездки SkyWay", image: Image(uiImage: content.qr ?? UIImage()))
            ) {
                tile("Поделиться", "square.and.arrow.up")
            }
            Button { send(.saveImage) } label: { tile("Сохранить PNG", "arrow.down.doc") }
                .disabled(content.isExporting)
            Button { send(.addToCalendar) } label: { tile("В календарь", "calendar.badge.plus") }
        }
        .buttonStyle(ActionTileStyle())
    }

    private func tile(_ title: String, _ icon: String) -> some View {
        VStack(spacing: 5) {
            Image(systemName: icon).font(.system(size: 20, weight: .medium))
            Text(title).font(.system(size: 12, weight: .semibold))
        }
    }
}

private struct ActionTileStyle: ButtonStyle {
    @Environment(\.accent) private var accent

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .foregroundStyle(accent.ink)
            .frame(maxWidth: .infinity, minHeight: 62)
            .background(accent.fill, in: .rect(cornerRadius: 12))
            .scaleEffect(configuration.isPressed ? 0.96 : 1)
            .animation(.emphasized(0.2), value: configuration.isPressed)
    }
}

#if DEBUG
private func previewTrip(_ trip: SavedTrip) -> TripDetailsState {
    .content(TripDetailsContent(
        trip: trip, qr: QRCode.image(for: trip),
        latestPrice: CachedPrice(priceMinor: 790_000, fetchedAt: "2026-11-06T11:32:00Z"), daysUntil: 14
    ))
}

#Preview("Поездка — светлая") {
    NavigationStack { TripDetailsScreen(state: previewTrip(PreviewData.trip), send: { _ in }) }
}

#Preview("Поездка — тёмная") {
    NavigationStack { TripDetailsScreen(state: previewTrip(PreviewData.trip), send: { _ in }) }
        .preferredColorScheme(.dark)
}

#Preview("Поездка из QR") {
    NavigationStack { TripDetailsScreen(state: previewTrip(PreviewData.importedTrip), send: { _ in }) }
}
#endif
