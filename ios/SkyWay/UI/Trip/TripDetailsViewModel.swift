import Foundation
import Observation
import UIKit

struct CachedPrice: Equatable, Sendable {
    var priceMinor: Int64
    var fetchedAt: String
}

struct TripDetailsContent: Equatable, Sendable {
    var trip: SavedTrip
    var qr: UIImage?
    var isExporting = false
    /// Same flight in the latest cached search; nil when it is no longer cached.
    var latestPrice: CachedPrice?
    /// Calendar days until departure (negative for a past trip).
    var daysUntil: Int?

    var isImported: Bool { trip.isImported }
    /// Latest cached price minus the saved snapshot price (negative = cheaper now).
    var priceChangeMinor: Int64? { latestPrice.map { $0.priceMinor - trip.flight.priceMinor } }
}

enum TripDetailsState: Equatable, Sendable {
    case loading
    case notFound
    case content(TripDetailsContent)
}

enum TripDetailsEvent: Equatable, Sendable {
    case saveImage
    case imageSaved(success: Bool)
    case addToCalendar
    case deleteConfirmed
    case startLiveActivity
    case backTapped
}

enum TripDetailsEffect: Equatable, Sendable {
    /// Ask the user where to put the PNG (`.fileExporter`).
    case exportImage(data: Data, fileName: String)
    case openCalendar(Flight)
    case startLiveActivity(SavedTrip)
    case showMessage(String)
    case navigateBack
}

@Observable
@MainActor
final class TripDetailsViewModel {
    private(set) var state: TripDetailsState = .loading
    @ObservationIgnored private let tripId: String
    @ObservationIgnored private let tripRepository: TripRepository
    @ObservationIgnored private let flightRepository: FlightRepository
    @ObservationIgnored private let renderPng: @MainActor (SavedTrip) throws -> Data
    @ObservationIgnored private let now: () -> Date
    @ObservationIgnored private let channel = EffectChannel<TripDetailsEffect>()
    @ObservationIgnored private var loaded: SavedTrip??
    @ObservationIgnored private var qr: UIImage?
    @ObservationIgnored private var latestPrice: CachedPrice?
    @ObservationIgnored private var isExporting = false

    var effects: AsyncStream<TripDetailsEffect> { channel.stream() }

    init(
        tripId: String,
        tripRepository: TripRepository,
        flightRepository: FlightRepository,
        renderPng: @escaping @MainActor (SavedTrip) throws -> Data = TripImageExporter.pngData,
        now: @escaping () -> Date = Date.init
    ) {
        self.tripId = tripId
        self.tripRepository = tripRepository
        self.flightRepository = flightRepository
        self.renderPng = renderPng
        self.now = now
    }

    func start() async {
        var priceTask: Task<Void, Never>?
        defer { priceTask?.cancel() }
        for await trip in tripRepository.observeTrip(tripId) {
            let previous = loaded ?? nil
            if trip != previous { qr = trip.flatMap { QRCode.image(for: $0) } }
            loaded = .some(trip)
            // Follows the trip's flightId into the flights table (store only, no network).
            if trip?.flight.flightId != previous?.flight.flightId {
                priceTask?.cancel()
                latestPrice = nil
                priceTask = trip.map { trip in Task { [weak self] in await self?.followPrice(trip.flight.flightId) } }
            }
            render()
        }
    }

    private func followPrice(_ flightId: String) async {
        for await flight in flightRepository.observeFlight(flightId) {
            guard (loaded ?? nil)?.flight.flightId == flightId else { return }
            latestPrice = flight.map { CachedPrice(priceMinor: $0.priceMinor, fetchedAt: $0.fetchedAt) }
            render()
        }
    }

    func send(_ event: TripDetailsEvent) {
        if event == .backTapped {
            channel.send(.navigateBack)
            return
        }
        guard case .content(let content) = state else { return }
        let trip = content.trip
        switch event {
        case .saveImage:
            guard !isExporting else { return }
            isExporting = true
            render()
            do {
                channel.send(.exportImage(data: try renderPng(trip), fileName: TripImageExporter.suggestedFileName(trip)))
            } catch {
                channel.send(.showMessage("Не удалось подготовить изображение"))
            }
            isExporting = false
            render()
        case .imageSaved(let success):
            channel.send(.showMessage(success ? "Изображение сохранено" : "Не удалось сохранить изображение"))
        case .addToCalendar:
            channel.send(.openCalendar(trip.flight))
        case .deleteConfirmed:
            do {
                try tripRepository.deleteTrip(tripId)
                channel.send(.navigateBack)
            } catch {
                channel.send(.showMessage("Не удалось удалить поездку"))
            }
        case .startLiveActivity:
            channel.send(.startLiveActivity(trip))
        case .backTapped:
            break
        }
    }

    private func render() {
        guard let loaded else { return }
        guard let trip = loaded else {
            state = .notFound
            return
        }
        state = .content(TripDetailsContent(
            trip: trip,
            qr: qr,
            isExporting: isExporting,
            latestPrice: latestPrice,
            daysUntil: trip.flight.daysUntilDeparture(now: now())
        ))
    }
}
