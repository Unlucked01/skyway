import Foundation

/// Pure DTO → domain normalization, ported from Android `SerpApiMapper`: nonstop rows only, RUB,
/// route/date check, local times → UTC via airport time zones (DST resolved by duration),
/// dedup by flightId keeping the cheapest price, rejected rows counted.
enum SerpApiMapper {
    private static let noResultsMarker = "hasn't returned any results"
    private static let placeholderTripId = "00000000-0000-0000-0000-000000000000"
    private static let maxAmenities = 20
    private static let maxText = 512

    static func toSearchResult(
        _ response: SerpApiResponse,
        query: SearchQuery,
        fetchedAt: Date,
        airports: [String: Airport]
    ) throws(FlightSourceError) -> SearchResult {
        let stamp = Instant.stamp(fetchedAt)
        if let message = response.error {
            // SerpApi reports an empty search as an error string; that is a valid empty result.
            if message.range(of: noResultsMarker, options: .caseInsensitive) != nil {
                return SearchResult(searchKey: query.key, fetchedAt: stamp, flights: [])
            }
            throw .invalidResponse
        }
        if response.bestFlights == nil && response.otherFlights == nil { throw .invalidResponse }
        if (response.searchParameters?.currency ?? "RUB") != "RUB" { throw .invalidResponse }

        let rows = (response.bestFlights ?? []) + (response.otherFlights ?? [])
        var order: [String] = []
        var cheapestById: [String: Flight] = [:]
        var rejected = 0
        for row in rows {
            guard let flight = try? toFlight(row, query: query, stamp: stamp, airports: airports) else {
                rejected += 1
                continue
            }
            if let known = cheapestById[flight.flightId] {
                if flight.priceMinor < known.priceMinor { cheapestById[flight.flightId] = flight }
            } else {
                order.append(flight.flightId)
                cheapestById[flight.flightId] = flight
            }
        }
        if !rows.isEmpty && cheapestById.isEmpty { throw .invalidResponse }
        // Stable sort by price: equal prices keep provider order.
        let flights = order.enumerated()
            .map { (index: $0.offset, flight: cheapestById[$0.element]!) }
            .sorted { ($0.flight.priceMinor, $0.index) < ($1.flight.priceMinor, $1.index) }
            .map(\.flight)
        return SearchResult(
            searchKey: query.key,
            fetchedAt: stamp,
            flights: flights,
            rejectedCount: rejected,
            priceInsights: response.priceInsights.flatMap(insights)
        )
    }

    private struct RowRejected: Error {}

    private static func toFlight(_ row: SerpApiRow, query: SearchQuery, stamp: String, airports: [String: Airport]) throws -> Flight {
        guard let option = row.option, option.flights.count == 1 else { throw RowRejected() }
        let segment = option.flights[0]
        guard let origin = airports[segment.departureAirport.id],
              let destination = airports[segment.arrivalAirport.id],
              origin.iata == query.origin, destination.iata == query.destination,
              String(segment.departureAirport.time.prefix(10)) == query.date,
              (1...10_080).contains(segment.duration)
        else { throw RowRejected() }

        let expected = TimeInterval(segment.duration * 60)
        var pairs: [(Date, Date)] = []
        for departure in candidates(local: segment.departureAirport.time, zone: origin.timezone) {
            for arrival in candidates(local: segment.arrivalAirport.time, zone: destination.timezone)
            where arrival.timeIntervalSince(departure) == expected {
                pairs.append((departure, arrival))
            }
        }
        guard pairs.count == 1, option.price >= 0 else { throw RowRejected() }
        let (departure, arrival) = pairs[0]

        let number = TripCodec.normalizeFlightNumber(segment.flightNumber)
        let departureUtc = Instant.format(departure)
        var flight = Flight(
            flightId: TripCodec.flightId(number: number, origin: origin.iata, destination: destination.iata, departureUtc: departureUtc),
            flightNumber: number,
            airline: segment.airline,
            origin: origin,
            destination: destination,
            departureUtc: departureUtc,
            arrivalUtc: Instant.format(arrival),
            durationMinutes: segment.duration,
            priceMinor: option.price * 100,
            fetchedAt: stamp
        )
        // Same rules as a saved trip, so every stored flight can later be saved and shared.
        _ = try TripCodec.encode(SavedTrip(tripId: placeholderTripId, flight: flight, createdAt: stamp))

        // Optional display details; a malformed part is simply left empty.
        let segmentExtras = row.segmentExtras
        let optionExtras = row.optionExtras
        flight.airlineLogo = clean(segmentExtras?.airlineLogo ?? optionExtras?.airlineLogo)
        flight.airplane = clean(segmentExtras?.airplane)
        flight.legroom = clean(segmentExtras?.legroom)
        flight.travelClass = clean(segmentExtras?.travelClass)
        flight.amenities = Array((segmentExtras?.extensions ?? []).compactMap(clean).prefix(maxAmenities))
        let carbon = optionExtras?.carbonEmissions.map {
            CarbonEmissions(thisFlightGrams: $0.thisFlight, typicalForRouteGrams: $0.typicalForThisRoute, differencePercent: $0.differencePercent)
        }
        flight.carbonEmissions = carbon?.isEmpty == false ? carbon : nil
        return flight
    }

    private static func clean(_ value: String?) -> String? {
        guard let trimmed = value?.trimmingCharacters(in: .whitespacesAndNewlines),
              !trimmed.isEmpty, trimmed.count <= maxText
        else { return nil }
        return trimmed
    }

    private static func insights(_ dto: SerpApiPriceInsights) -> PriceInsights? {
        let range = dto.typicalPriceRange.count == 2 ? dto.typicalPriceRange : nil
        var seen = Set<Int64>()
        let history = dto.priceHistory
            .filter { $0.count >= 2 && $0[0] > 0 && $0[1] >= 0 }
            .map { PricePoint(epochSecond: $0[0], priceMinor: $0[1] * 100) }
            .filter { seen.insert($0.epochSecond).inserted }
        let result = PriceInsights(
            lowestPriceMinor: dto.lowestPrice.flatMap { $0 >= 0 ? $0 * 100 : nil },
            priceLevel: dto.priceLevel.flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 },
            typicalLowMinor: range.map { $0[0] * 100 },
            typicalHighMinor: range.map { $0[1] * 100 },
            history: history
        )
        return result.isEmpty ? nil : result
    }

    /// All instants a local wall-clock time `yyyy-MM-dd HH:mm` can mean: 0 in a DST gap, 2 in an overlap.
    static func candidates(local: String, zone identifier: String) -> [Date] {
        guard let zone = TimeZone(identifier: identifier), let naive = parseLocal(local) else { return [] }
        // Offsets in effect around that moment; keep those that map back to the same wall time.
        let offsets = Set([-86_400.0, 0, 86_400].map { zone.secondsFromGMT(for: naive.addingTimeInterval($0)) })
        return offsets
            .map { naive.addingTimeInterval(TimeInterval(-$0)) }
            .filter { zone.secondsFromGMT(for: $0) == Int(naive.timeIntervalSince($0)) }
            .sorted()
    }

    /// The wall time read as if it were UTC.
    private static func parseLocal(_ text: String) -> Date? {
        let pieces = text.split(separator: " ")
        guard pieces.count == 2, pieces[1].count == 5, pieces[1].dropFirst(2).first == ":",
              let day = LocalDay.parse(String(pieces[0])),
              let hour = Int(pieces[1].prefix(2)), let minute = Int(pieces[1].suffix(2)),
              (0..<24).contains(hour), (0..<60).contains(minute)
        else { return nil }
        return day.addingTimeInterval(TimeInterval(hour * 3600 + minute * 60))
    }
}
