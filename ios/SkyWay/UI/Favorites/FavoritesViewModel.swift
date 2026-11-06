import Foundation
import Observation

enum FavoritesState: Equatable, Sendable {
    case loading
    case empty
    case content([Flight])
}

enum FavoritesEvent: Equatable, Sendable {
    case flightTapped(String)
    /// Swipe or heart: removes from the store and offers Undo.
    case remove(String)
    case undoRemove
    case findFlightsTapped
}

enum FavoritesEffect: Equatable, Sendable {
    case openFlight(String)
    case showUndo
    case showMessage(String)
    case openSearch
}

@Observable
@MainActor
final class FavoritesViewModel {
    private(set) var state: FavoritesState = .loading
    @ObservationIgnored private let flightRepository: FlightRepository
    @ObservationIgnored private let channel = EffectChannel<FavoritesEffect>()
    @ObservationIgnored private var recentlyRemoved: String?

    var effects: AsyncStream<FavoritesEffect> { channel.stream() }

    init(flightRepository: FlightRepository) {
        self.flightRepository = flightRepository
    }

    func start() async {
        await collect([
            each(flightRepository.observeFavorites()) { [weak self] flights in
                self?.state = flights.isEmpty ? .empty : .content(flights)
            },
        ])
    }

    func send(_ event: FavoritesEvent) {
        switch event {
        case .flightTapped(let id):
            channel.send(.openFlight(id))
        case .remove(let id):
            if setFavorite(id, enabled: false) {
                recentlyRemoved = id
                channel.send(.showUndo)
            }
        case .undoRemove:
            guard let id = recentlyRemoved else { return }
            recentlyRemoved = nil
            setFavorite(id, enabled: true)
        case .findFlightsTapped:
            channel.send(.openSearch)
        }
    }

    @discardableResult
    private func setFavorite(_ id: String, enabled: Bool) -> Bool {
        do {
            try flightRepository.setFavorite(id, enabled: enabled)
            return true
        } catch {
            channel.send(.showMessage("Не удалось обновить избранное"))
            return false
        }
    }
}
