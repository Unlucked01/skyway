import Foundation
import SwiftData
import Testing
@testable import SkyWay

/// SwiftData in memory: the store is the SSOT, the network only writes into it.
@MainActor
@Suite("Repositories (in-memory SwiftData)")
struct RepositoryTests {
    let store: LocalStore
    let airports: SwiftDataAirportRepository
    let reminders = RecordingReminders()
    let clock = Clock()

    final class Clock: @unchecked Sendable {
        var now = Instant.parse("2026-11-05T00:00:00Z")!
        var uptime: TimeInterval = 1000
    }

    init() throws {
        store = try LocalStore(inMemory: true)
        airports = SwiftDataAirportRepository(store: store, loadSeed: { Array(Fixtures.airports.values) })
    }

    func flights(_ network: FakeNetwork = FakeNetwork { _ throws(FlightSourceError) in Fixtures.serpApiResponse }) -> OfflineFirstFlightRepository {
        let clock = clock
        return OfflineFirstFlightRepository(store: store, network: network, airports: airports, now: { clock.now }, monotonic: { clock.uptime })
    }

    func trips() -> SwiftDataTripRepository {
        let clock = clock
        return SwiftDataTripRepository(store: store, airports: airports, reminders: reminders, now: { clock.now })
    }

    func first<T: Sendable>(_ stream: AsyncStream<T>) async -> T {
        var iterator = stream.makeAsyncIterator()
        return await iterator.next()!
    }

    @Test func refreshWritesStoreAndObserversSeeIt() async {
        let repo = flights()
        let stream = repo.observeSearch(Fixtures.query)
        var iterator = stream.makeAsyncIterator()
        #expect(await iterator.next()?.fetchedAt == nil)
        #expect(await repo.refresh(Fixtures.query, force: false) == .updated)
        let snapshot = await iterator.next()!
        #expect(snapshot.flights == Fixtures.flights)
        #expect(snapshot.fetchedAt == "2026-11-05T00:00:00Z")
        #expect(snapshot.priceInsights?.history.count == 3)
    }

    @Test func cacheTtlAndForcedCooldown() async {
        let repo = flights()
        #expect(await repo.refresh(Fixtures.query, force: false) == .updated)
        clock.now = clock.now.addingTimeInterval(10 * 60)
        #expect(await repo.refresh(Fixtures.query, force: false) == .usedCache)
        #expect(await repo.refresh(Fixtures.query, force: true) == .updated)
        clock.uptime += 5
        #expect(await repo.refresh(Fixtures.query, force: true) == .failed("Подождите 15 секунд перед обновлением"))
        clock.uptime += 15
        #expect(await repo.refresh(Fixtures.query, force: true) == .updated)
        clock.now = clock.now.addingTimeInterval(16 * 60)
        #expect(await repo.refresh(Fixtures.query, force: false) == .updated)
    }

    @Test func offlineFailureKeepsCachedResults() async {
        _ = await flights().refresh(Fixtures.query, force: false)
        let offline = flights(FakeNetwork { _ throws(FlightSourceError) in throw .offline })
        #expect(await offline.refresh(Fixtures.query, force: true) == .failed(FlightSourceError.offline.userMessage))
        #expect(await first(offline.observeSearch(Fixtures.query)).flights.count == 1)
    }

    @Test func missingKeyMessage() async {
        let repo = flights(FakeNetwork { _ throws(FlightSourceError) in throw .missingKey })
        guard case .failed(let message) = await repo.refresh(Fixtures.query, force: false) else { Issue.record("expected failure"); return }
        #expect(message.hasPrefix("Ключ SerpApi не задан"))
    }

    @Test func recentSearchesAndCachedDatesComeFromStore() async throws {
        let repo = flights()
        _ = await repo.refresh(Fixtures.query, force: false)
        let neighbour = SearchQuery(origin: "CDG", destination: "FRA", date: "2026-11-21")
        try repo.applySearch(SearchResult(searchKey: neighbour.key, fetchedAt: "2026-11-04T00:00:00Z", flights: []), query: neighbour)

        let recent = await first(repo.observeRecentSearches(limit: 3))
        #expect(recent.map(\.query.date) == ["2026-11-19", "2026-11-21"])
        #expect(recent[0].lowestPriceMinor == 1_234_500)
        #expect(recent[1].lowestPriceMinor == nil)

        let dates = await first(repo.observeCachedDates(Fixtures.query, days: 3))
        #expect(dates == [DatePrice(date: "2026-11-19", lowestPriceMinor: 1_234_500), DatePrice(date: "2026-11-21", lowestPriceMinor: nil)])
    }

    @Test func clearCacheKeepsFavouritesAndTrips() async throws {
        let repo = flights()
        _ = await repo.refresh(Fixtures.query, force: false)
        let flight = Fixtures.flights[0]
        try repo.setFavorite(flight.flightId, enabled: true)
        _ = try trips().save(flight)

        try repo.clearSearchCache()

        #expect(await first(repo.observeSearch(Fixtures.query)).fetchedAt == nil)
        #expect(await first(repo.observeFavorites()).map(\.flightId) == [flight.flightId])
        #expect(await first(trips().observeTrips()).count == 1)
        #expect(store.fetch(FetchDescriptor<SearchResultEntity>()).isEmpty)
    }

    @Test func refreshUpdatesFlightInPlaceKeepingFavourite() async throws {
        let repo = flights()
        _ = await repo.refresh(Fixtures.query, force: false)
        try repo.setFavorite(Fixtures.flight.flightId, enabled: true)
        _ = await repo.refresh(Fixtures.query, force: true)
        #expect(await first(repo.observeFavoriteIds()) == [Fixtures.flight.flightId])
        #expect(store.fetch(FetchDescriptor<FlightAmenityEntity>()).count == 3)
    }

    @Test func favouriteNeedsStoredFlight() {
        #expect(throws: RepositoryError.self) { try flights().setFavorite("missing", enabled: true) }
    }

    @Test func saveSnapshotsOnlyTheStoredOffer() async throws {
        let repo = flights()
        _ = await repo.refresh(Fixtures.query, force: false)
        let tripRepo = trips()
        var stale = Fixtures.flight
        stale.priceMinor = 1

        #expect(try tripRepo.save(stale) == .changed(Fixtures.flight))
        guard case .saved(let id, let isFirst) = try tripRepo.save(Fixtures.flight) else { Issue.record("not saved"); return }
        #expect(isFirst)
        #expect(id == id.lowercased())
        #expect(try tripRepo.save(Fixtures.flight) == .existing(id: id))
        #expect(reminders.scheduled == [id])

        var unknown = Fixtures.flight
        unknown.flightId = "missing"
        #expect(try tripRepo.save(unknown) == .rejected("Рейс больше не доступен в памяти приложения"))
    }

    @Test func importDuplicateConflictAndFirstTrip() throws {
        let tripRepo = trips()
        let trip = try TripCodec.decode(Fixtures.data("trip-qr-android.txt"))
        #expect(try tripRepo.importTrip(trip) == .saved(id: trip.tripId, isFirstTrip: true))
        #expect(try tripRepo.importTrip(trip) == .duplicate(id: trip.tripId))
        var changed = trip
        changed.flight.priceMinor += 100
        #expect(try tripRepo.importTrip(changed) == .conflict(id: trip.tripId))
        #expect(reminders.scheduled == [trip.tripId])
    }

    @Test func deleteCancelsRemindersAndRestorePutsSnapshotBack() async throws {
        let tripRepo = trips()
        let trip = try TripCodec.decode(Fixtures.data("trip-qr-android.txt"))
        _ = try tripRepo.importTrip(trip)
        try tripRepo.deleteTrip(trip.tripId)
        #expect(reminders.cancelled == [trip.tripId])
        #expect(await first(tripRepo.observeTrips()).isEmpty)

        try tripRepo.restoreTrip(trip)
        try tripRepo.restoreTrip(trip)
        let restored = await first(tripRepo.observeTrips())
        #expect(restored.count == 1)
        #expect(restored[0].importSource == importSourceQr)
        #expect(await first(tripRepo.observeTrip(trip.tripId))?.flight.flightNumber == "TK414")
    }

    @Test func nextTripIgnoresPastTrips() async throws {
        let tripRepo = trips()
        let future = try TripCodec.decode(Fixtures.data("trip-qr-android.txt"))
        var past = try TripCodec.decode(Fixtures.data("trip-qr-payload.txt"))
        past.tripId = "00000000-0000-0000-0000-000000000001"
        clock.now = Instant.parse("2026-11-20T00:00:00Z")!
        _ = try tripRepo.importTrip(past)
        _ = try tripRepo.importTrip(future)
        #expect(await first(tripRepo.observeNextTrip())?.tripId == future.tripId)
    }
}
