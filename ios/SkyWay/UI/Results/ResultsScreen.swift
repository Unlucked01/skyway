import SwiftUI

struct ResultsRoute: View {
    @State private var viewModel: ResultsViewModel
    @Environment(Router.self) private var router
    @Environment(ToastCenter.self) private var toasts
    @Environment(\.currentTab) private var tab

    init(container: AppContainer, query: SearchQuery) {
        _viewModel = State(initialValue: container.resultsViewModel(query))
    }

    var body: some View {
        ResultsScreen(state: viewModel.state, send: viewModel.send, refresh: viewModel.refreshAndWait)
            .task { await viewModel.start() }
            .task {
                for await effect in viewModel.effects {
                    switch effect {
                    case .showMessage(let text): toasts.show(text)
                    case .openFlight(let id): router.push(.flight(id), in: tab)
                    case .openDate(let query): router.replaceTop(with: .results(query), in: tab)
                    case .navigateBack: router.pop(in: tab)
                    }
                }
            }
    }
}

/// Mockups "Выдача" and "Загрузка": segmented sort, date strip, quiet plain list, pull to refresh.
struct ResultsScreen: View {
    let state: ResultsState
    let send: (ResultsEvent) -> Void
    /// Awaitable refresh for `.refreshable` (the system spinner waits for it).
    var refresh: () async -> Void = {}

    @Environment(\.accent) private var accent
    @Environment(\.zoomNamespace) private var zoom

    var body: some View {
        VStack(spacing: 0) {
            Picker("Сортировка", selection: Binding(get: { state.sortOrder }, set: { send(.sortChanged($0)) })) {
                ForEach(SortOrder.allCases) { Text($0.label).tag($0) }
            }
            .pickerStyle(.segmented)
            .padding(EdgeInsets(top: 6, leading: 16, bottom: 12, trailing: 16))

            if !state.dateStrip.isEmpty { dateStrip.staggered(0) }

            if let fetchedAt = state.fetchedAt, !state.flights.isEmpty {
                Text("\(Format.flightsCount(state.flights.count)) · обновлено в \(Format.deviceClock(fetchedAt))")
                    .font(.footnote)
                    .foregroundStyle(Palette.label2)
                    .contentTransition(.numericText())
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(EdgeInsets(top: 2, leading: 16, bottom: 8, trailing: 16))
            } else if state.isInitialLoading {
                ProgressView()
                    .controlSize(.regular)
                    .padding(EdgeInsets(top: 18, leading: 0, bottom: 14, trailing: 0))
                    .accessibilityLabel("Загружаем рейсы")
            }
            Rectangle().fill(Palette.separator).frame(height: 0.5)

            list
        }
        .background(Palette.plain)
        .navigationTitle("Назад")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) {
                VStack(spacing: 0) {
                    Text(state.title).font(.headline).lineLimit(1)
                    Text("\(Format.weekdayDayMonth(isoDate: state.query.date)) · 1 взрослый")
                        .font(.footnote)
                        .foregroundStyle(Palette.label2)
                }
                .accessibilityElement(children: .combine)
            }
            ToolbarItem(placement: .topBarTrailing) {
                Button { send(.refresh) } label: { Image(systemName: "arrow.clockwise") }
                    .disabled(state.isRefreshing)
                    .accessibilityLabel("Обновить")
            }
        }
    }

    // MARK: - Date strip

    private var dateStrip: some View {
        ScrollViewReader { proxy in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 6) {
                    ForEach(state.dateStrip) { option in
                        dateButton(option).id(option.date)
                    }
                }
                .padding(.horizontal, 16)
            }
            .padding(.bottom, 8)
            .onAppear { proxy.scrollTo(state.query.date, anchor: .center) }
        }
    }

    private func dateButton(_ option: DateOption) -> some View {
        let selected = option.date == state.query.date
        return Button { send(.dateSelected(option.date)) } label: {
            VStack(spacing: 1) {
                Text(Format.weekday(isoDate: option.date))
                    .font(.system(size: 12))
                    .foregroundStyle(selected ? Color.white : Palette.label2)
                Text(Format.dayParts(option.date).map { "\($0.day!)" } ?? "")
                    .font(.system(size: 20, weight: .semibold))
                    .monospacedDigit()
                Text(option.lowestPriceMinor.map(Format.compactRubles) ?? "—")
                    .font(.system(size: 12))
                    .monospacedDigit()
                    .foregroundStyle(selected ? Color.white : Palette.label2)
            }
            .foregroundStyle(selected ? Color.white : Palette.label)
            .frame(width: 56, height: 62)
            .background(selected ? accent.button : .clear, in: .rect(cornerRadius: 12))
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
        .accessibilityLabel("\(Format.weekdayDayMonth(isoDate: option.date)), \(option.lowestPriceMinor.map { "от \(Format.rubles($0))" } ?? "цена неизвестна")")
    }

    // MARK: - List

    private var list: some View {
        List {
            if state.isInitialLoading {
                ForEach(0..<6, id: \.self) { index in
                    FlightRow(flight: PlaceholderFlight.value, isFavorite: false, onToggleFavorite: {})
                        .redacted(reason: .placeholder)
                        .shimmering()
                        .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 4))
                        .alignmentGuide(.listRowSeparatorLeading) { _ in 52 }
                        .accessibilityHidden(true)
                        .id("skeleton-\(index)")
                }
            } else {
                ForEach(Array(state.flights.enumerated()), id: \.element.flightId) { index, flight in
                    FlightRow(
                        flight: flight,
                        isFavorite: state.favoriteIds.contains(flight.flightId),
                        isBest: flight.flightId == state.bestFlightId,
                        onToggleFavorite: { send(.toggleFavorite(flight.flightId, enabled: !state.favoriteIds.contains(flight.flightId))) }
                    )
                    .onTapGesture { send(.flightTapped(flight.flightId)) }
                    .accessibilityAddTraits(.isButton)
                    .zoomSource(ZoomID.flight(flight.flightId), in: zoom)
                    .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 4))
                    .alignmentGuide(.listRowSeparatorLeading) { _ in 52 }
                    .staggered(index + 1, step: 0.045)
                }
            }
        }
        .listStyle(.plain)
        .animation(.emphasized(), value: state.flights.map(\.flightId))
        .refreshable { await refresh() }
        .overlay {
            if state.isEmpty { emptyState }
        }
    }

    @ViewBuilder
    private var emptyState: some View {
        if state.fetchedAt != nil {
            ContentUnavailableView {
                Label("Рейсов не нашлось", systemImage: "airplane.departure")
            } description: {
                Text("Источник не нашёл прямых рейсов на эту дату. Попробуйте соседний день в ленте выше или другой маршрут.")
            } actions: {
                Button("Изменить поиск") { send(.backTapped) }
            }
        } else {
            ContentUnavailableView {
                Label("Нет сохранённой выдачи", systemImage: "icloud.slash")
            } description: {
                Text(state.errorMessage ?? "Потяните вниз, чтобы загрузить рейсы.")
            } actions: {
                Button("Повторить") { send(.refresh) }
                    .buttonStyle(.borderedProminent)
            }
        }
    }
}

/// Shape-only data for redacted skeleton rows.
private enum PlaceholderFlight {
    static let value = Flight(
        flightId: "placeholder", flightNumber: "AF0000", airline: "Air France",
        origin: Airport(iata: "CDG", city: "Париж", timezone: "Europe/Paris"),
        destination: Airport(iata: "FRA", city: "Франкфурт", timezone: "Europe/Berlin"),
        departureUtc: "2026-01-01T07:10:00Z", arrivalUtc: "2026-01-01T08:25:00Z",
        durationMinutes: 75, priceMinor: 692_000, fetchedAt: "2026-01-01T00:00:00Z"
    )
}

#if DEBUG
@MainActor
private func previewResults(_ mutate: (inout ResultsState) -> Void = { _ in }) -> some View {
    var state = ResultsState(
        query: SearchQuery(origin: "CDG", destination: "FRA", date: "2026-11-20"),
        originCity: "Париж", destinationCity: "Франкфурт",
        flights: PreviewData.flights,
        favoriteIds: [PreviewData.flights[1].flightId],
        fetchedAt: "2026-11-06T11:32:00Z",
        dateStrip: [
            DateOption(date: "2026-11-17", lowestPriceMinor: 720_000),
            DateOption(date: "2026-11-18", lowestPriceMinor: nil),
            DateOption(date: "2026-11-19", lowestPriceMinor: 790_000),
            DateOption(date: "2026-11-20", lowestPriceMinor: 692_000),
            DateOption(date: "2026-11-21", lowestPriceMinor: nil),
            DateOption(date: "2026-11-22", lowestPriceMinor: 810_000),
        ]
    )
    mutate(&state)
    return NavigationStack { ResultsScreen(state: state, send: { _ in }) }
}

#Preview("Выдача — светлая") { previewResults() }
#Preview("Выдача — тёмная") { previewResults().preferredColorScheme(.dark) }
#Preview("Выдача — скелетоны") {
    previewResults { $0.flights = []; $0.fetchedAt = nil; $0.isRefreshing = true }
}
#Preview("Выдача — пусто") { previewResults { $0.flights = [] } }
#Preview("Выдача — ошибка без кэша") {
    previewResults { $0.flights = []; $0.fetchedAt = nil; $0.errorMessage = "Ключ SerpApi не задан" }
}
#endif
