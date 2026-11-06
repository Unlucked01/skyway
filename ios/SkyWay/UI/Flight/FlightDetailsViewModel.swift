import Foundation
import Observation

enum FlightDetailsState: Equatable, Sendable {
    case loading
    case notFound
    /// `pendingSave`: offer shown in the save confirmation, nil while it is closed.
    case content(flight: Flight, isFavorite: Bool, pendingSave: Flight?, isSaving: Bool)
}

enum FlightDetailsEvent: Equatable, Sendable {
    case toggleFavorite
    case saveTapped
    case confirmSave
    case dismissSave
    case addToCalendar
    case backTapped
}

enum FlightDetailsEffect: Equatable, Sendable {
    case openTrip(String)
    case openCalendar(Flight)
    case showMessage(String)
    /// The first trip was just saved: ask for notification permission for departure reminders.
    case requestNotificationPermission
    case navigateBack
}

@Observable
@MainActor
final class FlightDetailsViewModel {
    private(set) var state: FlightDetailsState = .loading
    @ObservationIgnored private let flightId: String
    @ObservationIgnored private let flightRepository: FlightRepository
    @ObservationIgnored private let tripRepository: TripRepository
    @ObservationIgnored private let channel = EffectChannel<FlightDetailsEffect>()
    @ObservationIgnored private var flight: Flight??
    @ObservationIgnored private var favoriteIds: Set<String> = []
    @ObservationIgnored private var pendingSave: Flight?
    @ObservationIgnored private var isSaving = false

    var effects: AsyncStream<FlightDetailsEffect> { channel.stream() }

    init(flightId: String, flightRepository: FlightRepository, tripRepository: TripRepository) {
        self.flightId = flightId
        self.flightRepository = flightRepository
        self.tripRepository = tripRepository
    }

    func start() async {
        await collect([
            each(flightRepository.observeFlight(flightId)) { [weak self] flight in
                self?.flight = .some(flight)
                self?.render()
            },
            each(flightRepository.observeFavoriteIds()) { [weak self] ids in
                self?.favoriteIds = ids
                self?.render()
            },
        ])
    }

    func send(_ event: FlightDetailsEvent) {
        if event == .backTapped {
            channel.send(.navigateBack)
            return
        }
        guard case .content(let flight, let isFavorite, _, _) = state else { return }
        switch event {
        case .toggleFavorite:
            do {
                try flightRepository.setFavorite(flightId, enabled: !isFavorite)
            } catch {
                channel.send(.showMessage("Не удалось обновить избранное"))
            }
        case .saveTapped:
            pendingSave = flight
            render()
        case .dismissSave:
            if !isSaving {
                pendingSave = nil
                render()
            }
        case .confirmSave:
            confirmSave()
        case .addToCalendar:
            channel.send(.openCalendar(flight))
        case .backTapped:
            break
        }
    }

    private func confirmSave() {
        guard let expected = pendingSave, !isSaving else { return }
        isSaving = true
        render()
        defer {
            isSaving = false
            render()
        }
        do {
            switch try tripRepository.save(expected) {
            case .saved(let id, let isFirstTrip):
                if isFirstTrip { channel.send(.requestNotificationPermission) }
                openTrip(id)
            case .existing(let id):
                openTrip(id)
            case .changed(let current):
                // The offer was refreshed meanwhile: ask again with the new price.
                pendingSave = current
                channel.send(.showMessage("Условия изменились. Подтвердите новую цену"))
            case .rejected(let reason):
                pendingSave = nil
                channel.send(.showMessage(reason))
            }
        } catch {
            channel.send(.showMessage("Не удалось сохранить поездку"))
        }
    }

    private func openTrip(_ id: String) {
        pendingSave = nil
        channel.send(.openTrip(id))
    }

    private func render() {
        guard let loaded = flight else { return }
        guard let flight = loaded else {
            state = .notFound
            return
        }
        state = .content(flight: flight, isFavorite: favoriteIds.contains(flight.flightId), pendingSave: pendingSave, isSaving: isSaving)
    }
}
