import Foundation

extension AirportEntity {
    var domain: Airport { Airport(iata: iata, city: city, timezone: timezone) }
}

extension FlightEntity {
    /// Joins the IATA references with the airport table; unknown codes fall back to the bare code.
    func domain(airports: [String: Airport]) -> Flight {
        let carbon = CarbonEmissions(
            thisFlightGrams: carbonThisFlightGrams,
            typicalForRouteGrams: carbonTypicalGrams,
            differencePercent: carbonDifferencePercent
        )
        return Flight(
            flightId: flightId,
            flightNumber: flightNumber,
            airline: airline,
            origin: airports[originIata] ?? Airport(iata: originIata, city: originIata, timezone: "UTC"),
            destination: airports[destinationIata] ?? Airport(iata: destinationIata, city: destinationIata, timezone: "UTC"),
            departureUtc: departureUtc,
            arrivalUtc: arrivalUtc,
            durationMinutes: durationMinutes,
            priceMinor: priceMinor,
            currency: currency,
            baggage: baggage,
            fetchedAt: fetchedAt,
            providerObservedAt: providerObservedAt,
            source: source,
            airlineLogo: airlineLogo,
            airplane: airplane,
            legroom: legroom,
            travelClass: travelClass,
            // Relationship arrays are unordered.
            amenities: amenities.sorted { $0.position < $1.position }.map(\.text),
            carbonEmissions: carbon.isEmpty ? nil : carbon
        )
    }

    func update(from flight: Flight) {
        flightNumber = flight.flightNumber
        airline = flight.airline
        originIata = flight.origin.iata
        destinationIata = flight.destination.iata
        departureUtc = flight.departureUtc
        arrivalUtc = flight.arrivalUtc
        durationMinutes = flight.durationMinutes
        priceMinor = flight.priceMinor
        currency = flight.currency
        baggage = flight.baggage
        fetchedAt = flight.fetchedAt
        providerObservedAt = flight.providerObservedAt
        source = flight.source
        airlineLogo = flight.airlineLogo
        airplane = flight.airplane
        legroom = flight.legroom
        travelClass = flight.travelClass
        carbonThisFlightGrams = flight.carbonEmissions?.thisFlightGrams
        carbonTypicalGrams = flight.carbonEmissions?.typicalForRouteGrams
        carbonDifferencePercent = flight.carbonEmissions?.differencePercent
    }
}

extension SearchEntity {
    /// Nil when the provider sent no insights for this search.
    var priceInsights: PriceInsights? {
        let insights = PriceInsights(
            lowestPriceMinor: lowestPriceMinor,
            priceLevel: priceLevel,
            typicalLowMinor: typicalLowMinor,
            typicalHighMinor: typicalHighMinor,
            history: priceHistory.sorted { $0.epochSecond < $1.epochSecond }
                .map { PricePoint(epochSecond: $0.epochSecond, priceMinor: $0.priceMinor) }
        )
        return insights.isEmpty ? nil : insights
    }

    /// Cheapest flight this search returned; nil for an empty result.
    var lowestResultPrice: Int64? {
        results.compactMap { $0.flight?.priceMinor }.min()
    }
}

extension TripEntity {
    var domain: SavedTrip {
        SavedTrip(
            tripId: tripId,
            flight: Flight(
                flightId: flightId,
                flightNumber: flightNumber,
                airline: airline,
                origin: Airport(iata: originIata, city: originCity, timezone: originTimezone),
                destination: Airport(iata: destinationIata, city: destinationCity, timezone: destinationTimezone),
                departureUtc: departureUtc,
                arrivalUtc: arrivalUtc,
                durationMinutes: durationMinutes,
                priceMinor: priceMinor,
                currency: currency,
                baggage: baggage,
                fetchedAt: fetchedAt,
                providerObservedAt: providerObservedAt,
                source: source,
                airlineLogo: airlineLogo,
                airplane: airplane,
                legroom: legroom,
                travelClass: travelClass
            ),
            createdAt: createdAt,
            importSource: importSource
        )
    }
}
