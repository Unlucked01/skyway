import CoreImage
import CoreImage.CIFilterBuiltins
import UIKit
import Vision

/// QR rendering with CoreImage (`CIQRCodeGenerator`), error correction M like the Android ZXing renderer.
enum QRCode {
    /// Crisp image with `scale` points per module and a 4-module quiet zone.
    static func image(for payload: Data, scale: CGFloat = 8) -> UIImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = payload
        filter.correctionLevel = "M"
        guard let output = filter.outputImage else { return nil }
        let scaled = output.samplingNearest().transformed(by: CGAffineTransform(scaleX: scale, y: scale))
        guard let cgImage = CIContext(options: [.useSoftwareRenderer: false]).createCGImage(scaled, from: scaled.extent) else { return nil }
        return UIImage(cgImage: cgImage)
    }

    static func image(for trip: SavedTrip, scale: CGFloat = 8) -> UIImage? {
        (try? TripCodec.encode(trip)).flatMap { image(for: $0, scale: scale) }
    }
}

struct QrReadError: Error, LocalizedError {
    let message: String
    var errorDescription: String? { message }
}

/// Reads a SkyWay QR from a picked image (Vision `VNDetectBarcodesRequest`).
protocol QrImageReading: Sendable {
    func read(_ imageData: Data) async throws -> Data
}

struct VisionQrImageReader: QrImageReading {
    static let maxImageBytes = 20 * 1024 * 1024

    func read(_ imageData: Data) async throws -> Data {
        guard imageData.count <= Self.maxImageBytes else { throw QrReadError(message: "Изображение больше 20 МиБ") }
        guard let image = UIImage(data: imageData), let cgImage = image.cgImage else {
            throw QrReadError(message: "Повреждённое изображение")
        }
        let orientation = image.imageOrientation.cgOrientation
        let values: [String] = try await Task.detached(priority: .userInitiated) {
            var seen = Set<String>()
            let request = VNDetectBarcodesRequest()
            request.symbologies = [.qr]
            let vision = (try? VNImageRequestHandler(cgImage: cgImage, orientation: orientation).perform([request])) != nil
                ? (request.results ?? []).compactMap(\.payloadStringValue)
                : []
            if !vision.isEmpty { return vision.filter { seen.insert($0).inserted } }
            // Vision's barcode model may be unavailable (the Simulator has no inference context); CoreImage still reads QR.
            guard let detector = CIDetector(ofType: CIDetectorTypeQRCode, context: nil, options: [CIDetectorAccuracy: CIDetectorAccuracyHigh]) else {
                throw QrReadError(message: "Не удалось распознать изображение")
            }
            return detector.features(in: CIImage(cgImage: cgImage))
                .compactMap { ($0 as? CIQRCodeFeature)?.messageString }
                .filter { seen.insert($0).inserted }
        }.value
        switch values.count {
        case 0: throw QrReadError(message: "QR-код не найден")
        case 1: return Data(values[0].utf8)
        default: throw QrReadError(message: "Выберите изображение с одним QR-кодом")
        }
    }
}

private extension UIImage.Orientation {
    var cgOrientation: CGImagePropertyOrientation {
        switch self {
        case .up: .up
        case .down: .down
        case .left: .left
        case .right: .right
        case .upMirrored: .upMirrored
        case .downMirrored: .downMirrored
        case .leftMirrored: .leftMirrored
        case .rightMirrored: .rightMirrored
        @unknown default: .up
        }
    }
}
