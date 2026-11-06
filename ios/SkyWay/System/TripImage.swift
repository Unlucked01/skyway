import CoreTransferable
import SwiftUI
import UniformTypeIdentifiers

/// The shareable trip card: route, times, price and the QR, rendered to PNG with `ImageRenderer`.
struct TripShareCard: View {
    let trip: SavedTrip
    let qr: UIImage?

    var body: some View {
        let flight = trip.flight
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 0) {
                Text("Sky").foregroundStyle(.black)
                Text("Way").foregroundStyle(Color(hex: 0x3B6FC2))
            }
            .font(.system(size: 30, weight: .bold))
            Text("\(flight.origin.iata) → \(flight.destination.iata) · \(flight.routeLabel)")
                .font(.system(size: 26, weight: .semibold))
            Text("\(flight.departureDayLabel) · \(flight.timesLabel)")
                .font(.system(size: 22))
            Text("\(flight.airline) \(flight.flightNumber) · \(flight.priceLabel)")
                .font(.system(size: 22))
            Text("План поездки. Билет не приобретён")
                .font(.system(size: 18))
                .foregroundStyle(Color(white: 0.4))
            if let qr {
                Image(uiImage: qr)
                    .interpolation(.none)
                    .resizable()
                    .frame(width: 520, height: 520)
                    .frame(maxWidth: .infinity)
                    .padding(.top, 12)
            }
        }
        .foregroundStyle(.black)
        .padding(40)
        .frame(width: 640)
        .background(.white)
        .environment(\.colorScheme, .light)
    }
}

enum TripImageExporter {
    static func suggestedFileName(_ trip: SavedTrip) -> String {
        "skyway-\(trip.flight.origin.iata)-\(trip.flight.destination.iata)-\(trip.flight.flightNumber).png"
    }

    @MainActor
    static func pngData(_ trip: SavedTrip) throws -> Data {
        let renderer = ImageRenderer(content: TripShareCard(trip: trip, qr: QRCode.image(for: trip)))
        renderer.scale = 2
        guard let data = renderer.uiImage?.pngData() else { throw QrReadError(message: "PNG не записан") }
        return data
    }

    /// Shared PNGs are placed in Caches/exports and cleaned after 7 days (like Android's cacheDir/exports).
    @MainActor
    static func writeForSharing(_ trip: SavedTrip, now: Date = Date()) throws -> URL {
        let directory = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appending(path: "exports", directoryHint: .isDirectory)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let old = (try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: [.contentModificationDateKey])) ?? []
        for file in old {
            let modified = (try? file.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate) ?? now
            if now.timeIntervalSince(modified) > 7 * 86_400 { try? FileManager.default.removeItem(at: file) }
        }
        let url = directory.appending(path: suggestedFileName(trip))
        try pngData(trip).write(to: url, options: .atomic)
        return url
    }
}

/// `ShareLink` item: the PNG is rendered only when the user actually shares.
struct TripShareImage: Transferable {
    let trip: SavedTrip

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .png) { item in
            let url = try await MainActor.run { try TripImageExporter.writeForSharing(item.trip) }
            return SentTransferredFile(url)
        }
        .suggestedFileName { TripImageExporter.suggestedFileName($0.trip) }
    }
}

/// `.fileExporter` document: the user picks where the PNG goes (Files, iCloud Drive…).
struct PNGDocument: FileDocument {
    static let readableContentTypes: [UTType] = [.png]
    let data: Data

    init(data: Data) { self.data = data }

    init(configuration: ReadConfiguration) throws {
        guard let data = configuration.file.regularFileContents else { throw CocoaError(.fileReadCorruptFile) }
        self.data = data
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}
