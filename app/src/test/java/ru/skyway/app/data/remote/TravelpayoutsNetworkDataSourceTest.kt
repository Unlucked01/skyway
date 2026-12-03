package ru.skyway.app.data.remote

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import okhttp3.Headers.Companion.headersOf
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import ru.skyway.app.testing.Fixtures
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Instant

class TravelpayoutsNetworkDataSourceTest {
    private val query = Fixtures.travelpayoutsQuery
    private val fetchedAt = Instant.parse("2026-11-05T00:00:00Z")

    private class FakeService(private val answer: () -> TravelpayoutsResponse) : TravelpayoutsService {
        val calls = mutableListOf<Pair<String, Map<String, String>>>()

        override suspend fun pricesForDates(
            token: String,
            parameters: Map<String, String>,
        ): TravelpayoutsResponse {
            calls += token to parameters
            return answer()
        }
    }

    private fun httpError(code: Int, headers: Map<String, String> = emptyMap()): HttpException {
        val body = """{"error":"secret details"}""".toResponseBody("application/json".toMediaType())
        val raw = okhttp3.Response.Builder()
            .code(code)
            .message("HTTP $code")
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .headers(headersOf(*headers.flatMap { listOf(it.key, it.value) }.toTypedArray()))
            .request(okhttp3.Request.Builder().url("https://api.travelpayouts.com/aviasales/v3/prices_for_dates").build())
            .build()
        return HttpException(Response.error<TravelpayoutsResponse>(body, raw))
    }

    private suspend fun errorFor(failure: Throwable): FlightSourceError {
        val source = TravelpayoutsNetworkDataSource(FakeService { throw failure }, apiToken = "secret")
        val error = runCatching {
            source.searchFlights(query, force = false, airports = Fixtures.airports, fetchedAt = fetchedAt)
        }.exceptionOrNull()
        return (error as FlightSourceException).error
    }

    @Test
    fun missingTokenFailsBeforeNetwork() = runTest {
        val service = FakeService { Fixtures.travelpayoutsResponse }
        val source = TravelpayoutsNetworkDataSource(service, apiToken = " ")

        val error = runCatching {
            source.searchFlights(query, force = false, airports = Fixtures.airports, fetchedAt = fetchedAt)
        }.exceptionOrNull()

        assertEquals(FlightSourceError.MissingKey, (error as FlightSourceException).error)
        assertTrue(service.calls.isEmpty())
        assertTrue(error.error.userMessage().startsWith("Токен Travelpayouts не задан"))
    }

    @Test
    fun sendsAccessTokenHeaderAndNormalizesResponse() = runTest {
        val service = FakeService { Fixtures.travelpayoutsResponse }
        val source = TravelpayoutsNetworkDataSource(service, apiToken = "tp-token")

        val result = source.searchFlights(query, force = false, airports = Fixtures.airports, fetchedAt = fetchedAt)

        assertEquals(2, service.calls.size)
        assertEquals("tp-token", service.calls[0].first)
        assertEquals("CDG", service.calls[0].second["origin"])
        assertEquals("FRA", service.calls[0].second["destination"])
        assertEquals("2026-11-20", service.calls[0].second["departure_at"])
        assertEquals("2026-11", service.calls[1].second["departure_at"])
        assertEquals("true", service.calls[0].second["direct"])
        assertEquals(2, result.flights.size)
    }

    @Test
    fun httpAndTransportFailuresMapToDistinctErrors() = runTest {
        assertEquals(FlightSourceError.Unauthorized, errorFor(httpError(401)))
        assertEquals(FlightSourceError.Unauthorized, errorFor(httpError(403)))
        assertEquals(FlightSourceError.RateLimited(31), errorFor(httpError(429, mapOf("Retry-After" to "31"))))
        assertEquals(FlightSourceError.RateLimited(null), errorFor(httpError(429)))
        assertEquals(FlightSourceError.Unavailable, errorFor(httpError(503)))
        assertEquals(FlightSourceError.Unavailable, errorFor(SocketTimeoutException("timeout")))
        assertEquals(FlightSourceError.Offline, errorFor(IOException("no route")))
        assertEquals(FlightSourceError.InvalidResponse, errorFor(SerializationException("broken json")))
    }

    @Test
    fun userMessagesAreActionableAndHideSecrets() {
        val errors = listOf(
            FlightSourceError.MissingKey,
            FlightSourceError.Unauthorized,
            FlightSourceError.RateLimited(31),
            FlightSourceError.Unavailable,
            FlightSourceError.Offline,
            FlightSourceError.InvalidResponse,
        )
        val messages = errors.map { it.userMessage() }

        assertEquals(messages.size, messages.toSet().size)
        assertTrue(FlightSourceError.RateLimited(31).userMessage().contains("31"))
        assertTrue(FlightSourceError.InvalidResponse.userMessage().contains("данные"))
        assertNotEquals(FlightSourceError.Unauthorized.userMessage(), FlightSourceError.Unavailable.userMessage())
        assertTrue(messages.none { it.contains("secret") })
    }
}
