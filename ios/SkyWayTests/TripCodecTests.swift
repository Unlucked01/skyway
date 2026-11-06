import Foundation
import Testing
@testable import SkyWay

@Suite("TripCodec — QR format v1, byte-compatible with Android")
struct TripCodecTests {
    let trip = Fixtures.trip

    @Test func sharedContractAndRoundTrip() throws {
        #expect(trip.flight.priceMinor == 1_234_500)
        #expect(trip.flight.departureUtc == "2026-11-19T09:00:00Z")
        let encoded = try TripCodec.encode(trip)
        #expect(try TripCodec.encode(TripCodec.decode(encoded)) == encoded)
        #expect(try TripCodec.decode(encoded).flight.providerObservedAt == nil)
    }

    @Test func encodingIsByteIdenticalToAndroid() throws {
        // trip-qr-payload.txt: kotlinx JsonObject output for the trip-valid fixture.
        let encoded = try TripCodec.encode(trip)
        #expect(encoded == Fixtures.data("trip-qr-payload.txt"))
        let text = String(decoding: encoded, as: UTF8.self)
        #expect(!text.contains("airplane"), "rich provider fields must not change the QR format")
    }

    @Test func payloadMatchesTripFixture() throws {
        let ours = try JSONSerialization.jsonObject(with: TripCodec.encode(trip)) as! NSDictionary
        let fixture = try JSONSerialization.jsonObject(with: Fixtures.data("trip-valid.json")) as! NSDictionary
        #expect(ours == fixture)
    }

    @Test func androidPayloadImportsAndReencodesToSameBytes() throws {
        // Decoded from a QR rendered by the Android app (docs/verification/screenshots/trip-imported.png).
        let android = Fixtures.data("trip-qr-android.txt")
        let trip = try TripCodec.decode(android)
        #expect(trip.flight.flightNumber == "TK414")
        #expect(trip.flight.origin.city == "Москва · Шереметьево")
        #expect(trip.flight.durationMinutes == 205)
        #expect(trip.importSource == importSourceQr)
        #expect(try TripCodec.encode(trip) == android)
    }

    @Test func androidQrImageIsReadByVision() async throws {
        let payload = try await VisionQrImageReader().read(Fixtures.data("android-trip-qr.png"))
        #expect(payload == Fixtures.data("trip-qr-android.txt"))
    }

    @Test @MainActor func iosQrImageRoundTripsThroughVision() async throws {
        let image = try #require(QRCode.image(for: trip))
        let payload = try await VisionQrImageReader().read(try #require(image.pngData()))
        #expect(try TripCodec.decode(payload).tripId == trip.tripId)
    }

    @Test @MainActor func exportedTripCardDecodesBackToTheTrip() async throws {
        let png = try TripImageExporter.pngData(trip)
        #expect(try TripCodec.decode(await VisionQrImageReader().read(png)) == TripCodec.decode(TripCodec.encode(trip)))
        // The verification tour imports this exact PNG through the Photos picker.
        if let directory = ProcessInfo.processInfo.environment["SKYWAY_EXPORT_DIR"] {
            try png.write(to: URL(fileURLWithPath: directory).appending(path: TripImageExporter.suggestedFileName(trip)))
        }
    }

    @Test func invalidSizeVersionAndPriceRejected() throws {
        let wrongVersion = String(decoding: try TripCodec.encode(trip), as: UTF8.self)
            .replacingOccurrences(of: "\"version\":1", with: "\"version\":2")
        for bytes in [Data(count: 2049), Data("{}".utf8), Data(wrongVersion.utf8)] {
            #expect(throws: TripCodecError.self) { try TripCodec.decode(bytes) }
        }
        var negative = trip
        negative.flight.priceMinor = -1
        #expect(throws: TripCodecError.self) { try TripCodec.encode(negative) }
        var long = trip
        long.flight.airline = String(repeating: "я", count: 49)
        #expect(throws: TripCodecError.self) { try TripCodec.encode(long) }
    }

    @Test func tamperedIdentityRejected() throws {
        let altered = String(decoding: try TripCodec.encode(trip), as: UTF8.self)
            .replacingOccurrences(of: trip.flight.flightId, with: String(repeating: "0", count: 64))
        #expect(throws: TripCodecError.self) { try TripCodec.decode(Data(altered.utf8)) }
    }

    @Test func boundaryUnicodeRoundTrip() throws {
        var flight = trip.flight
        flight.airline = String(repeating: "я", count: 48)
        flight.origin.city = String(repeating: "я", count: 48)
        flight.destination.city = String(repeating: "ю", count: 48)
        flight.baggage = String(repeating: "я", count: 64)
        var boundary = trip
        boundary.flight = flight
        let bytes = try TripCodec.encode(boundary)
        #expect(bytes.count <= 2048)
        #expect(try TripCodec.encode(TripCodec.decode(bytes)) == bytes)
    }

    @Test func durationMustAgreeWithWireTimestamps() {
        var wrong = trip
        wrong.flight.durationMinutes = 1
        #expect(throws: TripCodecError.self) { try TripCodec.encode(wrong) }
    }

    @Test func quotesAndBackslashesEscapeLikeKotlinx() {
        #expect(JSONText.quoted("Air \"France\" \\ Ж") == #""Air \"France\" \\ Ж""#)
        #expect(JSONText.quoted("a\u{01}b") == #""a\u0001b""#)
    }

    @Test func flightIdIsSha256OfCanonicalArray() {
        #expect(
            TripCodec.flightId(number: "AF 123", origin: "CDG", destination: "FRA", departureUtc: "2026-11-19T09:00:00Z")
                == "078801330867d9c3de5b333b3ceeb6da4c96ae3edc21f1be784310d39ce30805"
        )
    }
}
