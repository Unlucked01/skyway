import SwiftUI

/// Stateful container: owns the ViewModel, runs its subscriptions and turns effects into navigation.
struct SearchRoute: View {
    @State private var viewModel: SearchViewModel
    @Environment(Router.self) private var router
    @Environment(\.currentTab) private var tab

    init(container: AppContainer) {
        _viewModel = State(initialValue: container.searchViewModel())
    }

    private var debugPicker: AirportField? {
        #if DEBUG
        router.debugPicker
        #else
        nil
        #endif
    }

    var body: some View {
        SearchScreen(state: viewModel.state, send: viewModel.send, openPicker: debugPicker)
            .task { await viewModel.start() }
            .task {
                for await effect in viewModel.effects {
                    switch effect {
                    case .navigateToResults(let query): router.push(.results(query), in: tab)
                    case .openTrip(let id): router.push(.trip(id), in: tab)
                    case .openSettings: router.push(.settings, in: tab)
                    }
                }
            }
    }
}

/// Stateless screen (mockup "Поиск"): renders `state`, reports intents through `send`.
struct SearchScreen: View {
    let state: SearchState
    let send: (SearchEvent) -> Void
    /// Opens a picker from outside (debug screenshot links); nil in normal use.
    var openPicker: AirportField?

    // UI-only state, like `rememberSaveable` on Android: which picker is open, swap spins.
    @State private var picker: AirportField?
    @State private var swapTurns = 0
    @Environment(\.accent) private var accent

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Wordmark()
                    .padding(EdgeInsets(top: 3, leading: 16, bottom: 8, trailing: 16))
                form.staggered(0)
                if let error = state.error {
                    Text(error)
                        .font(.footnote)
                        .foregroundStyle(Palette.redInk)
                        .padding(EdgeInsets(top: 8, leading: 32, bottom: 0, trailing: 32))
                        .transition(.opacity)
                }
                Button { send(.submit) } label: {
                    Label("Найти рейсы", systemImage: "magnifyingglass")
                }
                .buttonStyle(.filled)
                .padding(EdgeInsets(top: 16, leading: 16, bottom: 0, trailing: 16))
                .staggered(1)
                if let next = state.nextTrip { nextTrip(next) }
                if !state.recentSearches.isEmpty { recent }
            }
            .padding(.bottom, 24)
            .animation(.emphasized(), value: state.error)
        }
        .background(Palette.background)
        // The title names the back button of pushed screens ("‹ Поиск"); the bar itself shows the wordmark below.
        .navigationTitle("Поиск")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) { Color.clear.frame(width: 1, height: 1).accessibilityHidden(true) }
            ToolbarItem(placement: .topBarTrailing) {
                Button { send(.settingsTapped) } label: {
                    Image(systemName: "gearshape")
                }
                .accessibilityLabel("Настройки")
            }
        }
        .onChange(of: openPicker, initial: true) { _, field in
            if let field { picker = field }
        }
        .sheet(item: $picker) { field in
            AirportPickerSheet(
                field: field,
                airports: state.airports,
                recent: state.recentAirports,
                onSelect: { send(.airportSelected(field, iata: $0)) }
            )
        }
    }

    // MARK: - Form

    private var form: some View {
        VStack(spacing: 0) {
            airportRow(.origin, iata: state.origin, city: state.originCity, icon: "airplane.departure")
            InsetDivider(leading: 52)
            airportRow(.destination, iata: state.destination, city: state.destinationCity, icon: "airplane.arrival")
            InsetDivider(leading: 52)
            dateRow
            InsetDivider(leading: 52)
            HStack(spacing: 12) {
                rowIcon("person")
                Text("Пассажиры").lineLimit(1).fixedSize()
                Spacer(minLength: 8)
                Text("1 взрослый, эконом")
                    .foregroundStyle(Palette.label2)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                chevron
            }
            .padding(.horizontal, 16)
            .frame(minHeight: 44)
        }
        .background(Palette.cell, in: .rect(cornerRadius: 10))
        .overlay(alignment: .topTrailing) { swapButton.padding(.top, 38).padding(.trailing, 16) }
        .padding(.horizontal, 16)
        .padding(.top, 6)
    }

    private func airportRow(_ field: AirportField, iata: String, city: String?, icon: String) -> some View {
        Button { picker = field } label: {
            HStack(spacing: 12) {
                rowIcon(icon)
                VStack(alignment: .leading, spacing: 0) {
                    Text(field.title).font(.footnote).foregroundStyle(Palette.label2)
                    if let city {
                        Text("\(city) ") + Text(iata).foregroundStyle(Palette.label2)
                    } else {
                        Text(iata)
                    }
                }
                Spacer()
            }
            .foregroundStyle(Palette.label)
            .padding(.leading, 16)
            .padding(.trailing, 64)
            .frame(minHeight: 56)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(field.title): \(city ?? iata) \(iata)")
        .accessibilityHint("Выбрать аэропорт")
        .accessibilityIdentifier("airport-\(field.rawValue)")
    }

    private var dateRow: some View {
        HStack(spacing: 12) {
            rowIcon("calendar")
            Text("Дата")
            Spacer()
            Text(Format.weekdayDayMonth(isoDate: state.date))
                .monospacedDigit()
                .padding(.horizontal, 11)
                .frame(height: 34)
                .background(Palette.fill, in: .rect(cornerRadius: 8))
                .overlay {
                    // The native compact picker handles the tap; our label shows "пт, 20 нояб".
                    DatePicker("Дата вылета", selection: dateBinding, in: today..., displayedComponents: .date)
                        .labelsHidden()
                        .datePickerStyle(.compact)
                        .colorMultiply(.clear)
                        .opacity(0.02)
                }
        }
        .padding(.horizontal, 16)
        .frame(minHeight: 52)
        .accessibilityElement(children: .contain)
    }

    private var dateBinding: Binding<Date> {
        Binding(
            get: { LocalDay.parse(state.date, in: .current) ?? Date() },
            set: { send(.dateSelected(LocalDay.format($0, in: .current))) }
        )
    }

    private var today: Date { LocalDay.calendar(in: .current).startOfDay(for: Date()) }

    private var swapButton: some View {
        Button {
            swapTurns += 1
            send(.swapAirports)
        } label: {
            Image(systemName: "arrow.up.arrow.down")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(accent.tint)
                .rotationEffect(.degrees(Double(swapTurns) * 180))
                .animation(.emphasized(), value: swapTurns)
                .frame(width: 36, height: 36)
                .background(accent.fill, in: .circle)
                .background(Palette.cell, in: .circle)
                .overlay(Circle().strokeBorder(Palette.separator, lineWidth: 0.5))
                .shadow(color: .black.opacity(0.08), radius: 2, y: 1)
        }
        .buttonStyle(.plain)
        .sensoryFeedback(.selection, trigger: swapTurns)
        .accessibilityLabel("Поменять местами")
    }

    private func rowIcon(_ name: String) -> some View {
        Image(systemName: name)
            .font(.system(size: 19))
            .foregroundStyle(accent.tint)
            .frame(width: 24, height: 24)
    }

    private var chevron: some View {
        Image(systemName: "chevron.right")
            .font(.system(size: 14, weight: .semibold))
            .foregroundStyle(Palette.label3)
    }

    // MARK: - Sections

    private func nextTrip(_ next: NextTripUI) -> some View {
        let flight = next.trip.flight
        return VStack(alignment: .leading, spacing: 0) {
            SectionCaption(text: "Ближайшая поездка").staggered(2)
            CellGroup {
                Button { send(.nextTripTapped) } label: {
                    HStack(spacing: 12) {
                        DateTile(flight: flight, tone: .purple)
                        VStack(alignment: .leading, spacing: 2) {
                            Tag(text: Format.daysUntil(next.daysUntil))
                            Text(flight.routeLabel)
                            Text("\(flight.flightNumber) · \(flight.departureClock) · \(flight.priceLabel)")
                                .font(.subheadline)
                                .foregroundStyle(Palette.label2)
                                .monospacedDigit()
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        chevron
                    }
                    .foregroundStyle(Palette.label)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .contentShape(.rect)
                }
                .buttonStyle(.plain)
            }
            .staggered(3)
        }
    }

    private var recent: some View {
        VStack(alignment: .leading, spacing: 0) {
            SectionCaption(text: "Недавние").staggered(4)
            CellGroup {
                ForEach(Array(state.recentSearches.enumerated()), id: \.element.id) { index, item in
                    if index > 0 { InsetDivider(leading: 52) }
                    Button { send(.recentSearchSelected(item.query)) } label: {
                        HStack(spacing: 12) {
                            Image(systemName: "clock")
                                .font(.system(size: 19))
                                .foregroundStyle(Palette.label2)
                                .frame(width: 24, height: 24)
                            VStack(alignment: .leading, spacing: 0) {
                                Text(item.title).lineLimit(1)
                                Text("\(Format.dayMonth(isoDate: item.query.date)) · 1 взрослый")
                                    .font(.subheadline)
                                    .foregroundStyle(Palette.label2)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            if let price = item.lowestPriceMinor {
                                Text("от \(Format.rubles(price))")
                                    .monospacedDigit()
                                    .foregroundStyle(accent.tint)
                                    .lineLimit(1)
                            }
                            chevron
                        }
                        .foregroundStyle(Palette.label)
                        .padding(.horizontal, 16)
                        .frame(minHeight: 54)
                        .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    .staggered(5 + index)
                }
            }
        }
    }
}

#if DEBUG
private let previewState = SearchState(
    origin: "CDG", destination: "FRA", date: "2026-11-20",
    originCity: "Париж", destinationCity: "Франкфурт",
    airports: PreviewData.airports,
    nextTrip: NextTripUI(trip: PreviewData.trip, daysUntil: 14),
    recentSearches: [
        RecentSearchUI(query: SearchQuery(origin: "SVO", destination: "IST", date: "2026-12-12"), title: "Москва → Стамбул", lowestPriceMinor: 2_130_000),
        RecentSearchUI(query: SearchQuery(origin: "CDG", destination: "FRA", date: "2026-11-20"), title: "Париж → Франкфурт", lowestPriceMinor: 692_000),
        RecentSearchUI(query: SearchQuery(origin: "DXB", destination: "SVO", date: "2027-01-03"), title: "Дубай → Москва", lowestPriceMinor: 3_490_000),
    ]
)

#Preview("Поиск — светлая") {
    NavigationStack { SearchScreen(state: previewState, send: { _ in }) }
}

#Preview("Поиск — тёмная") {
    NavigationStack { SearchScreen(state: previewState, send: { _ in }) }
        .preferredColorScheme(.dark)
}

#Preview("Поиск — ошибка, без поездок") {
    var state = previewState
    state.nextTrip = nil
    state.recentSearches = []
    state.error = "Выберите разные аэропорты"
    return NavigationStack { SearchScreen(state: state, send: { _ in }) }
}
#endif
