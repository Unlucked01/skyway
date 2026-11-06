import Foundation
@testable import SkyWay

/// Broadcast helper: every observer gets the current value now and after each change.
@MainActor
final class Subject<Value: Sendable> {
    var value: Value { didSet { for continuation in continuations { continuation.yield(value) } } }
    private var continuations: [AsyncStream<Value>.Continuation] = []

    init(_ value: Value) { self.value = value }

    func stream() -> AsyncStream<Value> {
        let (stream, continuation) = AsyncStream<Value>.makeStream(bufferingPolicy: .bufferingNewest(1))
        continuation.yield(value)
        continuations.append(continuation)
        return stream
    }
}

struct FakeNetwork: FlightNetworkDataSource {
    var result: @Sendable (SearchQuery) throws(FlightSourceError) -> SerpApiResponse

    func searchFlights(_ query: SearchQuery, force: Bool) async throws(FlightSourceError) -> SerpApiResponse {
        try result(query)
    }
}

@MainActor
final class RecordingReminders: TripReminderScheduler {
    var scheduled: [String] = []
    var cancelled: [String] = []
    func schedule(_ trip: SavedTrip) { scheduled.append(trip.tripId) }
    func cancel(tripId: String) { cancelled.append(tripId) }
}

@MainActor
final class FakeAirportRepository: AirportRepository {
    let airports = Subject(Array(Fixtures.airports.values).sorted { $0.city < $1.city })
    func observeAirports() -> AsyncStream<[Airport]> { airports.stream() }
    func airportLookup() -> [String: Airport] { Fixtures.airports }
}

@MainActor
final class FakeTripRepository: TripRepository {
    let trips = Subject<[SavedTrip]>([])
    var saveResult: SaveResult = .saved(id: "trip", isFirstTrip: false)
    var importResult: ImportResult?
    var deleteFails = false
    private(set) var imported: [SavedTrip] = []

    func observeTrips() -> AsyncStream<[SavedTrip]> { trips.stream() }

    func observeTrip(_ tripId: String) -> AsyncStream<SavedTrip?> {
        let source = trips.stream()
        return AsyncStream { continuation in
            let task = Task { @MainActor in
                for await list in source { continuation.yield(list.first { $0.tripId == tripId }) }
                continuation.finish()
            }
            continuation.onTermination = { _ in task.cancel() }
        }
    }

    func observeNextTrip() -> AsyncStream<SavedTrip?> {
        let source = trips.stream()
        return AsyncStream { continuation in
            let task = Task { @MainActor in
                for await list in source { continuation.yield(list.min { $0.flight.departureUtc < $1.flight.departureUtc }) }
                continuation.finish()
            }
            continuation.onTermination = { _ in task.cancel() }
        }
    }

    func save(_ expected: Flight) throws -> SaveResult { saveResult }

    func importTrip(_ trip: SavedTrip) throws -> ImportResult {
        imported.append(trip)
        if let importResult { return importResult }
        let isFirst = trips.value.isEmpty
        trips.value.append(trip)
        return .saved(id: trip.tripId, isFirstTrip: isFirst)
    }

    func deleteTrip(_ tripId: String) throws {
        if deleteFails { throw RepositoryError(message: "fail") }
        trips.value.removeAll { $0.tripId == tripId }
    }

    func restoreTrip(_ trip: SavedTrip) throws {
        if !trips.value.contains(where: { $0.tripId == trip.tripId }) { trips.value.append(trip) }
    }

    func rescheduleReminders() {}
}

@MainActor
final class FakeFlightRepository: FlightRepository {
    let snapshot = Subject(SearchSnapshot())
    let favorites = Subject<[Flight]>([])
    let favoriteIds = Subject<Set<String>>([])
    let recent = Subject<[RecentSearch]>([])
    let cachedDates = Subject<[DatePrice]>([])
    let flight = Subject<Flight?>(nil)
    var refreshResult: RefreshResult = .updated
    private(set) var refreshes: [Bool] = []

    func observeSearch(_ query: SearchQuery) -> AsyncStream<SearchSnapshot> { snapshot.stream() }
    func observeRecentSearches(limit: Int) -> AsyncStream<[RecentSearch]> { recent.stream() }
    func observeCachedDates(_ query: SearchQuery, days: Int) -> AsyncStream<[DatePrice]> { cachedDates.stream() }
    func observeFlight(_ flightId: String) -> AsyncStream<Flight?> { flight.stream() }
    func observeFavorites() -> AsyncStream<[Flight]> { favorites.stream() }
    func observeFavoriteIds() -> AsyncStream<Set<String>> { favoriteIds.stream() }

    func setFavorite(_ flightId: String, enabled: Bool) throws {
        if enabled { favoriteIds.value.insert(flightId) } else { favoriteIds.value.remove(flightId) }
    }

    func clearSearchCache() throws { snapshot.value = SearchSnapshot() }

    func refresh(_ query: SearchQuery, force: Bool) async -> RefreshResult {
        refreshes.append(force)
        return refreshResult
    }
}

/// Lets streams deliver (they hop through the main actor).
@MainActor
func settle() async {
    for _ in 0..<20 { await Task.yield() }
}

/// Collects effects of a ViewModel while `body` runs.
@MainActor
func effects<E: Sendable>(_ stream: AsyncStream<E>, during body: () async throws -> Void) async rethrows -> [E] {
    let box = EffectBox<E>()
    let task = Task { @MainActor in
        for await effect in stream { box.items.append(effect) }
    }
    try await body()
    await settle()
    task.cancel()
    await settle()
    return box.items
}

@MainActor
final class EffectBox<E> {
    var items: [E] = []
}
