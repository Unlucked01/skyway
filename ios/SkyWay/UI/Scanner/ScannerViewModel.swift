import Foundation
import Observation

struct ScannerState: Equatable, Sendable {
    /// Decoded QR waiting for the user's confirmation; the store is untouched until then.
    var preview: SavedTrip?
    var isScanning = false
    var isBusy = false
    var error: String?
}

enum ScannerEvent: Equatable, Sendable {
    case startScanning
    case stopScanning
    case codeDetected(Data)
    case cameraFailed(String)
    case imagePickerOpened
    case imagePicked(Data?)
    case importTapped
    case dismissPreview
}

enum ScannerEffect: Equatable, Sendable {
    case openTrip(String)
    case showMessage(String)
    /// A valid SkyWay QR was decoded: confirm with a haptic.
    case codeFound
    /// The imported trip is the first one: departure reminders need notification permission.
    case requestNotificationPermission
}

@Observable
@MainActor
final class ScannerViewModel {
    private(set) var state = ScannerState()
    @ObservationIgnored private let tripRepository: TripRepository
    @ObservationIgnored private let qrReader: QrImageReading
    @ObservationIgnored private let channel = EffectChannel<ScannerEffect>()
    // Resume the camera if the photo picker is cancelled.
    @ObservationIgnored private var resumeAfterPicker = false

    var effects: AsyncStream<ScannerEffect> { channel.stream() }

    init(tripRepository: TripRepository, qrReader: QrImageReading) {
        self.tripRepository = tripRepository
        self.qrReader = qrReader
    }

    func send(_ event: ScannerEvent) {
        switch event {
        case .startScanning:
            state = ScannerState(isScanning: true)
        case .stopScanning:
            state.isScanning = false
        case .codeDetected(let payload):
            accept(payload)
        case .cameraFailed(let message):
            showError(message)
        case .imagePickerOpened:
            resumeAfterPicker = state.isScanning
            state.isScanning = false
        case .imagePicked(let data):
            imagePicked(data)
        case .importTapped:
            importPreview()
        case .dismissPreview:
            state = ScannerState(isScanning: true)
        }
    }

    private func imagePicked(_ data: Data?) {
        let resume = resumeAfterPicker
        resumeAfterPicker = false
        guard let data else {
            if resume { state = ScannerState(isScanning: true) }
            return
        }
        state.isBusy = true
        state.error = nil
        Task { [weak self, qrReader] in
            do {
                let payload = try await qrReader.read(data)
                self?.accept(payload)
            } catch {
                self?.showError((error as? QrReadError)?.message ?? "Ошибка чтения изображения")
            }
        }
    }

    private func accept(_ payload: Data) {
        // The camera keeps reporting the same code; ignore it while the sheet is open.
        guard state.preview == nil else { return }
        do {
            let trip = try TripCodec.decode(payload)
            state = ScannerState(preview: trip)
            channel.send(.codeFound)
        } catch {
            showError((error as? TripCodecError)?.message ?? "Неподходящий QR SkyWay")
        }
    }

    private func importPreview() {
        guard let trip = state.preview, !state.isBusy else { return }
        state.isBusy = true
        do {
            switch try tripRepository.importTrip(trip) {
            case .saved(let id, let isFirstTrip):
                if isFirstTrip { channel.send(.requestNotificationPermission) }
                openTrip(id, message: nil)
            case .duplicate(let id):
                openTrip(id, message: "Поездка уже добавлена")
            case .conflict(let id):
                openTrip(id, message: "Конфликт с сохранённой поездкой — открыта существующая")
            case .rejected(let reason):
                showError(reason)
            }
        } catch {
            showError("Не удалось сохранить поездку")
        }
    }

    private func openTrip(_ id: String, message: String?) {
        state = ScannerState()
        if let message { channel.send(.showMessage(message)) }
        channel.send(.openTrip(id))
    }

    private func showError(_ message: String) {
        state.isScanning = false
        state.isBusy = false
        state.error = message
    }
}
