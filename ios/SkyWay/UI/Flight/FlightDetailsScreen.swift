import SwiftUI

struct FlightDetailsRoute: View {
    let container: AppContainer
    @State private var viewModel: FlightDetailsViewModel
    @State private var calendarFlight: Flight?
    @Environment(Router.self) private var router
    @Environment(ToastCenter.self) private var toasts
    @Environment(\.currentTab) private var tab

    init(container: AppContainer, flightId: String) {
        self.container = container
        _viewModel = State(initialValue: container.flightViewModel(flightId))
    }

    var body: some View {
        FlightDetailsScreen(state: viewModel.state, send: viewModel.send)
            .task { await viewModel.start() }
            .task {
                for await effect in viewModel.effects {
                    switch effect {
                    case .openTrip(let id): router.push(.trip(id), in: tab)
                    case .openCalendar(let flight): calendarFlight = flight
                    case .showMessage(let text): toasts.show(text)
                    case .requestNotificationPermission:
                        if await !container.requestNotificationPermission() {
                            toasts.show("Без уведомлений напоминаний о вылете не будет. Их можно включить в настройках iOS")
                        }
                    case .navigateBack: router.pop(in: tab)
                    }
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

/// Mockup "Рейс": big price, vertical route timeline, info rows with tiles, amenities, actions.
struct FlightDetailsScreen: View {
    let state: FlightDetailsState
    let send: (FlightDetailsEvent) -> Void

    var body: some View {
        Group {
            switch state {
            case .loading:
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            case .notFound:
                ContentUnavailableView {
                    Label("Рейс не найден", systemImage: "airplane.circle")
                } description: {
                    Text("Рейс не найден в сохранённых данных. Вернитесь к поиску.")
                } actions: {
                    Button("Назад") { send(.backTapped) }
                }
            case .content(let flight, let isFavorite, let pendingSave, let isSaving):
                content(flight, isFavorite: isFavorite)
                    .alert("Сохранить рейс?", isPresented: .constant(pendingSave != nil), presenting: pendingSave) { offer in
                        Button("Отмена", role: .cancel) { send(.dismissSave) }
                        Button("Сохранить") { send(.confirmSave) }.disabled(isSaving)
                    } message: { offer in
                        Text("\(offer.origin.iata) → \(offer.destination.iata) · \(offer.priceLabel)\nПлан поездки. Билет не приобретён")
                    }
            }
        }
        .background(Palette.background)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
    }

    private func content(_ flight: Flight, isFavorite: Bool) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                header(flight).staggered(0)
                timeline(flight).staggered(1)
                info(flight).padding(.top, 20).staggered(2)
                let chips = FlightDisplay.amenityChips(flight.amenities)
                if !chips.isEmpty {
                    FlowLayout(spacing: 6) {
                        ForEach(chips, id: \.self) { chip in AmenityChipView(chip: chip) }
                    }
                    .padding(EdgeInsets(top: 10, leading: 32, bottom: 0, trailing: 16))
                    .accessibilityElement(children: .combine)
                    .accessibilityLabel("Удобства на борту: \(chips.map(\.label).joined(separator: ", "))")
                    .staggered(3)
                }
            }
            .padding(.bottom, 16)
        }
        .safeAreaInset(edge: .bottom) { actions(flight) }
        .navigationTitle(flight.flightNumber)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { send(.toggleFavorite) } label: {
                    Image(systemName: isFavorite ? "heart.fill" : "heart")
                        .contentTransition(.symbolEffect(.replace))
                }
                .sensoryFeedback(.impact(weight: .light), trigger: isFavorite)
                .accessibilityLabel(isFavorite ? "Убрать из избранного" : "В избранное")
            }
        }
    }

    private func header(_ flight: Flight) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .center, spacing: 10) {
                Text(flight.priceLabel)
                    .font(.system(size: 34, weight: .bold))
                    .monospacedDigit()
                    .contentTransition(.numericText())
                Spacer()
                Tag(text: "прямой", height: 24, fontSize: 13)
            }
            Text("Цена на \(Format.deviceClock(flight.providerObservedAt ?? flight.fetchedAt)) · может измениться")
                .font(.footnote)
                .foregroundStyle(Palette.label2)
        }
        .padding(EdgeInsets(top: 4, leading: 16, bottom: 12, trailing: 16))
    }

    private func timeline(_ flight: Flight) -> some View {
        HStack(alignment: .top, spacing: 14) {
            VerticalRouteLine()
                .frame(width: 12)
                .padding(.top, 8)
                .padding(.bottom, 28)
            VStack(alignment: .leading, spacing: 0) {
                timeLine(flight.departureClock, flight.origin.iata)
                Text("\(placeLabel(flight.origin)) · \(flight.departureDayLabel)")
                    .font(.subheadline)
                    .foregroundStyle(Palette.label2)
                Label("В пути \(flight.durationLabel) · прямой", systemImage: "clock")
                    .font(.footnote)
                    .foregroundStyle(Palette.label2)
                    .labelStyle(CompactLabelStyle())
                    .padding(.vertical, 10)
                timeLine(flight.arrivalClock, flight.destination.iata)
                Text("\(placeLabel(flight.destination)) · \(flight.arrivalDayLabel)")
                    .font(.subheadline)
                    .foregroundStyle(Palette.label2)
            }
            Spacer(minLength: 0)
        }
        .padding(EdgeInsets(top: 14, leading: 16, bottom: 14, trailing: 16))
        .background(Palette.cell, in: .rect(cornerRadius: 10))
        .padding(.horizontal, 16)
        .fixedSize(horizontal: false, vertical: true)
        .accessibilityElement(children: .combine)
    }

    /// "Москва, Шереметьево" for "Москва · Шереметьево".
    private func placeLabel(_ airport: Airport) -> String {
        airport.airportName.map { "\(airport.shortCity), \($0)" } ?? airport.city
    }

    private func timeLine(_ time: String, _ iata: String) -> some View {
        (Text(time).font(.system(size: 22, weight: .semibold)) + Text(" \(iata)").font(.body).foregroundStyle(Palette.label2))
            .monospacedDigit()
    }

    private func info(_ flight: Flight) -> some View {
        VStack(spacing: 0) {
            InfoRow(tile: Palette.tileAirline, icon: "airplane", title: "Авиакомпания") {
                Text(flight.airline)
            }
            InsetDivider(leading: 57)
            InfoRow(tile: Palette.tileAircraft, icon: "carseat.right", title: "Самолёт") {
                VStack(alignment: .trailing, spacing: 0) {
                    Text(flight.airplane ?? "Нет данных")
                    if let legroom = flight.legroomLabel { Text(legroom).font(.footnote) }
                }
            }
            .frame(minHeight: flight.legroom == nil ? 44 : 58)
            InsetDivider(leading: 57)
            InfoRow(tile: Palette.tileBaggage, icon: "suitcase.rolling", title: "Багаж") {
                Text(flight.baggage ?? "Нет данных")
            }
            if let carbon = flight.carbonEmissions, let kilograms = FlightDisplay.kilograms(carbon) {
                InsetDivider(leading: 57)
                InfoRow(tile: Palette.tileCarbon, icon: "leaf", title: "CO₂") {
                    HStack(spacing: 6) {
                        Text(kilograms).monospacedDigit()
                        if let difference = FlightDisplay.carbonDifference(carbon) {
                            Tag(text: difference, style: (carbon.differencePercent ?? 0) > 0 ? .red : .green)
                        }
                    }
                }
            }
        }
        .background(Palette.cell, in: .rect(cornerRadius: 10))
        .padding(.horizontal, 16)
    }

    private func actions(_ flight: Flight) -> some View {
        VStack(spacing: 8) {
            Text(flight.sourceCaption)
                .font(.caption)
                .foregroundStyle(Palette.label2)
                .multilineTextAlignment(.center)
                .padding(EdgeInsets(top: 0, leading: 12, bottom: 4, trailing: 12))
            Button { send(.saveTapped) } label: {
                Label("Сохранить в поездки", systemImage: "suitcase")
            }
            .buttonStyle(.filled)
            Button { send(.addToCalendar) } label: {
                Label("Добавить в календарь", systemImage: "calendar.badge.plus")
            }
            .buttonStyle(.tonal)
        }
        .padding(EdgeInsets(top: 10, leading: 16, bottom: 8, trailing: 16))
        .background(Palette.background)
    }
}

/// Settings-style row: coloured tile, title, trailing value.
struct InfoRow<Value: View>: View {
    let tile: Color
    let icon: String
    let title: String
    @ViewBuilder let value: () -> Value

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: icon)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 29, height: 29)
                .background(tile, in: .rect(cornerRadius: 7))
            Text(title)
            Spacer(minLength: 8)
            value()
                .foregroundStyle(Palette.label2)
                .multilineTextAlignment(.trailing)
        }
        .padding(.horizontal, 16)
        .frame(minHeight: 44)
        .accessibilityElement(children: .combine)
    }
}

struct AmenityChipView: View {
    let chip: AmenityChip
    @Environment(\.accent) private var accent

    var body: some View {
        HStack(spacing: 5) {
            Image(systemName: icon).font(.system(size: 13, weight: .medium)).foregroundStyle(accent.tint)
            Text(chip.label).font(.footnote)
        }
        .padding(.leading, 8)
        .padding(.trailing, 10)
        .frame(height: 28)
        .background(Palette.fill, in: .capsule)
    }

    private var icon: String {
        switch chip.kind {
        case .wifi: "wifi"
        case .power: "powerplug"
        case .video: "play.rectangle"
        case .other: "checkmark.circle"
        }
    }
}

/// Vertical route: ring → gradient line growing down → pulsing arrival dot (mockup keyframes).
struct VerticalRouteLine: View {
    @State private var grown = false
    @State private var ping = false
    @Environment(\.accent) private var accent

    var body: some View {
        VStack(spacing: 4) {
            Circle().strokeBorder(accent.tint, lineWidth: 2.5).frame(width: 12, height: 12)
            Capsule()
                .fill(LinearGradient(colors: [accent.tint, Palette.purple], startPoint: .top, endPoint: .bottom))
                .frame(width: 2)
                .frame(maxHeight: .infinity)
                .scaleEffect(y: grown ? 1 : 0, anchor: .top)
            Circle()
                .fill(Palette.purple)
                .frame(width: 12, height: 12)
                .background {
                    Circle()
                        .fill(Palette.purpleFill)
                        .scaleEffect(ping ? 2.3 : 1)
                        .opacity(ping ? 0 : 1)
                }
        }
        .onAppear {
            withAnimation(.emphasized(0.6).delay(0.25)) { grown = true }
            withAnimation(.easeOut(duration: 1.8).delay(0.9).repeatForever(autoreverses: false)) { ping = true }
        }
        .accessibilityHidden(true)
    }
}

struct CompactLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 6) {
            configuration.icon.font(.system(size: 12, weight: .semibold))
            configuration.title
        }
    }
}

#if DEBUG
#Preview("Рейс — светлая") {
    NavigationStack {
        FlightDetailsScreen(state: .content(flight: PreviewData.flight, isFavorite: true, pendingSave: nil, isSaving: false), send: { _ in })
    }
}

#Preview("Рейс — тёмная") {
    NavigationStack {
        FlightDetailsScreen(state: .content(flight: PreviewData.flight, isFavorite: false, pendingSave: nil, isSaving: false), send: { _ in })
    }
    .preferredColorScheme(.dark)
}

#Preview("Рейс — не найден") {
    NavigationStack { FlightDetailsScreen(state: .notFound, send: { _ in }) }
}
#endif
