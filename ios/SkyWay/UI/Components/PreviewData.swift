#if DEBUG
import Foundation

/// Fake data for `#Preview`s (same routes as the mockups).
enum PreviewData {
    static let cdg = Airport(iata: "CDG", city: "Париж", timezone: "Europe/Paris")
    static let fra = Airport(iata: "FRA", city: "Франкфурт", timezone: "Europe/Berlin")
    static let svo = Airport(iata: "SVO", city: "Москва · Шереметьево", timezone: "Europe/Moscow")
    static let ist = Airport(iata: "IST", city: "Стамбул", timezone: "Europe/Istanbul")
    static let dxb = Airport(iata: "DXB", city: "Дубай", timezone: "Asia/Dubai")
    static let airports = [cdg, fra, svo, ist, dxb]

    static let now = Instant.parse("2026-11-06T11:32:00Z")!

    static func flight(
        _ number: String, _ airline: String, _ from: Airport, _ to: Airport,
        _ departureUtc: String, minutes: Int, price: Int64
    ) -> Flight {
        let departure = Instant.parse(departureUtc)!
        return Flight(
            flightId: TripCodec.flightId(number: number, origin: from.iata, destination: to.iata, departureUtc: departureUtc),
            flightNumber: number,
            airline: airline,
            origin: from,
            destination: to,
            departureUtc: departureUtc,
            arrivalUtc: Instant.format(departure.addingTimeInterval(TimeInterval(minutes * 60))),
            durationMinutes: minutes,
            priceMinor: price,
            fetchedAt: "2026-11-06T11:32:00Z",
            airplane: "Airbus A319",
            legroom: "74 cm",
            travelClass: "Economy",
            amenities: ["Average legroom (74 cm)", "Wi-Fi for a fee", "In-seat USB outlet", "Stream media to your device"],
            carbonEmissions: CarbonEmissions(thisFlightGrams: 62_000, typicalForRouteGrams: 70_000, differencePercent: -12)
        )
    }

    static let flights: [Flight] = [
        flight("AF1018", "Air France", cdg, fra, "2026-11-20T06:10:00Z", minutes: 75, price: 692_000),
        flight("LH1027", "Lufthansa", cdg, fra, "2026-11-20T08:35:00Z", minutes: 75, price: 748_000),
        flight("AF1040", "Air France", cdg, fra, "2026-11-20T09:05:00Z", minutes: 75, price: 845_000),
        flight("LH1029", "Lufthansa", cdg, fra, "2026-11-20T12:20:00Z", minutes: 80, price: 911_000),
        flight("AF1418", "Air France", cdg, fra, "2026-11-20T16:45:00Z", minutes: 75, price: 1_030_000),
        flight("LH1033", "Lufthansa", cdg, fra, "2026-11-20T19:30:00Z", minutes: 75, price: 1_176_000),
    ]

    static let flight = flights[2]

    static let trip = SavedTrip(tripId: "d2f6734e-e15f-415f-b085-9ef0f631c7c8", flight: flight, createdAt: "2026-11-06T08:53:42Z")
    static let importedTrip = SavedTrip(
        tripId: "48f28d31-2f91-44ad-91cc-c833d87bbdb2",
        flight: flight("TK414", "Turkish Airlines", svo, ist, "2026-12-12T04:40:00Z", minutes: 265, price: 2_130_000),
        createdAt: "2026-11-04T08:49:40Z",
        importSource: importSourceQr
    )
    static let dubaiTrip = SavedTrip(
        tripId: "6f1b0c1e-3a5e-4c55-9d1f-0b8a7f1c2d3e",
        flight: flight("EK131", "Emirates", dxb, svo, "2027-01-03T05:15:00Z", minutes: 335, price: 3_490_000),
        createdAt: "2026-11-05T10:00:00Z"
    )
    static let pastTrip = SavedTrip(
        tripId: "0c2d9e4f-7a1b-4b3c-8d2e-5f6a7b8c9d0e",
        flight: flight("SU1866", "Аэрофлот", svo, ist, "2026-10-14T09:30:00Z", minutes: 190, price: 1_520_000),
        createdAt: "2026-09-27T10:00:00Z"
    )
}
#endif
