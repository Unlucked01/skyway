import CryptoKit
import Foundation

struct TripCodecError: Error, Equatable, LocalizedError {
    let message: String
    var errorDescription: String? { message }
}

/// QR payload format `skyway-saved-flight` v1, byte-compatible with the Android `TripCodec`.
/// Keys are written in the Android order with kotlinx-style compact JSON, so a QR made on one
/// platform decodes and re-encodes to the same bytes on the other.
enum TripCodec {
    static let type = "skyway-saved-flight"
    static let version = 1
    static let maxBytes = 2048

    private static let keys: Set<String> = [
        "type", "version", "tripId", "flightId", "flightNumber", "airline", "origin", "destination",
        "departureUtc", "arrivalUtc", "priceMinor", "currency", "baggage", "providerObservedAt",
        "fetchedAt", "createdAt",
    ]

    static func flightId(number: String, origin: String, destination: String, departureUtc: String) -> String {
        let normalized = normalizeFlightNumber(number)
        let canonical = "[" + [normalized, origin, destination, departureUtc].map(JSONText.quoted).joined(separator: ",") + "]"
        return SHA256.hash(data: Data(canonical.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    static func normalizeFlightNumber(_ number: String) -> String {
        // Java's `\s`: ASCII whitespace only.
        let whitespace: Set<Unicode.Scalar> = [" ", "\t", "\n", "\u{0B}", "\u{0C}", "\r"]
        return String(String.UnicodeScalarView(number.unicodeScalars.filter { !whitespace.contains($0) })).uppercased()
    }

    static func validate(_ trip: SavedTrip) throws {
        try require(UUID(uuidString: trip.tripId)?.uuidString.lowercased() == trip.tripId, "Некорректный ID поездки")
        let flight = trip.flight
        try require(flight.currency == "RUB" && (0...999_999_999_999).contains(flight.priceMinor), "Некорректная цена")
        try require(matches(flight.flightNumber, allowed: Self.isUpperOrDigit, length: 2...16), "Некорректный номер рейса")
        try requireText(flight.airline, maxBytes: 96)
        if let baggage = flight.baggage { try requireText(baggage, maxBytes: 128) }
        for airport in [flight.origin, flight.destination] {
            try require(matches(airport.iata, allowed: Self.isUpper, length: 3...3), "Некорректный код аэропорта")
            try requireText(airport.city, maxBytes: 96)
            try requireText(airport.timezone, maxBytes: 64)
            try require(airport.timezone.unicodeScalars.allSatisfy(\.isASCII), "Некорректный часовой пояс")
            try require(TimeZone(identifier: airport.timezone) != nil, "Некорректный часовой пояс")
        }
        try require(flight.origin.iata != flight.destination.iata, "Аэропорты совпадают")
        let departure = try parseTime(flight.departureUtc)
        let arrival = try parseTime(flight.arrivalUtc)
        let seconds = Int64(arrival.timeIntervalSince(departure))
        try require(
            (60...604_800).contains(seconds) && seconds % 60 == 0 && Int64(flight.durationMinutes) == seconds / 60,
            "Некорректная длительность рейса"
        )
        _ = try parseTime(flight.fetchedAt)
        if let observed = flight.providerObservedAt { _ = try parseTime(observed) }
        _ = try parseTime(trip.createdAt)
        let expected = flightId(
            number: flight.flightNumber, origin: flight.origin.iata,
            destination: flight.destination.iata, departureUtc: flight.departureUtc
        )
        try require(flight.flightId == expected, "ID не соответствует маршруту")
    }

    static func encode(_ trip: SavedTrip) throws -> Data {
        try validate(trip)
        let flight = trip.flight
        func airport(_ value: Airport) -> String {
            "{\"iata\":\(JSONText.quoted(value.iata)),\"city\":\(JSONText.quoted(value.city)),\"timezone\":\(JSONText.quoted(value.timezone))}"
        }
        // Same order as Android: envelope head, Flight fields in declaration order, then createdAt.
        let fields: [(String, String)] = [
            ("type", JSONText.quoted(type)),
            ("version", String(version)),
            ("tripId", JSONText.quoted(trip.tripId)),
            ("flightId", JSONText.quoted(flight.flightId)),
            ("flightNumber", JSONText.quoted(flight.flightNumber)),
            ("airline", JSONText.quoted(flight.airline)),
            ("origin", airport(flight.origin)),
            ("destination", airport(flight.destination)),
            ("departureUtc", JSONText.quoted(flight.departureUtc)),
            ("arrivalUtc", JSONText.quoted(flight.arrivalUtc)),
            ("priceMinor", String(flight.priceMinor)),
            ("currency", JSONText.quoted(flight.currency)),
            ("baggage", flight.baggage.map(JSONText.quoted) ?? "null"),
            ("fetchedAt", JSONText.quoted(flight.fetchedAt)),
            ("providerObservedAt", flight.providerObservedAt.map(JSONText.quoted) ?? "null"),
            ("createdAt", JSONText.quoted(trip.createdAt)),
        ]
        let text = "{" + fields.map { "\(JSONText.quoted($0.0)):\($0.1)" }.joined(separator: ",") + "}"
        let bytes = Data(text.utf8)
        try require(bytes.count <= maxBytes, "Маршрут слишком большой для QR")
        return bytes
    }

    static func decode(_ bytes: Data) throws -> SavedTrip {
        try require(bytes.count <= maxBytes, "QR слишком большой")
        guard let text = String(data: bytes, encoding: .utf8),
              let root = try? JSONSerialization.jsonObject(with: Data(text.utf8), options: []) as? [String: Any]
        else { throw TripCodecError(message: "Неподходящий QR SkyWay") }
        try require(Set(root.keys) == keys, "Неизвестный формат SkyWay")
        try require(root["type"] as? String == type && integer(root["version"]) == Int64(version), "Неподдерживаемая версия QR")

        let departureUtc = try string(root, "departureUtc")
        let arrivalUtc = try string(root, "arrivalUtc")
        let minutes = Int64(try parseTime(arrivalUtc).timeIntervalSince(try parseTime(departureUtc))) / 60
        try require((1...10_080).contains(minutes), "Недопустимая длительность")

        let flight = Flight(
            flightId: try string(root, "flightId"),
            flightNumber: try string(root, "flightNumber"),
            airline: try string(root, "airline"),
            origin: try airport(root["origin"]),
            destination: try airport(root["destination"]),
            departureUtc: departureUtc,
            arrivalUtc: arrivalUtc,
            durationMinutes: Int(minutes),
            priceMinor: try integer(root["priceMinor"]).orThrow(),
            currency: try string(root, "currency"),
            baggage: try optionalString(root, "baggage"),
            fetchedAt: try string(root, "fetchedAt"),
            providerObservedAt: try optionalString(root, "providerObservedAt"),
            source: sourceQrImport
        )
        let trip = SavedTrip(
            tripId: try string(root, "tripId"),
            flight: flight,
            createdAt: try string(root, "createdAt"),
            importSource: importSourceQr
        )
        _ = try encode(trip)
        return trip
    }

    // MARK: - Helpers

    private static func require(_ condition: Bool, _ message: String) throws {
        if !condition { throw TripCodecError(message: message) }
    }

    private static func requireText(_ value: String, maxBytes: Int) throws {
        try require(
            !value.isEmpty && value.utf8.count <= maxBytes && !value.utf16.contains { $0 < 32 },
            "Недопустимая длина или символы"
        )
    }

    private static func parseTime(_ value: String) throws -> Date {
        guard let date = Instant.parse(value) else { throw TripCodecError(message: "Некорректное время") }
        return date
    }

    private static func isUpper(_ scalar: Unicode.Scalar) -> Bool { ("A"..."Z").contains(scalar) }
    private static func isUpperOrDigit(_ scalar: Unicode.Scalar) -> Bool { isUpper(scalar) || ("0"..."9").contains(scalar) }

    private static func matches(_ value: String, allowed: (Unicode.Scalar) -> Bool, length: ClosedRange<Int>) -> Bool {
        length.contains(value.unicodeScalars.count) && value.unicodeScalars.allSatisfy(allowed)
    }

    private static func string(_ object: [String: Any], _ key: String) throws -> String {
        guard let value = object[key] as? String else { throw TripCodecError(message: "Неизвестный формат SkyWay") }
        return value
    }

    private static func optionalString(_ object: [String: Any], _ key: String) throws -> String? {
        if object[key] is NSNull { return nil }
        return try string(object, key)
    }

    /// JSON integers only: booleans and fractions are rejected, like kotlinx `Long` decoding.
    private static func integer(_ value: Any?) -> Int64? {
        guard let number = value as? NSNumber, CFGetTypeID(number) != CFBooleanGetTypeID() else { return nil }
        let double = number.doubleValue
        guard double == double.rounded(), abs(double) < 9.0e15 else { return nil }
        return number.int64Value
    }

    private static func airport(_ value: Any?) throws -> Airport {
        guard let object = value as? [String: Any] else { throw TripCodecError(message: "Неизвестный формат SkyWay") }
        return Airport(iata: try string(object, "iata"), city: try string(object, "city"), timezone: try string(object, "timezone"))
    }
}

private extension Optional where Wrapped == Int64 {
    func orThrow() throws -> Int64 {
        guard let self else { throw TripCodecError(message: "Некорректная цена") }
        return self
    }
}

/// Compact JSON string literals escaped exactly like kotlinx.serialization's `printQuoted`.
enum JSONText {
    static func quoted(_ value: String) -> String {
        var out = "\""
        for scalar in value.unicodeScalars {
            switch scalar {
            case "\"": out += "\\\""
            case "\\": out += "\\\\"
            case "\n": out += "\\n"
            case "\r": out += "\\r"
            case "\t": out += "\\t"
            case "\u{08}": out += "\\b"
            case "\u{0C}": out += "\\f"
            default:
                if scalar.value < 0x20 {
                    out += String(format: "\\u%04x", scalar.value)
                } else {
                    out.unicodeScalars.append(scalar)
                }
            }
        }
        return out + "\""
    }
}
