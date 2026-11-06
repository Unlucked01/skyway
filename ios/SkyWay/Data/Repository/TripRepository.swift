import Foundation
import SwiftData

@MainActor
protocol TripRepository: AnyObject {
    func observeTrips() -> AsyncStream<[SavedTrip]>
    func observeTrip(_ tripId: String) -> AsyncStream<SavedTrip?>
    /// The nearest trip departing now or later. "Now" is fixed when the stream starts.
    func observeNextTrip() -> AsyncStream<SavedTrip?>
    /// Saves a snapshot of `expected` only if the store still holds exactly that offer.
    func save(_ expected: Flight) throws -> SaveResult
    func importTrip(_ trip: SavedTrip) throws -> ImportResult
    func deleteTrip(_ tripId: String) throws
    /// Puts back a trip removed by `deleteTrip` (Undo); a no-op if it is already there.
    func restoreTrip(_ trip: SavedTrip) throws
    /// Re-plans reminders of all upcoming trips (after notification permission is granted).
    func rescheduleReminders()
}

/// Keeps departure reminders in step with the trips table; called by the trip repository.
@MainActor
protocol TripReminderScheduler: AnyObject {
    func schedule(_ trip: SavedTrip)
    func cancel(tripId: String)
}

@MainActor
final class NoReminders: TripReminderScheduler {
    func schedule(_ trip: SavedTrip) {}
    func cancel(tripId: String) {}
}

/// SwiftData is the source of truth; departure reminders follow every insert and delete.
@MainActor
final class SwiftDataTripRepository: TripRepository {
    private let store: LocalStore
    private let airports: AirportRepository
    private let reminders: TripReminderScheduler
    private let now: () -> Date

    init(store: LocalStore, airports: AirportRepository, reminders: TripReminderScheduler = NoReminders(), now: @escaping () -> Date = Date.init) {
        self.store = store
        self.airports = airports
        self.reminders = reminders
        self.now = now
    }

    func observeTrips() -> AsyncStream<[SavedTrip]> {
        store.observe { [store] in
            store.fetch(FetchDescriptor<TripEntity>(sortBy: [SortDescriptor(\.departureUtc)])).map(\.domain)
        }
    }

    func observeTrip(_ tripId: String) -> AsyncStream<SavedTrip?> {
        store.observe { [store] in
            store.fetch(FetchDescriptor<TripEntity>(predicate: #Predicate { $0.tripId == tripId })).first?.domain
        }
    }

    func observeNextTrip() -> AsyncStream<SavedTrip?> {
        let nowUtc = Instant.stamp(now())
        return store.observe { [store] in
            var descriptor = FetchDescriptor<TripEntity>(
                predicate: #Predicate { $0.departureUtc >= nowUtc },
                sortBy: [SortDescriptor(\.departureUtc)]
            )
            descriptor.fetchLimit = 1
            return store.fetch(descriptor).first?.domain
        }
    }

    func deleteTrip(_ tripId: String) throws {
        try store.write { context in
            for row in try context.fetch(FetchDescriptor<TripEntity>(predicate: #Predicate { $0.tripId == tripId })) {
                context.delete(row)
            }
        }
        reminders.cancel(tripId: tripId)
    }

    func restoreTrip(_ trip: SavedTrip) throws {
        let inserted = try store.write { context -> Bool in
            if try find(tripId: trip.tripId, flightId: trip.flight.flightId, in: context) != nil { return false }
            context.insert(TripEntity(trip))
            return true
        }
        if inserted { reminders.schedule(trip) }
    }

    func save(_ expected: Flight) throws -> SaveResult {
        var inserted: SavedTrip?
        let lookup = airports.airportLookup()
        let result = try store.write { context -> SaveResult in
            if let existing = try find(tripId: "", flightId: expected.flightId, in: context) {
                return .existing(id: existing.tripId)
            }
            let flightId = expected.flightId
            guard let current = try context.fetch(FetchDescriptor<FlightEntity>(predicate: #Predicate { $0.flightId == flightId }))
                .first?.domain(airports: lookup)
            else { return .rejected("Рейс больше не доступен в памяти приложения") }
            if current != expected { return .changed(current) }

            let trip = SavedTrip(tripId: UUID().uuidString.lowercased(), flight: current, createdAt: Instant.stamp(now()))
            do {
                _ = try TripCodec.encode(trip)
            } catch {
                return .rejected((error as? TripCodecError)?.message ?? "Некорректный маршрут")
            }
            let isFirst = try context.fetchCount(FetchDescriptor<TripEntity>()) == 0
            context.insert(TripEntity(trip))
            inserted = trip
            return .saved(id: trip.tripId, isFirstTrip: isFirst)
        }
        if let inserted { reminders.schedule(inserted) }
        return result
    }

    func importTrip(_ trip: SavedTrip) throws -> ImportResult {
        var toInsert = trip
        toInsert.importSource = importSourceQr
        let result = try store.write { context -> ImportResult in
            guard let payload = try? TripCodec.encode(trip) else { return .rejected("Неподходящий QR SkyWay") }
            if let existing = try find(tripId: trip.tripId, flightId: trip.flight.flightId, in: context) {
                let existingPayload = try? TripCodec.encode(existing.domain)
                return existingPayload == payload ? .duplicate(id: existing.tripId) : .conflict(id: existing.tripId)
            }
            let isFirst = try context.fetchCount(FetchDescriptor<TripEntity>()) == 0
            context.insert(TripEntity(toInsert))
            return .saved(id: trip.tripId, isFirstTrip: isFirst)
        }
        if case .saved = result { reminders.schedule(toInsert) }
        return result
    }

    func rescheduleReminders() {
        let nowUtc = Instant.stamp(now())
        let upcoming = store.fetch(FetchDescriptor<TripEntity>(predicate: #Predicate { $0.departureUtc >= nowUtc }))
        for trip in upcoming { reminders.schedule(trip.domain) }
    }

    private func find(tripId: String, flightId: String, in context: ModelContext) throws -> TripEntity? {
        try context.fetch(FetchDescriptor<TripEntity>(predicate: #Predicate { $0.tripId == tripId || $0.flightId == flightId })).first
    }
}
