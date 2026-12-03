package ru.skyway.app.data.remote

import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import ru.skyway.app.model.Airport
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.SearchResult
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant

/**
 * Provider-agnostic network boundary.
 * Only the repository talks to it; UI never does, and provider DTOs never leak out.
 */
interface FlightNetworkDataSource {
    /** Fetches and normalizes flights into domain [SearchResult], or throws [FlightSourceException]. */
    suspend fun searchFlights(
        query: SearchQuery,
        force: Boolean,
        airports: Map<String, Airport>,
        fetchedAt: Instant,
    ): SearchResult
}

class TravelpayoutsNetworkDataSource(
    private val service: TravelpayoutsService,
    private val apiToken: String,
) : FlightNetworkDataSource {

    override suspend fun searchFlights(
        query: SearchQuery,
        force: Boolean,
        airports: Map<String, Airport>,
        fetchedAt: Instant,
    ): SearchResult {
        if (apiToken.isBlank()) throw FlightSourceException(FlightSourceError.MissingKey)
        val response = try {
            service.pricesForDates(
                token = apiToken,
                parameters = TravelpayoutsParameters.buildExactDate(query),
            )
        } catch (e: HttpException) {
            throw FlightSourceException(e.toSourceError())
        } catch (e: SerializationException) {
            throw FlightSourceException(FlightSourceError.InvalidResponse)
        } catch (e: InterruptedIOException) {
            // Includes SocketTimeoutException.
            throw FlightSourceException(FlightSourceError.Unavailable)
        } catch (e: IOException) {
            throw FlightSourceException(FlightSourceError.Offline)
        }
        // Best-effort month prefetch so neighbouring dates (±3 days) get prices in Room immediately.
        val monthResponse = runCatching {
            service.pricesForDates(
                token = apiToken,
                parameters = TravelpayoutsParameters.buildMonth(query),
            )
        }.getOrNull()
        return TravelpayoutsMapper.toSearchResult(
            response = response,
            query = query,
            fetchedAt = fetchedAt,
            airports = airports,
            monthResponse = monthResponse,
        )
    }
}

internal fun HttpException.toSourceError(): FlightSourceError = when (code()) {
    401, 403 -> FlightSourceError.Unauthorized
    429 -> FlightSourceError.RateLimited(response()?.headers()?.get("Retry-After")?.toIntOrNull())
    else -> FlightSourceError.Unavailable
}
