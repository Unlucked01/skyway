import SwiftUI

struct TripsRoute: View {
    @State private var viewModel: TripsViewModel
    @Environment(Router.self) private var router
    @Environment(ToastCenter.self) private var toasts
    @Environment(\.currentTab) private var tab

    init(container: AppContainer) {
        _viewModel = State(initialValue: container.tripsViewModel())
    }

    var body: some View {
        TripsScreen(state: viewModel.state, send: viewModel.send)
            .task { await viewModel.start() }
            .task {
                for await effect in viewModel.effects {
                    switch effect {
                    case .openTrip(let id): router.push(.trip(id), in: tab)
                    case .showUndo:
                        toasts.show("Поездка удалена", actionTitle: "Отменить") { [viewModel] in viewModel.send(.undoDelete) }
                    case .showMessage(let text): toasts.show(text)
                    case .openSearch: router.select(.search)
                    case .openScanner: router.select(.scanner)
                    }
                }
            }
    }
}

/// Mockups "Поездки" and "Свайп": nearest trip hero, "Дальше", "Прошедшие", swipe to delete.
struct TripsScreen: View {
    let state: TripsState
    let send: (TripsEvent) -> Void
    @Environment(\.zoomNamespace) private var zoom

    var body: some View {
        Group {
            switch state {
            case .loading:
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            case .empty:
                ContentUnavailableView {
                    Label("Поездок пока нет", systemImage: "suitcase")
                } description: {
                    Text("Сохраните рейс из поиска или добавьте поездку по QR-коду друга.")
                } actions: {
                    Button("Найти рейсы") { send(.findFlightsTapped) }.buttonStyle(.borderedProminent)
                    Button("Сканировать QR") { send(.scanTapped) }
                }
            case .content(let upcoming, let past, let nearestDaysUntil):
                list(upcoming: upcoming, past: past, nearestDaysUntil: nearestDaysUntil)
            }
        }
        .background(Palette.background)
        .navigationTitle("Поездки")
        .navigationBarTitleDisplayMode(.large)
    }

    private func list(upcoming: [SavedTrip], past: [SavedTrip], nearestDaysUntil: Int?) -> some View {
        List {
            if let nearest = upcoming.first {
                Section {
                    hero(nearest, daysUntil: nearestDaysUntil)
                        .listRowInsets(EdgeInsets(top: 14, leading: 16, bottom: 14, trailing: 16))
                        .deletable { send(.delete(nearest.tripId)) }
                        .staggered(0)
                }
            }
            if upcoming.count > 1 {
                Section {
                    ForEach(Array(upcoming.dropFirst().enumerated()), id: \.element.tripId) { index, trip in
                        row(trip, tone: index % 2 == 0 ? .purple : .tint)
                            .staggered(index + 1)
                    }
                } header: { Text("Дальше").textCase(nil) }
            }
            if !past.isEmpty {
                Section {
                    ForEach(past) { trip in row(trip, tone: .muted) }
                } header: { Text("Прошедшие").textCase(nil) }
            }
        }
        .listStyle(.insetGrouped)
        .listSectionSpacing(.compact)
        .scrollContentBackground(.hidden)
        .animation(.emphasized(), value: upcoming.map(\.tripId) + past.map(\.tripId))
    }

    private func hero(_ trip: SavedTrip, daysUntil: Int?) -> some View {
        let flight = trip.flight
        return Button { send(.tripTapped(trip.tripId)) } label: {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("Ближайшая · \(flight.departureDayLabel)")
                        .font(.footnote)
                        .foregroundStyle(Palette.label2)
                    Spacer()
                    if let daysUntil { Tag(text: Format.daysUntil(daysUntil)) }
                }
                RouteTimes(flight: flight)
                Rectangle().fill(Palette.separator).frame(height: 0.5)
                HStack {
                    Text("\(flight.airline) \(flight.flightNumber) · \(flight.priceLabel)")
                        .font(.subheadline)
                        .monospacedDigit()
                        .lineLimit(1)
                    Spacer()
                    Label("QR", systemImage: "qrcode")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.tint)
                        .labelStyle(CompactLabelStyle())
                }
            }
            .foregroundStyle(Palette.label)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .zoomSource(ZoomID.trip(trip.tripId), in: zoom)
        .accessibilityLabel("Ближайшая поездка \(flight.routeLabel), открыть QR")
        .accessibilityIdentifier("trip-hero")
    }

    private func row(_ trip: SavedTrip, tone: DateTile.Tone) -> some View {
        let flight = trip.flight
        let isPast = tone == .muted
        return Button { send(.tripTapped(trip.tripId)) } label: {
            HStack(spacing: 12) {
                DateTile(flight: flight, tone: tone)
                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: 8) {
                        Text(flight.routeLabel).lineLimit(1)
                        Spacer(minLength: 4)
                        Text(flight.priceLabel).monospacedDigit().lineLimit(1)
                    }
                    HStack(spacing: 8) {
                        Text("\(flight.timesLabel) · \(flight.flightNumber)")
                            .font(.subheadline)
                            .monospacedDigit()
                            .foregroundStyle(Palette.label2)
                            .lineLimit(1)
                        if trip.isImported && !isPast { Tag(text: "из QR", systemImage: "qrcode") }
                    }
                }
                Image(systemName: "chevron.right")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(Palette.label3)
            }
            .foregroundStyle(isPast ? Palette.label2 : Palette.label)
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("trip-row")
        .zoomSource(ZoomID.trip(trip.tripId), in: zoom)
        .listRowInsets(EdgeInsets(top: 10, leading: 16, bottom: 10, trailing: 16))
        .alignmentGuide(.listRowSeparatorLeading) { _ in 52 }
        .deletable { send(.delete(trip.tripId)) }
    }
}

extension View {
    /// Trailing destructive swipe (full swipe deletes), mockup "Свайп: удалить".
    func deletable(_ action: @escaping () -> Void) -> some View {
        swipeActions(edge: .trailing, allowsFullSwipe: true) {
            Button(role: .destructive, action: action) {
                Label("Удалить", systemImage: "trash")
            }
            // The app-wide accent tint would otherwise turn the destructive action blue.
            .tint(.red)
        }
    }
}

#if DEBUG
#Preview("Поездки — светлая") {
    NavigationStack {
        TripsScreen(state: .content(upcoming: [PreviewData.trip, PreviewData.importedTrip, PreviewData.dubaiTrip], past: [PreviewData.pastTrip], nearestDaysUntil: 14), send: { _ in })
    }
}

#Preview("Поездки — тёмная") {
    NavigationStack {
        TripsScreen(state: .content(upcoming: [PreviewData.trip, PreviewData.importedTrip, PreviewData.dubaiTrip], past: [PreviewData.pastTrip], nearestDaysUntil: 14), send: { _ in })
    }
    .preferredColorScheme(.dark)
}

#Preview("Поездки — пусто") {
    NavigationStack { TripsScreen(state: .empty, send: { _ in }) }
}
#endif
