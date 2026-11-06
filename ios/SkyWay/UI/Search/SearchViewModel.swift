import Foundation
import Observation

/// Nearest saved trip with the day count already computed for the card.
struct NextTripUI: Equatable, Sendable {
    var trip: SavedTrip
    var daysUntil: Int
}

/// Recent search ready for display: `title` is "Париж → Франкфурт".
struct RecentSearchUI: Equatable, Sendable, Identifiable {
    var query: SearchQuery
    var title: String
    var lowestPriceMinor: Int64?
    var id: String { query.key }
}

enum AirportField: String, Identifiable, Sendable {
    case origin, destination
    var id: String { rawValue }
    var title: String { self == .origin ? "Откуда" : "Куда" }
}

struct SearchState: Equatable, Sendable {
    var origin: String
    var destination: String
    var date: String
    /// City names resolved from the airport list; nil until airports load or for unknown codes.
    var originCity: String?
    var destinationCity: String?
    var airports: [Airport] = []
    /// Airports of recent searches, newest first, for the picker's "Недавние" section.
    var recentAirports: [Airport] = []
    var error: String?
    var nextTrip: NextTripUI?
    var recentSearches: [RecentSearchUI] = []
}

enum SearchEvent: Equatable, Sendable {
    case airportSelected(AirportField, iata: String)
    case dateSelected(String)
    case swapAirports
    case submit
    case recentSearchSelected(SearchQuery)
    case nextTripTapped
    case settingsTapped
}

enum SearchEffect: Equatable, Sendable {
    case navigateToResults(SearchQuery)
    case openTrip(String)
    case openSettings
}

@Observable
@MainActor
final class SearchViewModel {
    static let defaultOrigin = "CDG"
    static let defaultDestination = "FRA"

    private(set) var state: SearchState
    @ObservationIgnored private let airportRepository: AirportRepository
    @ObservationIgnored private let flightRepository: FlightRepository
    @ObservationIgnored private let tripRepository: TripRepository
    @ObservationIgnored private let now: () -> Date
    @ObservationIgnored private let channel = EffectChannel<SearchEffect>()
    @ObservationIgnored private var recent: [RecentSearch] = []

    var effects: AsyncStream<SearchEffect> { channel.stream() }

    init(
        airportRepository: AirportRepository,
        flightRepository: FlightRepository,
        tripRepository: TripRepository,
        now: @escaping () -> Date = Date.init
    ) {
        self.airportRepository = airportRepository
        self.flightRepository = flightRepository
        self.tripRepository = tripRepository
        self.now = now
        let inTwoWeeks = now().addingTimeInterval(14 * 86_400)
        state = SearchState(
            origin: Self.defaultOrigin,
            destination: Self.defaultDestination,
            date: LocalDay.format(inTwoWeeks, in: .current)
        )
    }

    /// Subscribes to the store while the screen is visible (call from `.task`).
    func start() async {
        await collect([
            each(airportRepository.observeAirports()) { [weak self] airports in
                self?.state.airports = airports
                self?.resolveNames()
            },
            each(tripRepository.observeNextTrip()) { [weak self] trip in
                guard let self else { return }
                state.nextTrip = trip.flatMap { trip in
                    trip.flight.daysUntilDeparture(now: now()).map { NextTripUI(trip: trip, daysUntil: $0) }
                }
            },
            each(flightRepository.observeRecentSearches(limit: 3)) { [weak self] recent in
                self?.recent = recent
                self?.resolveNames()
            },
        ])
    }

    func send(_ event: SearchEvent) {
        switch event {
        case .airportSelected(let field, let iata):
            if field == .origin { state.origin = iata } else { state.destination = iata }
            state.error = nil
            resolveNames()
        case .dateSelected(let date):
            state.date = date
            state.error = nil
        case .swapAirports:
            (state.origin, state.destination) = (state.destination, state.origin)
            state.error = nil
            resolveNames()
        case .submit:
            submit()
        case .recentSearchSelected(let query):
            state.origin = query.origin
            state.destination = query.destination
            state.date = query.date
            state.error = nil
            resolveNames()
            submit()
        case .nextTripTapped:
            if let trip = state.nextTrip { channel.send(.openTrip(trip.trip.tripId)) }
        case .settingsTapped:
            channel.send(.openSettings)
        }
    }

    private func submit() {
        let problem = validate()
        state.error = problem
        if problem == nil {
            channel.send(.navigateToResults(SearchQuery(origin: state.origin, destination: state.destination, date: state.date)))
        }
    }

    private func validate() -> String? {
        let byIata = Dictionary(state.airports.map { ($0.iata, $0) }, uniquingKeysWith: { a, _ in a })
        if state.origin == state.destination { return "Выберите разные аэропорты" }
        guard let origin = byIata[state.origin], byIata[state.destination] != nil else { return "Выберите аэропорт из списка" }
        // "Today" is evaluated in the departure airport's time zone.
        guard let zone = TimeZone(identifier: origin.timezone), LocalDay.parse(state.date) != nil,
              state.date >= LocalDay.today(in: zone, now: now())
        else { return "Выберите сегодняшнюю или будущую дату" }
        return nil
    }

    private func resolveNames() {
        let byIata = Dictionary(state.airports.map { ($0.iata, $0) }, uniquingKeysWith: { a, _ in a })
        state.originCity = byIata[state.origin]?.shortCity
        state.destinationCity = byIata[state.destination]?.shortCity
        state.recentSearches = recent.map { search in
            RecentSearchUI(
                query: search.query,
                title: "\(byIata[search.query.origin]?.shortCity ?? search.query.origin) → \(byIata[search.query.destination]?.shortCity ?? search.query.destination)",
                lowestPriceMinor: search.lowestPriceMinor
            )
        }
        var seen = Set<String>()
        state.recentAirports = recent
            .flatMap { [$0.query.origin, $0.query.destination] }
            .filter { seen.insert($0).inserted }
            .compactMap { byIata[$0] }
            .prefix(3)
            .map { $0 }
    }
}

/// Picker matching, same as Android `matchAirports`: city contains or IATA prefix; exact first.
enum AirportMatcher {
    static func match(_ airports: [Airport], query: String) -> [Airport] {
        let q = query.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { return [] }
        return airports
            .filter { $0.city.range(of: q, options: .caseInsensitive) != nil || $0.iata.lowercased().hasPrefix(q.lowercased()) }
            .enumerated()
            .sorted { lhs, rhs in
                let l = rank(lhs.element, q), r = rank(rhs.element, q)
                return l == r ? lhs.offset < rhs.offset : l < r
            }
            .map(\.element)
    }

    private static func rank(_ airport: Airport, _ q: String) -> Int {
        airport.city.lowercased().hasPrefix(q.lowercased()) || airport.iata.caseInsensitiveCompare(q) == .orderedSame ? 0 : 1
    }
}
