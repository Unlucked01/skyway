#if DEBUG
import Foundation
import SwiftData

/// DEBUG ONLY: replaces the store with demo data so every screen can be shown without a SerpApi
/// key. Every flight carries the source "Демо-данные (debug-сборка)", shown on the flight screen.
/// Launch with `-seedDemo`; add `-seedCountdown` for a trip departing in ~3 h (Live Activity).
@MainActor
enum DemoData {
    nonisolated static let source = "Демо-данные (debug-сборка)"

    static func seedIfRequested(_ container: AppContainer, arguments: [String] = ProcessInfo.processInfo.arguments) {
        guard arguments.contains("-seedDemo") else { return }
        do {
            try seed(container, withCountdown: arguments.contains("-seedCountdown"), withTrips: !arguments.contains("-noTrips"))
        } catch {
            print("SkyWayDemo: seeding failed: \(error)")
        }
    }

    /// Fixed id of the demo trip imported "from QR", so `skyway://trip/<id>` can be shown reproducibly.
    nonisolated static let importedTripId = "48f28d31-2f91-44ad-91cc-c833d87bbdb2"

    static func seed(_ container: AppContainer, withCountdown: Bool, withTrips: Bool = true, now: Date = Date()) throws {
        let store = container.store
        // Row by row: batch deletes trip over the relationship graph. Cascades remove the children.
        try store.write { context in
            for row in try context.fetch(FetchDescriptor<SearchEntity>()) { context.delete(row) }
            for row in try context.fetch(FetchDescriptor<FlightEntity>()) { context.delete(row) }
            for row in try context.fetch(FetchDescriptor<TripEntity>()) { context.delete(row) }
            for row in try context.fetch(FetchDescriptor<AirportEntity>()) { context.delete(row) }
        }
        let seeder = Seeder(container: container, now: Date(timeIntervalSince1970: floor(now.timeIntervalSince1970)))
        try seeder.run(withCountdown: withCountdown, withTrips: withTrips)
    }

    @MainActor
    private struct Seeder {
        let container: AppContainer
        let now: Date
        let airports: [String: Airport]
        let today: String
        let baseDate: String

        init(container: AppContainer, now: Date) {
            self.container = container
            self.now = now
            let lookup = Dictionary(BundledAirports.load().map { ($0.iata, $0) }, uniquingKeysWith: { a, _ in a })
            airports = lookup
            today = LocalDay.format(now, in: .current)
            baseDate = LocalDay.adding(days: 14, to: today)!
        }

        func run(withCountdown: Bool, withTrips: Bool) throws {
            // Airports were wiped with everything else: put the reference rows back.
            try container.store.write { context in
                for airport in airports.values {
                    context.insert(AirportEntity(iata: airport.iata, city: airport.city, timezone: airport.timezone))
                }
            }
            let main = [
                flight("AF1040", "Air France", "CDG", "FRA", baseDate, "10:05", 75, 845_000),
                flight("AF1018", "Air France", "CDG", "FRA", baseDate, "07:10", 75, 692_000),
                flight("LH1027", "Lufthansa", "CDG", "FRA", baseDate, "09:35", 75, 748_000, wifi: false),
                flight("LH1029", "Lufthansa", "CDG", "FRA", baseDate, "13:20", 80, 911_000, wifi: false),
                flight("AF1418", "Air France", "CDG", "FRA", baseDate, "17:45", 75, 1_030_000),
                flight("LH1033", "Lufthansa", "CDG", "FRA", baseDate, "20:30", 75, 1_176_000, wifi: false),
            ]
            let istanbul = flight("TK1430", "Turkish Airlines", "IST", "DXB", day(36), "07:40", 265, 2_130_000)
            let dubai = flight("EK131", "Emirates", "DXB", "SVO", day(58), "09:15", 335, 3_490_000)
            let moscow = flight("TK414", "Turkish Airlines", "SVO", "IST", day(36), "07:40", 205, 2_130_000)

            // Neighbouring dates feed the date strip; older, so they stay out of "Недавние".
            try search(LocalDay.adding(days: -3, to: baseDate)!, [flight("AF1012", "Air France", "CDG", "FRA", LocalDay.adding(days: -3, to: baseDate)!, "08:00", 75, 720_000)], hoursAgo: 5)
            try search(LocalDay.adding(days: -1, to: baseDate)!, [flight("AF1016", "Air France", "CDG", "FRA", LocalDay.adding(days: -1, to: baseDate)!, "08:40", 75, 790_000)], hoursAgo: 4)
            try search(LocalDay.adding(days: 2, to: baseDate)!, [flight("AF1020", "Air France", "CDG", "FRA", LocalDay.adding(days: 2, to: baseDate)!, "09:00", 75, 810_000)], hoursAgo: 3)
            let storedDubai = try search(day(58), [dubai], hoursAgo: 2)[0]
            try search(day(36), [istanbul], hoursAgo: 1)
            let storedMain = try search(baseDate, main, hoursAgo: 0)

            try container.flightRepository.setFavorite(main[2].flightId, enabled: true)
            try container.flightRepository.setFavorite(dubai.flightId, enabled: true)

            let trips = container.tripRepository
            // Without trips the first save shows the notification permission prompt.
            guard withTrips else { return }
            _ = try trips.save(storedMain[0])
            _ = try trips.save(storedDubai)
            _ = try trips.importTrip(SavedTrip(
                tripId: DemoData.importedTripId, flight: moscow,
                createdAt: Instant.stamp(now.addingTimeInterval(-2 * 86_400))
            ))
            // A past trip: inserted directly, saving would schedule reminders for nothing.
            let past = flight("SU1866", "Аэрофлот", "SVO", "LED", day(-23), "12:30", 90, 1_520_000)
            try container.store.write { context in
                context.insert(TripEntity(SavedTrip(
                    tripId: UUID().uuidString.lowercased(), flight: past,
                    createdAt: Instant.stamp(now.addingTimeInterval(-40 * 86_400))
                )))
            }

            if withCountdown {
                let soon = Date(timeIntervalSince1970: (now.timeIntervalSince1970 / 60).rounded(.down) * 60 + 3 * 3600)
                let zone = TimeZone(identifier: airports["CDG"]!.timezone)!
                let date = LocalDay.format(soon, in: zone)
                let parts = LocalDay.calendar(in: zone).dateComponents([.hour, .minute], from: soon)
                let countdown = flight("AF1100", "Air France", "CDG", "FRA", date, String(format: "%02d:%02d", parts.hour!, parts.minute!), 75, 905_000)
                _ = try trips.save(try search(date, [countdown], hoursAgo: 6)[0])
            }
        }

        private func day(_ offset: Int) -> String { LocalDay.adding(days: offset, to: today)! }

        /// Writes one cached search; returns the flights exactly as stored (save compares with the store).
        @discardableResult
        private func search(_ date: String, _ flights: [Flight], hoursAgo: Double) throws -> [Flight] {
            let first = flights[0]
            let query = SearchQuery(origin: first.origin.iata, destination: first.destination.iata, date: date)
            let fetchedAt = Instant.stamp(now.addingTimeInterval(-hoursAgo * 3600))
            let stamped = flights.map { var flight = $0; flight.fetchedAt = fetchedAt; return flight }
            try (container.flightRepository as! OfflineFirstFlightRepository)
                .applySearch(SearchResult(searchKey: query.key, fetchedAt: fetchedAt, flights: stamped), query: query)
            return stamped
        }

        private func flight(
            _ number: String, _ airline: String, _ from: String, _ to: String,
            _ date: String, _ time: String, _ minutes: Int, _ priceMinor: Int64, wifi: Bool = true
        ) -> Flight {
            let origin = airports[from]!, destination = airports[to]!
            let zone = TimeZone(identifier: origin.timezone)!
            let hour = Int(time.prefix(2))!, minute = Int(time.suffix(2))!
            var components = LocalDay.calendar(in: zone).dateComponents([.year, .month, .day], from: LocalDay.parse(date, in: zone)!)
            components.hour = hour
            components.minute = minute
            let departure = LocalDay.calendar(in: zone).date(from: components)!
            let departureUtc = Instant.format(departure)
            return Flight(
                flightId: TripCodec.flightId(number: number, origin: from, destination: to, departureUtc: departureUtc),
                flightNumber: number,
                airline: airline,
                origin: origin,
                destination: destination,
                departureUtc: departureUtc,
                arrivalUtc: Instant.format(departure.addingTimeInterval(TimeInterval(minutes * 60))),
                durationMinutes: minutes,
                priceMinor: priceMinor,
                fetchedAt: Instant.stamp(now),
                source: DemoData.source,
                airplane: minutes > 200 ? "Boeing 777" : "Airbus A319",
                legroom: "74 cm",
                travelClass: "Economy",
                amenities: ["Average legroom (74 cm)"] + (wifi ? ["Wi-Fi for a fee"] : []) + ["In-seat USB outlet", "Stream media to your device"],
                carbonEmissions: CarbonEmissions(thisFlightGrams: 62_000, typicalForRouteGrams: 70_000, differencePercent: -12)
            )
        }
    }
}
#endif
