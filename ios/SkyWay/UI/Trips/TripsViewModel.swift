import Foundation
import Observation

enum TripsState: Equatable, Sendable {
    case loading
    case empty
    /// `upcoming` by departure ascending (the first one is the hero card), `past` most recent first.
    case content(upcoming: [SavedTrip], past: [SavedTrip], nearestDaysUntil: Int?)
}

enum TripsEvent: Equatable, Sendable {
    case tripTapped(String)
    case delete(String)
    case undoDelete
    case findFlightsTapped
    case scanTapped
}

enum TripsEffect: Equatable, Sendable {
    case openTrip(String)
    /// Toast with an "Отменить" action that sends `.undoDelete`.
    case showUndo
    case showMessage(String)
    case openSearch
    case openScanner
}

/// The store is the SSOT: swipe deletes the row there, Undo puts the same snapshot back.
@Observable
@MainActor
final class TripsViewModel {
    private(set) var state: TripsState = .loading
    @ObservationIgnored private let tripRepository: TripRepository
    @ObservationIgnored private let now: () -> Date
    @ObservationIgnored private let channel = EffectChannel<TripsEffect>()
    // Only the latest deletion can be undone, like a single toast.
    @ObservationIgnored private var recentlyDeleted: SavedTrip?

    var effects: AsyncStream<TripsEffect> { channel.stream() }

    init(tripRepository: TripRepository, now: @escaping () -> Date = Date.init) {
        self.tripRepository = tripRepository
        self.now = now
    }

    func start() async {
        await collect([
            each(tripRepository.observeTrips()) { [weak self] trips in
                guard let self else { return }
                state = Self.split(trips, now: now())
            },
        ])
    }

    func send(_ event: TripsEvent) {
        switch event {
        case .tripTapped(let id): channel.send(.openTrip(id))
        case .delete(let id): delete(id)
        case .undoDelete: undo()
        case .findFlightsTapped: channel.send(.openSearch)
        case .scanTapped: channel.send(.openScanner)
        }
    }

    private func delete(_ tripId: String) {
        guard case .content(let upcoming, let past, _) = state,
              let trip = (upcoming + past).first(where: { $0.tripId == tripId })
        else { return }
        do {
            try tripRepository.deleteTrip(tripId)
            recentlyDeleted = trip
            channel.send(.showUndo)
        } catch {
            channel.send(.showMessage("Не удалось удалить поездку"))
        }
    }

    private func undo() {
        guard let trip = recentlyDeleted else { return }
        recentlyDeleted = nil
        do {
            try tripRepository.restoreTrip(trip)
        } catch {
            channel.send(.showMessage("Не удалось вернуть поездку"))
        }
    }

    static func split(_ trips: [SavedTrip], now: Date) -> TripsState {
        if trips.isEmpty { return .empty }
        let stamp = Instant.stamp(now)
        let upcoming = trips.filter { $0.flight.departureUtc >= stamp }.sorted { $0.flight.departureUtc < $1.flight.departureUtc }
        let past = trips.filter { $0.flight.departureUtc < stamp }.sorted { $0.flight.departureUtc > $1.flight.departureUtc }
        return .content(upcoming: upcoming, past: past, nearestDaysUntil: upcoming.first?.flight.daysUntilDeparture(now: now))
    }
}
