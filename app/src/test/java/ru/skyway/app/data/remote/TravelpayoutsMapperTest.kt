package ru.skyway.app.data.remote

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.skyway.app.model.SOURCE_TRAVELPAYOUTS
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.testing.Fixtures
import java.time.Instant

class TravelpayoutsMapperTest {
    private val query = Fixtures.travelpayoutsQuery
    private val fetchedAt = Instant.parse("2026-11-05T00:00:00Z")

    private fun normalize(response: TravelpayoutsResponse, searchQuery: SearchQuery = query) =
        TravelpayoutsMapper.toSearchResult(response, searchQuery, fetchedAt, Fixtures.airports)

    private fun assertInvalid(response: TravelpayoutsResponse, searchQuery: SearchQuery = query) {
        val error = runCatching { normalize(response, searchQuery) }.exceptionOrNull()
        assertEquals(FlightSourceError.InvalidResponse, (error as? FlightSourceException)?.error)
    }

    private fun row(
        origin: String = "PAR",
        destination: String = "FRA",
        originAirport: String = "CDG",
        destinationAirport: String = "FRA",
        price: Long = 12_450,
        airline: String = "AF",
        flightNumber: JsonPrimitive = JsonPrimitive("1118"),
        departureAt: String = "2026-11-20T09:15:00+01:00",
        transfers: Int = 0,
        duration: Int = 80,
    ) = JsonObject(
        mapOf(
            "origin" to JsonPrimitive(origin),
            "destination" to JsonPrimitive(destination),
            "origin_airport" to JsonPrimitive(originAirport),
            "destination_airport" to JsonPrimitive(destinationAirport),
            "price" to JsonPrimitive(price),
            "airline" to JsonPrimitive(airline),
            "flight_number" to flightNumber,
            "departure_at" to JsonPrimitive(departureAt),
            "transfers" to JsonPrimitive(transfers),
            "duration" to JsonPrimitive(duration),
            "duration_to" to JsonPrimitive(duration),
        ),
    )

    @Test
    fun fixtureNormalizesNonstopFlightsSortedByPrice() {
        val result = normalize(Fixtures.travelpayoutsResponse)

        assertEquals(2, result.flights.size)
        assertEquals(0, result.rejectedCount)

        val first = result.flights[0]
        assertEquals("AF1118", first.flightNumber)
        assertEquals("Air France", first.airline)
        assertEquals(1_245_000L, first.priceMinor)
        assertEquals("2026-11-20T08:15:00Z", first.departureUtc)
        assertEquals("2026-11-20T09:35:00Z", first.arrivalUtc)
        assertEquals(80, first.durationMinutes)
        assertEquals(SOURCE_TRAVELPAYOUTS, first.source)
        assertEquals(1_245_000L, result.priceInsights?.lowestPriceMinor)

        val second = result.flights[1]
        assertEquals("LH1031", second.flightNumber)
        assertEquals("Lufthansa", second.airline)
        assertEquals(1_490_000L, second.priceMinor)
    }

    @Test
    fun deduplicatesByFlightIdKeepingCheapestAndSkipsInvalidRows() {
        val response = TravelpayoutsResponse(
            success = true,
            currency = "rub",
            data = listOf(
                row(price = 15_000),
                row(price = 11_000),
                row(transfers = 1), // rejected: not nonstop
                row(departureAt = "2026-12-01T09:15:00+01:00"), // rejected: wrong month
                row(originAirport = "AMS"), // rejected: route mismatch
            ),
        )

        val result = normalize(response)
        assertEquals(1, result.flights.size)
        assertEquals(1_100_000L, result.flights.single().priceMinor)
        assertEquals(3, result.rejectedCount)
    }

    @Test
    fun emptyDataIsValidEmptySearchResult() {
        val result = normalize(TravelpayoutsResponse(success = true, currency = "rub", data = emptyList()))
        assertTrue(result.flights.isEmpty())
        assertEquals(0, result.rejectedCount)
    }

    @Test
    fun rejectsBadCurrencyNegativePriceOrAllInvalidRows() {
        assertInvalid(TravelpayoutsResponse(success = true, currency = "eur", data = listOf(row())))
        assertInvalid(TravelpayoutsResponse(success = true, currency = "rub", data = listOf(row(price = -1))))
        assertInvalid(TravelpayoutsResponse(success = true, currency = "rub", data = null))
        assertInvalid(TravelpayoutsResponse(success = false, error = "internal error"))
    }

    @Test
    fun invalidTokenErrorMapsToUnauthorized() {
        val error = runCatching {
            normalize(TravelpayoutsResponse(success = false, error = "Invalid token"))
        }.exceptionOrNull()
        assertEquals(FlightSourceError.Unauthorized, (error as? FlightSourceException)?.error)
    }
}
