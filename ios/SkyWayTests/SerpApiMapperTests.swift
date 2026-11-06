import Foundation
import Testing
@testable import SkyWay

/// Ported from Android `SerpApiMapperTest` (and the backend normalize tests behind it).
@Suite("SerpApi mapper")
struct SerpApiMapperTests {
    private func normalize(_ response: SerpApiResponse, _ query: SearchQuery = Fixtures.query) throws -> SearchResult {
        try SerpApiMapper.toSearchResult(response, query: query, fetchedAt: Fixtures.fetchedAt, airports: Fixtures.airports)
    }

    private func expectInvalid(_ response: SerpApiResponse, _ query: SearchQuery = Fixtures.query, sourceLocation: SourceLocation = #_sourceLocation) {
        #expect(throws: FlightSourceError.invalidResponse, sourceLocation: sourceLocation) { try normalize(response, query) }
    }

    @Test func fixtureNormalizesToSharedContract() throws {
        let result = try normalize(Fixtures.serpApiResponse)
        #expect(result.flights == Fixtures.flights)
        #expect(result.searchKey == Fixtures.query.key)
        #expect(result.fetchedAt == "2026-11-05T00:00:00Z")
        #expect(result.rejectedCount == 1, "connecting row is rejected")
    }

    @Test func rubUtcAndDuplicatesKeepCheapest() throws {
        let response = Fixtures.response(["best_flights": [Fixtures.row(price: 15000)], "other_flights": [Fixtures.row()]])
        let flights = try normalize(response).flights
        #expect(flights.count == 1)
        let flight = flights[0]
        #expect(flight.priceMinor == 1_234_500)
        #expect(flight.departureUtc == "2026-11-19T09:00:00Z")
        #expect(flight.arrivalUtc == "2026-11-19T10:30:00Z")
        #expect(flight.flightNumber == "AF123")
        #expect(flight.baggage == nil)
        #expect(flight.flightId.count == 64)
    }

    @Test func emptyDiffersFromInvalid() throws {
        #expect(try normalize(Fixtures.response(["other_flights": []])).flights.isEmpty)
        expectInvalid(Fixtures.response(["other_flights": [Fixtures.row(price: -1)]]))
        expectInvalid(Fixtures.response([:]))
    }

    @Test func providerNoResultsErrorIsEmptyButOtherErrorsAreInvalid() throws {
        let empty = try normalize(Fixtures.response(["error": "Google Flights hasn't returned any results for this query."]))
        #expect(empty.flights.isEmpty)
        expectInvalid(Fixtures.response(["error": "Invalid departure_id"]))
    }

    @Test func nonRubCurrencyIsInvalid() {
        expectInvalid(Fixtures.response(["search_parameters": ["currency": "EUR"], "other_flights": [Fixtures.row()]]))
    }

    @Test func rejectsOversizeAirlineAndWrongAirports() {
        expectInvalid(Fixtures.response(["other_flights": [Fixtures.row(airline: String(repeating: "я", count: 100))]]))
        expectInvalid(Fixtures.response(["other_flights": [Fixtures.row(arrivalId: "LHR")]]))
        expectInvalid(Fixtures.response(["other_flights": [Fixtures.row(arrivalId: "XXX")]]))
    }

    @Test func nonIntegerPriceAndDateMismatchAreRejected() {
        expectInvalid(Fixtures.response(["other_flights": [Fixtures.row(price: 123.5)]]))
        expectInvalid(Fixtures.response(["other_flights": [Fixtures.row(departure: "2026-11-20 10:00", arrival: "2026-11-20 11:30")]]))
    }

    @Test func badRowsAreCountedNotFatal() throws {
        let result = try normalize(Fixtures.response(["other_flights": [Fixtures.row(), Fixtures.row(price: "free")]]))
        #expect(result.flights.count == 1)
        #expect(result.rejectedCount == 1)
    }

    @Test func dstAmbiguousPairRejected() {
        // 02:10 and 02:40 both happen twice on 2026-10-25 in Paris/Berlin: two valid pairs.
        let response = Fixtures.response(["other_flights": [Fixtures.row(departure: "2026-10-25 02:10", arrival: "2026-10-25 02:40", duration: 30)]])
        expectInvalid(response, SearchQuery(origin: "CDG", destination: "FRA", date: "2026-10-25"))
    }

    @Test func dstResolvedByDurationWhenUnambiguous() throws {
        let response = Fixtures.response(["other_flights": [Fixtures.row(departure: "2026-10-25 02:10", arrival: "2026-10-25 03:10", duration: 120)]])
        let flight = try normalize(response, SearchQuery(origin: "CDG", destination: "FRA", date: "2026-10-25")).flights[0]
        #expect(flight.departureUtc == "2026-10-25T00:10:00Z")
        #expect(flight.arrivalUtc == "2026-10-25T02:10:00Z")
    }

    @Test func dstCandidates() {
        // Spring-forward gap in Paris: 02:30 does not exist; autumn overlap: 02:30 exists twice.
        #expect(SerpApiMapper.candidates(local: "2026-03-29 02:30", zone: "Europe/Paris").isEmpty)
        #expect(SerpApiMapper.candidates(local: "2026-10-25 02:30", zone: "Europe/Paris").count == 2)
        #expect(SerpApiMapper.candidates(local: "2026-11-19 10:00", zone: "Europe/Paris").map(Instant.format) == ["2026-11-19T09:00:00Z"])
    }

    @Test func identityIgnoresNumberSpacing() {
        #expect(
            TripCodec.flightId(number: "AF 123", origin: "CDG", destination: "FRA", departureUtc: "2026-11-19T09:00:00Z")
                == TripCodec.flightId(number: "AF123", origin: "CDG", destination: "FRA", departureUtc: "2026-11-19T09:00:00Z")
        )
    }

    @Test func requestParametersMatchProviderContract() {
        func dict(_ force: Bool) -> [String: String] {
            Dictionary(uniqueKeysWithValues: SerpApiParameters.build(Fixtures.query, apiKey: "secret", force: force).map { ($0.name, $0.value ?? "") })
        }
        let normal = dict(false)
        #expect(normal["engine"] == "google_flights")
        #expect(normal["type"] == "2")
        #expect(normal["stops"] == "1")
        #expect(normal["currency"] == "RUB")
        #expect(normal["hl"] == "ru")
        #expect(normal["adults"] == "1")
        #expect(normal["travel_class"] == "1")
        #expect(normal["departure_id"] == "CDG")
        #expect(normal["arrival_id"] == "FRA")
        #expect(normal["outbound_date"] == "2026-11-19")
        #expect(normal["api_key"] == "secret")
        #expect(normal["no_cache"] == nil)
        #expect(dict(true)["no_cache"] == "true")
    }

    @Test func richFieldsArePresentWhenProviderSendsThem() throws {
        let result = try normalize(Fixtures.serpApiResponse)
        let flight = result.flights[0]
        #expect(flight.airplane == "Airbus A320")
        #expect(flight.legroom == "76 cm")
        #expect(flight.travelClass == "Economy")
        #expect(flight.airlineLogo == "https://www.gstatic.com/flights/airline_logos/70px/AF.png")
        #expect(flight.amenities == ["Average legroom (76 cm)", "In-seat USB outlet", "Carbon emissions estimate: 61 kg"])
        #expect(flight.carbonEmissions == CarbonEmissions(thisFlightGrams: 61_000, typicalForRouteGrams: 66_000, differencePercent: -8))

        let insights = try #require(result.priceInsights)
        #expect(insights.lowestPriceMinor == 1_234_500)
        #expect(insights.priceLevel == "low")
        #expect(insights.typicalLowMinor == 1_300_000)
        #expect(insights.typicalHighMinor == 1_900_000)
        #expect(insights.history.first == PricePoint(epochSecond: 1_793_836_800, priceMinor: 1_500_000))
        #expect(insights.history.count == 3)
    }

    @Test func richFieldsAreOptional() throws {
        let result = try normalize(Fixtures.response(["other_flights": [Fixtures.row()]]))
        let flight = result.flights[0]
        #expect(flight.airplane == nil)
        #expect(flight.legroom == nil)
        #expect(flight.travelClass == nil)
        #expect(flight.airlineLogo == nil)
        #expect(flight.carbonEmissions == nil)
        #expect(flight.amenities.isEmpty)
        #expect(result.priceInsights == nil)
    }

    @Test func malformedRichFieldsDoNotDropTheFlight() throws {
        let broken = Fixtures.row(extra: ["carbon_emissions": "a lot", "airline_logo": [Any]()])
        let result = try normalize(Fixtures.response(["other_flights": [broken], "price_insights": "not an object"]))
        #expect(result.flights.count == 1)
        #expect(result.rejectedCount == 0)
        #expect(result.flights[0].carbonEmissions == nil)
        #expect(result.priceInsights == nil)
    }

    @Test func partialPriceInsightsKeepWhatIsValid() throws {
        let insights: [String: Any] = [
            "price_level": "high",
            "typical_price_range": [1],
            "price_history": [[1_793_836_800, 15000], [1_793_923_200]],
        ]
        let parsed = try #require(try normalize(Fixtures.response(["other_flights": [Fixtures.row()], "price_insights": insights])).priceInsights)
        #expect(parsed.priceLevel == "high")
        #expect(parsed.lowestPriceMinor == nil)
        #expect(parsed.typicalLowMinor == nil, "one-element range is ignored")
        #expect(parsed.history == [PricePoint(epochSecond: 1_793_836_800, priceMinor: 1_500_000)])
    }

    @Test func fixtureRowsDecodeIndependently() {
        let rows = Fixtures.serpApiResponse.otherFlights ?? []
        #expect(rows.count == 2)
        #expect(rows[1].option?.flights.count == 2)
    }

    @Test func httpStatusesMapToSourceErrors() {
        #expect(SerpApiNetworkDataSource.sourceError(status: 401, retryAfter: nil) == .unauthorized)
        #expect(SerpApiNetworkDataSource.sourceError(status: 429, retryAfter: "30") == .rateLimited(retryAfterSeconds: 30))
        #expect(SerpApiNetworkDataSource.sourceError(status: 503, retryAfter: nil) == .unavailable)
        #expect(FlightSourceError.rateLimited(retryAfterSeconds: 30).userMessage == "Лимит запросов. Повторите через 30 сек.")
    }

    @Test func emptyKeyFailsWithoutNetwork() async {
        await #expect(throws: FlightSourceError.missingKey) {
            try await SerpApiNetworkDataSource(apiKey: " ").searchFlights(Fixtures.query, force: false)
        }
        #expect(FlightSourceError.missingKey.userMessage.hasPrefix("Ключ SerpApi не задан"))
    }
}
