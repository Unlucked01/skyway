package ru.skyway.app.data.remote

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import okhttp3.Headers.Companion.headersOf
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import ru.skyway.app.testing.Fixtures
import java.io.IOException
import java.net.SocketTimeoutException

/** Ported from backend/tests/test_api.py and the former ErrorTextTest. */
class SerpApiNetworkDataSourceTest {
    private class FakeService(private val answer: () -> SerpApiResponse) : SerpApiService {
        val calls = mutableListOf<Map<String, String>>()
        override suspend fun search(parameters: Map<String, String>): SerpApiResponse {
            calls += parameters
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
            .request(okhttp3.Request.Builder().url("https://serpapi.com/search.json").build())
            .build()
        return HttpException(Response.error<SerpApiResponse>(body, raw))
    }

    private suspend fun errorFor(failure: Throwable): FlightSourceError {
        val source = SerpApiNetworkDataSource(FakeService { throw failure }, apiKey = "secret")
        val error = runCatching { source.searchFlights(Fixtures.query, force = false) }.exceptionOrNull()
        return (error as FlightSourceException).error
    }

    @Test
    fun missingKeyFailsBeforeNetwork() = runTest {
        val service = FakeService { Fixtures.serpApiResponse }
        val source = SerpApiNetworkDataSource(service, apiKey = " ")

        val error = runCatching { source.searchFlights(Fixtures.query, force = false) }.exceptionOrNull()

        assertEquals(FlightSourceError.MissingKey, (error as FlightSourceException).error)
        assertTrue(service.calls.isEmpty())
        assertTrue(error.error.userMessage().startsWith("Ключ SerpApi не задан"))
    }

    @Test
    fun forcePassesNoCache() = runTest {
        val service = FakeService { Fixtures.serpApiResponse }
        val source = SerpApiNetworkDataSource(service, apiKey = "secret")

        source.searchFlights(Fixtures.query, force = true)
        source.searchFlights(Fixtures.query, force = false)

        assertEquals("true", service.calls[0]["no_cache"])
        assertFalse(service.calls[1].containsKey("no_cache"))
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
