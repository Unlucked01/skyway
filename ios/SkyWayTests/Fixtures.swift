import Foundation
@testable import SkyWay

private final class BundleToken {}

/// Shared fixtures from `contracts/fixtures` (copied into the test bundle), as in Android `Fixtures`.
enum Fixtures {
    static let query = SearchQuery(origin: "CDG", destination: "FRA", date: "2026-11-19")
    static let fetchedAt = Instant.parse("2026-11-05T00:00:00Z")!

    static let airports: [String: Airport] = Dictionary(uniqueKeysWithValues: [
        Airport(iata: "CDG", city: "Париж", timezone: "Europe/Paris"),
        Airport(iata: "FRA", city: "Франкфурт", timezone: "Europe/Berlin"),
        Airport(iata: "AMS", city: "Амстердам", timezone: "Europe/Amsterdam"),
        Airport(iata: "LHR", city: "Лондон", timezone: "Europe/London"),
    ].map { ($0.iata, $0) })

    static func data(_ name: String) -> Data {
        let bundle = Bundle(for: BundleToken.self)
        guard let url = bundle.url(forResource: name, withExtension: nil) else { fatalError("Missing fixture \(name)") }
        return try! Data(contentsOf: url)
    }

    static func text(_ name: String) -> String { String(decoding: data(name), as: UTF8.self) }

    /// Normalized form of serpapi-cdg-fra.json (search-valid.json "flights").
    static var flights: [Flight] {
        struct Search: Decodable { let flights: [Flight] }
        return try! JSONDecoder().decode(Search.self, from: data("search-valid.json")).flights
    }

    static var flight: Flight { flights[0] }

    static var trip: SavedTrip {
        SavedTrip(tripId: "12345678-1234-1234-1234-123456789abc", flight: flight, createdAt: "2026-11-05T00:00:00Z")
    }

    static var serpApiResponse: SerpApiResponse {
        try! JSONDecoder().decode(SerpApiResponse.self, from: data("serpapi-cdg-fra.json"))
    }

    static func response(_ object: [String: Any]) -> SerpApiResponse {
        let data = try! JSONSerialization.data(withJSONObject: object)
        return try! JSONDecoder().decode(SerpApiResponse.self, from: data)
    }

    /// One nonstop row, as in the Android/backend test helper `row()`.
    static func row(
        price: Any = 12345,
        departure: String = "2026-11-19 10:00",
        arrival: String = "2026-11-19 11:30",
        arrivalId: String = "FRA",
        airline: String = "Air France",
        duration: Int = 90,
        extra: [String: Any] = [:]
    ) -> [String: Any] {
        var row: [String: Any] = [
            "price": price,
            "total_duration": duration,
            "flights": [[
                "departure_airport": ["id": "CDG", "time": departure],
                "arrival_airport": ["id": arrivalId, "time": arrival],
                "flight_number": "AF 123",
                "airline": airline,
                "duration": duration,
            ]],
        ]
        row.merge(extra) { _, new in new }
        return row
    }

    /// A stored-flight shaped like the demo/preview data.
    static func flight(_ number: String, departureUtc: String, minutes: Int = 75, price: Int64, date: String = "2026-11-19") -> Flight {
        let departure = Instant.parse(departureUtc)!
        return Flight(
            flightId: TripCodec.flightId(number: number, origin: "CDG", destination: "FRA", departureUtc: departureUtc),
            flightNumber: number, airline: "Air France",
            origin: airports["CDG"]!, destination: airports["FRA"]!,
            departureUtc: departureUtc,
            arrivalUtc: Instant.format(departure.addingTimeInterval(TimeInterval(minutes * 60))),
            durationMinutes: minutes, priceMinor: price, fetchedAt: "2026-11-05T00:00:00Z"
        )
    }
}
