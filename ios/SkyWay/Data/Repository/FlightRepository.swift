import Foundation
import SwiftData

@MainActor
protocol FlightRepository: AnyObject {
    func observeSearch(_ query: SearchQuery) -> AsyncStream<SearchSnapshot>
    /// Most recently fetched searches, newest first.
    func observeRecentSearches(limit: Int) -> AsyncStream<[RecentSearch]>
    /// Cached dates of the same route within ±`days` of the query date (no network).
    func observeCachedDates(_ query: SearchQuery, days: Int) -> AsyncStream<[DatePrice]>
    func observeFlight(_ flightId: String) -> AsyncStream<Flight?>
    func observeFavorites() -> AsyncStream<[Flight]>
    func observeFavoriteIds() -> AsyncStream<Set<String>>
    func setFavorite(_ flightId: String, enabled: Bool) throws
    /// Removes cached searches; favourites and trips stay.
    func clearSearchCache() throws
    /// Network → SwiftData. Observers of `observeSearch` see the new data through the store only.
    func refresh(_ query: SearchQuery, force: Bool) async -> RefreshResult
}

struct RepositoryError: Error, LocalizedError {
    let message: String
    var errorDescription: String? { message }
}

@MainActor
final class OfflineFirstFlightRepository: FlightRepository {
    static let cacheTtlSeconds: TimeInterval = 15 * 60
    static let forceCooldownSeconds: TimeInterval = 15

    private let store: LocalStore
    private let network: FlightNetworkDataSource
    private let airports: AirportRepository
    private let now: () -> Date
    private let monotonic: () -> TimeInterval
    private var inFlight: [String: Task<RefreshResult, Never>] = [:]
    private var lastForcedAt: [String: TimeInterval] = [:]

    init(
        store: LocalStore,
        network: FlightNetworkDataSource,
        airports: AirportRepository,
        now: @escaping () -> Date = Date.init,
        monotonic: @escaping () -> TimeInterval = { ProcessInfo.processInfo.systemUptime }
    ) {
        self.store = store
        self.network = network
        self.airports = airports
        self.now = now
        self.monotonic = monotonic
    }

    // MARK: - Reads (store only)

    func observeSearch(_ query: SearchQuery) -> AsyncStream<SearchSnapshot> {
        let key = query.key
        return store.observe { [unowned self] in
            guard let search = searchEntity(key) else { return SearchSnapshot() }
            let lookup = airports.airportLookup()
            let flights = search.results
                .sorted { $0.position < $1.position }
                .compactMap { $0.flight?.domain(airports: lookup) }
            return SearchSnapshot(flights: flights, fetchedAt: search.fetchedAt, priceInsights: search.priceInsights)
        }
    }

    func observeRecentSearches(limit: Int) -> AsyncStream<[RecentSearch]> {
        store.observe { [store] in
            var descriptor = FetchDescriptor<SearchEntity>(sortBy: [SortDescriptor(\.fetchedAt, order: .reverse)])
            descriptor.fetchLimit = limit
            return store.fetch(descriptor).map {
                RecentSearch(
                    query: SearchQuery(origin: $0.originIata, destination: $0.destinationIata, date: $0.date),
                    fetchedAt: $0.fetchedAt,
                    lowestPriceMinor: $0.lowestResultPrice
                )
            }
        }
    }

    func observeCachedDates(_ query: SearchQuery, days: Int) -> AsyncStream<[DatePrice]> {
        guard let from = LocalDay.adding(days: -days, to: query.date),
              let to = LocalDay.adding(days: days, to: query.date)
        else { return store.observe { [] } }
        let origin = query.origin, destination = query.destination
        return store.observe { [store] in
            let descriptor = FetchDescriptor<SearchEntity>(
                predicate: #Predicate { $0.originIata == origin && $0.destinationIata == destination },
                sortBy: [SortDescriptor(\.date)]
            )
            // ISO dates compare correctly as strings.
            return store.fetch(descriptor)
                .filter { $0.date >= from && $0.date <= to }
                .map { DatePrice(date: $0.date, lowestPriceMinor: $0.lowestResultPrice) }
        }
    }

    func observeFlight(_ flightId: String) -> AsyncStream<Flight?> {
        store.observe { [unowned self] in
            flightEntity(flightId)?.domain(airports: airports.airportLookup())
        }
    }

    func observeFavorites() -> AsyncStream<[Flight]> {
        store.observe { [unowned self] in
            let lookup = airports.airportLookup()
            return store.fetch(FetchDescriptor<FavoriteEntity>(sortBy: [SortDescriptor(\.addedAt, order: .reverse)]))
                .compactMap { $0.flight?.domain(airports: lookup) }
        }
    }

    func observeFavoriteIds() -> AsyncStream<Set<String>> {
        store.observe { [store] in
            Set(store.fetch(FetchDescriptor<FavoriteEntity>()).map(\.flightId))
        }
    }

    // MARK: - Writes

    func setFavorite(_ flightId: String, enabled: Bool) throws {
        try store.write { context in
            let existing = try context.fetch(FetchDescriptor<FavoriteEntity>(predicate: #Predicate { $0.flightId == flightId })).first
            if enabled {
                guard existing == nil else { return }
                // Like the Room foreign key: a favourite needs a stored flight.
                guard let flight = flightEntity(flightId) else { throw RepositoryError(message: "Рейс не найден") }
                context.insert(FavoriteEntity(flightId: flightId, addedAt: Instant.stamp(now()), flight: flight))
            } else if let existing {
                context.delete(existing)
            }
        }
    }

    func clearSearchCache() throws {
        try store.write { context in
            // Deleting a search cascades to its results and price history.
            for search in try context.fetch(FetchDescriptor<SearchEntity>()) { context.delete(search) }
            // Favourite flights stay; trips are snapshots and never reference flights.
            for flight in try context.fetch(FetchDescriptor<FlightEntity>()) where flight.favorite == nil {
                context.delete(flight)
            }
        }
    }

    func refresh(_ query: SearchQuery, force: Bool) async -> RefreshResult {
        // Serializes refreshes of one search, like the per-key Mutex on Android.
        if let running = inFlight[query.key] { _ = await running.value }
        let task = Task { await performRefresh(query, force: force) }
        inFlight[query.key] = task
        let result = await task.value
        if inFlight[query.key] == task { inFlight[query.key] = nil }
        return result
    }

    private func performRefresh(_ query: SearchQuery, force: Bool) async -> RefreshResult {
        if !force, let cached = searchEntity(query.key), let fetched = Instant.parse(cached.fetchedAt) {
            let age = now().timeIntervalSince(fetched)
            if age >= 0 && age < Self.cacheTtlSeconds { return .usedCache }
        }
        if force {
            if let last = lastForcedAt[query.key] {
                let elapsed = monotonic() - last
                if elapsed >= 0 && elapsed < Self.forceCooldownSeconds {
                    return .failed("Подождите 15 секунд перед обновлением")
                }
            }
            lastForcedAt[query.key] = monotonic()
        }
        do {
            let response = try await network.searchFlights(query, force: force)
            let result = try SerpApiMapper.toSearchResult(response, query: query, fetchedAt: now(), airports: airports.airportLookup())
            try applySearch(result, query: query)
            return .updated
        } catch let error as FlightSourceError {
            return .failed(error.userMessage)
        } catch {
            return .failed(FlightSourceError.offline.userMessage)
        }
    }

    /// Atomically replaces everything one search fetch produced (one save).
    func applySearch(_ result: SearchResult, query: SearchQuery) throws {
        try store.write { context in
            var entities: [FlightEntity] = []
            for flight in result.flights {
                // Update in place (upsert, not replace): replacing would drop the favourite.
                let entity = flightEntity(flight.flightId) ?? {
                    let created = FlightEntity(flightId: flight.flightId)
                    context.insert(created)
                    return created
                }()
                entity.update(from: flight)
                for amenity in entity.amenities { context.delete(amenity) }
                for (position, text) in flight.amenities.enumerated() {
                    context.insert(FlightAmenityEntity(position: position, text: text, flight: entity))
                }
                entities.append(entity)
            }

            let search = searchEntity(query.key) ?? {
                let created = SearchEntity(query: query)
                context.insert(created)
                return created
            }()
            search.fetchedAt = result.fetchedAt
            search.rejectedCount = result.rejectedCount
            search.lowestPriceMinor = result.priceInsights?.lowestPriceMinor
            search.priceLevel = result.priceInsights?.priceLevel
            search.typicalLowMinor = result.priceInsights?.typicalLowMinor
            search.typicalHighMinor = result.priceInsights?.typicalHighMinor
            for row in search.results { context.delete(row) }
            for point in search.priceHistory { context.delete(point) }
            for (position, entity) in entities.enumerated() {
                context.insert(SearchResultEntity(position: position, search: search, flight: entity))
            }
            for point in result.priceInsights?.history ?? [] {
                context.insert(PriceHistoryEntity(epochSecond: point.epochSecond, priceMinor: point.priceMinor, search: search))
            }
        }
    }

    // MARK: - Lookups

    private func searchEntity(_ key: String) -> SearchEntity? {
        store.fetch(FetchDescriptor<SearchEntity>(predicate: #Predicate { $0.searchKey == key })).first
    }

    private func flightEntity(_ id: String) -> FlightEntity? {
        store.fetch(FetchDescriptor<FlightEntity>(predicate: #Predicate { $0.flightId == id })).first
    }
}
