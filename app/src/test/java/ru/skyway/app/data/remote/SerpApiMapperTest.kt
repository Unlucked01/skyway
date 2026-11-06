package ru.skyway.app.data.remote

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.skyway.app.model.CarbonEmissions
import ru.skyway.app.model.PricePoint
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.TripCodec
import ru.skyway.app.testing.Fixtures
import java.time.Instant

/** Ported from backend/tests/test_normalize.py and its fixtures. */
class SerpApiMapperTest {
    private val fetchedAt = Instant.parse("2026-11-05T00:00:00Z")
    private val query = Fixtures.query

    private fun normalize(response: SerpApiResponse, searchQuery: SearchQuery = query) =
        SerpApiMapper.toSearchResult(response, searchQuery, fetchedAt, Fixtures.airports)

    private fun assertInvalid(response: SerpApiResponse, searchQuery: SearchQuery = query) {
        val error = runCatching { normalize(response, searchQuery) }.exceptionOrNull()
        assertTrue("expected FlightSourceException, got $error", error is FlightSourceException)
        assertEquals(FlightSourceError.InvalidResponse, (error as FlightSourceException).error)
    }

    /** One nonstop row, as in the backend test helper `raw()`. */
    private fun row(
        price: JsonElement = JsonPrimitive(12345),
        departure: String = "2026-11-19 10:00",
        arrival: String = "2026-11-19 11:30",
        arrivalId: String = "FRA",
        airline: String = "Air France",
        duration: Int = 90,
    ): JsonObject = JsonObject(
        mapOf(
            "price" to price,
            "total_duration" to JsonPrimitive(duration),
            "flights" to JsonArray(
                listOf(
                    JsonObject(
                        mapOf(
                            "departure_airport" to JsonObject(mapOf("id" to JsonPrimitive("CDG"), "time" to JsonPrimitive(departure))),
                            "arrival_airport" to JsonObject(mapOf("id" to JsonPrimitive(arrivalId), "time" to JsonPrimitive(arrival))),
                            "flight_number" to JsonPrimitive("AF 123"),
                            "airline" to JsonPrimitive(airline),
                            "duration" to JsonPrimitive(duration),
                        ),
                    ),
                ),
            ),
        ),
    )

    @Test
    fun fixtureNormalizesToSharedContract() {
        val result = normalize(Fixtures.serpApiResponse)

        assertEquals(Fixtures.flights, result.flights)
        assertEquals(query.key, result.searchKey)
        assertEquals("2026-11-05T00:00:00Z", result.fetchedAt)
        assertEquals("connecting row is rejected", 1, result.rejectedCount)
    }

    @Test
    fun rubUtcAndDuplicatesKeepCheapest() {
        val response = SerpApiResponse(bestFlights = listOf(row(JsonPrimitive(15000))), otherFlights = listOf(row()))

        val flight = normalize(response).flights.single()

        assertEquals(1_234_500L, flight.priceMinor)
        assertEquals("2026-11-19T09:00:00Z", flight.departureUtc)
        assertEquals("2026-11-19T10:30:00Z", flight.arrivalUtc)
        assertEquals("AF123", flight.flightNumber)
        assertNull(flight.baggage)
        assertNull(flight.providerObservedAt)
        assertEquals(64, flight.flightId.length)
    }

    @Test
    fun emptyDiffersFromInvalid() {
        assertTrue(normalize(SerpApiResponse(otherFlights = emptyList())).flights.isEmpty())
        assertInvalid(SerpApiResponse(otherFlights = listOf(row(JsonPrimitive(-1)))))
        assertInvalid(SerpApiResponse())
    }

    @Test
    fun providerNoResultsErrorIsEmptyButOtherErrorsAreInvalid() {
        val empty = normalize(SerpApiResponse(error = "Google Flights hasn't returned any results for this query."))
        assertTrue(empty.flights.isEmpty())
        assertInvalid(SerpApiResponse(error = "Invalid departure_id"))
    }

    @Test
    fun nonRubCurrencyIsInvalid() {
        assertInvalid(SerpApiResponse(searchParameters = SerpApiSearchParameters("EUR"), otherFlights = listOf(row())))
    }

    @Test
    fun rejectsOversizeAirlineAndWrongAirports() {
        assertInvalid(SerpApiResponse(otherFlights = listOf(row(airline = "я".repeat(100)))))
        assertInvalid(SerpApiResponse(otherFlights = listOf(row(arrivalId = "LHR"))))
        assertInvalid(SerpApiResponse(otherFlights = listOf(row(arrivalId = "XXX"))))
    }

    @Test
    fun nonIntegerPriceAndDateMismatchAreRejected() {
        assertInvalid(SerpApiResponse(otherFlights = listOf(row(JsonPrimitive(123.5)))))
        assertInvalid(SerpApiResponse(otherFlights = listOf(row(departure = "2026-11-20 10:00", arrival = "2026-11-20 11:30"))))
    }

    @Test
    fun badRowsAreCountedNotFatal() {
        val response = SerpApiResponse(otherFlights = listOf(row(), row(JsonPrimitive("free"))))
        val result = normalize(response)
        assertEquals(1, result.flights.size)
        assertEquals(1, result.rejectedCount)
    }

    @Test
    fun dstAmbiguousPairRejected() {
        // 02:10 and 02:40 both happen twice on 2026-10-25 in Paris/Berlin: two valid pairs.
        val response = SerpApiResponse(
            otherFlights = listOf(row(departure = "2026-10-25 02:10", arrival = "2026-10-25 02:40", duration = 30)),
        )
        assertInvalid(response, SearchQuery("CDG", "FRA", "2026-10-25"))
    }

    @Test
    fun dstResolvedByDurationWhenUnambiguous() {
        // Departure is ambiguous, but only the first occurrence fits a 60-minute flight to 03:10 local.
        val response = SerpApiResponse(
            otherFlights = listOf(row(departure = "2026-10-25 02:10", arrival = "2026-10-25 03:10", duration = 120)),
        )
        val flight = normalize(response, SearchQuery("CDG", "FRA", "2026-10-25")).flights.single()
        assertEquals("2026-10-25T00:10:00Z", flight.departureUtc)
        assertEquals("2026-10-25T02:10:00Z", flight.arrivalUtc)
    }

    @Test
    fun identityIgnoresNumberSpacing() {
        assertEquals(
            TripCodec.flightId("AF 123", "CDG", "FRA", "2026-11-19T09:00:00Z"),
            TripCodec.flightId("AF123", "CDG", "FRA", "2026-11-19T09:00:00Z"),
        )
    }

    @Test
    fun requestParametersMatchProviderContract() {
        val normal = SerpApiParameters.build(query, apiKey = "secret", force = false)
        assertEquals("google_flights", normal["engine"])
        assertEquals("2", normal["type"])
        assertEquals("1", normal["stops"])
        assertEquals("RUB", normal["currency"])
        assertEquals("ru", normal["hl"])
        assertEquals("1", normal["adults"])
        assertEquals("1", normal["travel_class"])
        assertEquals("CDG", normal["departure_id"])
        assertEquals("FRA", normal["arrival_id"])
        assertEquals("2026-11-19", normal["outbound_date"])
        assertEquals("secret", normal["api_key"])
        assertFalse(normal.containsKey("no_cache"))
        assertEquals("true", SerpApiParameters.build(query, "secret", force = true)["no_cache"])
    }

    @Test
    fun richFieldsArePresentWhenProviderSendsThem() {
        val result = normalize(Fixtures.serpApiResponse)
        val flight = result.flights.single()

        assertEquals("Airbus A320", flight.airplane)
        assertEquals("76 cm", flight.legroom)
        assertEquals("Economy", flight.travelClass)
        assertEquals("https://www.gstatic.com/flights/airline_logos/70px/AF.png", flight.airlineLogo)
        assertEquals(listOf("Average legroom (76 cm)", "In-seat USB outlet", "Carbon emissions estimate: 61 kg"), flight.amenities)
        assertEquals(CarbonEmissions(61_000, 66_000, -8), flight.carbonEmissions)

        val insights = result.priceInsights!!
        assertEquals(1_234_500L, insights.lowestPriceMinor)
        assertEquals("low", insights.priceLevel)
        assertEquals(1_300_000L, insights.typicalLowMinor)
        assertEquals(1_900_000L, insights.typicalHighMinor)
        assertEquals(PricePoint(1_793_836_800, 1_500_000), insights.history.first())
        assertEquals(3, insights.history.size)
    }

    @Test
    fun richFieldsAreOptional() {
        val result = normalize(SerpApiResponse(otherFlights = listOf(row())))
        val flight = result.flights.single()

        assertNull(flight.airplane)
        assertNull(flight.legroom)
        assertNull(flight.travelClass)
        assertNull(flight.airlineLogo)
        assertNull(flight.carbonEmissions)
        assertTrue(flight.amenities.isEmpty())
        assertNull(result.priceInsights)
    }

    @Test
    fun malformedRichFieldsDoNotDropTheFlight() {
        val broken = JsonObject(
            row() + mapOf(
                "carbon_emissions" to JsonPrimitive("a lot"),
                "airline_logo" to JsonArray(emptyList()),
            ),
        )
        val response = SerpApiResponse(
            otherFlights = listOf(broken),
            priceInsights = JsonPrimitive("not an object"),
        )

        val result = normalize(response)

        assertEquals(1, result.flights.size)
        assertEquals(0, result.rejectedCount)
        assertNull(result.flights.single().carbonEmissions)
        assertNull(result.priceInsights)
    }

    @Test
    fun partialPriceInsightsKeepWhatIsValid() {
        val insights = JsonObject(
            mapOf(
                "price_level" to JsonPrimitive("high"),
                "typical_price_range" to JsonArray(listOf(JsonPrimitive(1))),
                "price_history" to JsonArray(
                    listOf(
                        JsonArray(listOf(JsonPrimitive(1_793_836_800), JsonPrimitive(15000))),
                        JsonArray(listOf(JsonPrimitive(1_793_923_200))),
                    ),
                ),
            ),
        )
        val result = normalize(SerpApiResponse(otherFlights = listOf(row()), priceInsights = insights))

        val parsed = result.priceInsights!!
        assertEquals("high", parsed.priceLevel)
        assertNull(parsed.lowestPriceMinor)
        assertNull("one-element range is ignored", parsed.typicalLowMinor)
        assertEquals(listOf(PricePoint(1_793_836_800, 1_500_000)), parsed.history)
    }

    @Test
    fun fixtureRowsAreRawJson() {
        // Guards the "one bad row does not break the response" design of the DTO.
        val raw = Fixtures.serpApiResponse.otherFlights.orEmpty()
        assertEquals(2, raw.size)
        assertEquals(2, raw[1].jsonObject.getValue("flights").jsonArray.size)
    }
}
