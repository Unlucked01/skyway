import Foundation
import Observation

enum SortOrder: String, CaseIterable, Identifiable, Sendable {
    case price, duration, departure

    var id: String { rawValue }

    var label: String {
        switch self {
        case .price: "Дешевле"
        case .duration: "Быстрее"
        case .departure: "Раньше"
        }
    }

    func sorted(_ flights: [Flight]) -> [Flight] {
        switch self {
        case .price: flights.stableSorted { $0.priceMinor < $1.priceMinor }
        case .duration: flights.stableSorted { ($0.durationMinutes, $0.priceMinor) < ($1.durationMinutes, $1.priceMinor) }
        case .departure: flights.stableSorted { $0.departureUtc < $1.departureUtc }
        }
    }
}

/// One day of the date strip; `lowestPriceMinor` is nil when that date is not cached (shown as "—").
struct DateOption: Equatable, Sendable, Identifiable {
    var date: String
    var lowestPriceMinor: Int64?
    var id: String { date }
}

struct ResultsState: Equatable, Sendable {
    var query: SearchQuery
    var originCity: String?
    var destinationCity: String?
    var flights: [Flight] = []
    var favoriteIds: Set<String> = []
    var fetchedAt: String?
    var sortOrder: SortOrder = .price
    var isRefreshing = false
    var errorMessage: String?
    /// Kept in the store and in state for the SSOT demo; deliberately not rendered (quiet results).
    var priceInsights: PriceInsights?
    /// Cached neighbouring dates of this route (±3 days), read from the store only.
    var cachedDates: [DatePrice] = []
    /// ±3 days around the query date (no past days); prices filled from `cachedDates`.
    var dateStrip: [DateOption] = []

    /// Nothing cached yet and the first request is still running.
    var isInitialLoading: Bool { isRefreshing && fetchedAt == nil }
    var isEmpty: Bool { flights.isEmpty && !isRefreshing }
    /// Cheapest offer gets the "лучшая" badge, whatever the sort order.
    var bestFlightId: String? { flights.min { $0.priceMinor < $1.priceMinor }?.flightId }
    var title: String { "\(originCity ?? query.origin) → \(destinationCity ?? query.destination)" }
}

enum ResultsEvent: Equatable, Sendable {
    case sortChanged(SortOrder)
    case refresh
    case toggleFavorite(String, enabled: Bool)
    case flightTapped(String)
    case dateSelected(String)
    case backTapped
}

enum ResultsEffect: Equatable, Sendable {
    case showMessage(String)
    case openFlight(String)
    case openDate(SearchQuery)
    case navigateBack
}

/// UI reads only the store (via the repository); refresh writes network data into the store.
@Observable
@MainActor
final class ResultsViewModel {
    private(set) var state: ResultsState
    @ObservationIgnored private let flightRepository: FlightRepository
    @ObservationIgnored private let airportRepository: AirportRepository
    @ObservationIgnored private let now: () -> Date
    @ObservationIgnored private let channel = EffectChannel<ResultsEffect>()
    @ObservationIgnored private var snapshot = SearchSnapshot()
    @ObservationIgnored private var refreshTask: Task<Void, Never>?
    @ObservationIgnored private var started = false

    var effects: AsyncStream<ResultsEffect> { channel.stream() }

    init(query: SearchQuery, flightRepository: FlightRepository, airportRepository: AirportRepository, now: @escaping () -> Date = Date.init) {
        self.flightRepository = flightRepository
        self.airportRepository = airportRepository
        self.now = now
        state = ResultsState(query: query, isRefreshing: true)
    }

    func start() async {
        if !started {
            started = true
            refresh(force: false)
        }
        let query = state.query
        await collect([
            each(flightRepository.observeSearch(query)) { [weak self] snapshot in
                self?.snapshot = snapshot
                self?.applySnapshot()
            },
            each(flightRepository.observeFavoriteIds()) { [weak self] ids in self?.state.favoriteIds = ids },
            each(flightRepository.observeCachedDates(query, days: 3)) { [weak self] dates in
                guard let self else { return }
                state.cachedDates = dates
                state.dateStrip = Self.dateStrip(date: query.date, cached: dates, today: LocalDay.format(now(), in: .current))
            },
            each(airportRepository.observeAirports()) { [weak self] airports in
                let byIata = Dictionary(airports.map { ($0.iata, $0) }, uniquingKeysWith: { a, _ in a })
                self?.state.originCity = byIata[query.origin]?.shortCity
                self?.state.destinationCity = byIata[query.destination]?.shortCity
            },
        ])
    }

    func send(_ event: ResultsEvent) {
        switch event {
        case .sortChanged(let order):
            state.sortOrder = order
            applySnapshot()
        case .refresh:
            refresh(force: true)
        case .toggleFavorite(let id, let enabled):
            do {
                try flightRepository.setFavorite(id, enabled: enabled)
            } catch {
                channel.send(.showMessage("Не удалось обновить избранное"))
            }
        case .flightTapped(let id):
            channel.send(.openFlight(id))
        case .dateSelected(let date):
            if date != state.query.date {
                var query = state.query
                query.date = date
                channel.send(.openDate(query))
            }
        case .backTapped:
            channel.send(.navigateBack)
        }
    }

    /// Awaitable form of `.refresh` for `.refreshable`: the spinner stays until the store is updated.
    func refreshAndWait() async {
        send(.refresh)
        await refreshTask?.value
    }

    private func refresh(force: Bool) {
        guard refreshTask == nil else { return }
        state.isRefreshing = true
        state.errorMessage = nil
        refreshTask = Task { [weak self] in
            guard let self else { return }
            let result = await flightRepository.refresh(state.query, force: force)
            state.isRefreshing = false
            refreshTask = nil
            switch result {
            case .failed(let message):
                state.errorMessage = message
                channel.send(.showMessage(message))
            case .updated where force:
                channel.send(.showMessage("Данные обновлены"))
            default:
                break
            }
        }
    }

    private func applySnapshot() {
        state.flights = state.sortOrder.sorted(snapshot.flights)
        state.fetchedAt = snapshot.fetchedAt
        state.priceInsights = snapshot.priceInsights
    }

    /// Days query±3, never before `today`; unknown prices stay nil.
    static func dateStrip(date: String, cached: [DatePrice], today: String) -> [DateOption] {
        guard LocalDay.parse(date) != nil else { return [] }
        let prices = Dictionary(cached.map { ($0.date, $0.lowestPriceMinor) }, uniquingKeysWith: { a, _ in a })
        return (-3...3)
            .compactMap { LocalDay.adding(days: $0, to: date) }
            .filter { $0 >= today }
            .map { DateOption(date: $0, lowestPriceMinor: prices[$0] ?? nil) }
    }
}

extension Array {
    /// Sort that keeps the original order of equal elements.
    func stableSorted(by areInIncreasingOrder: (Element, Element) -> Bool) -> [Element] {
        enumerated()
            .sorted { lhs, rhs in
                if areInIncreasingOrder(lhs.element, rhs.element) { return true }
                if areInIncreasingOrder(rhs.element, lhs.element) { return false }
                return lhs.offset < rhs.offset
            }
            .map(\.element)
    }
}
