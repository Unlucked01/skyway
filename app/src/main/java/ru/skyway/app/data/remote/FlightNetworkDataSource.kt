package ru.skyway.app.data.remote

import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import ru.skyway.app.model.SearchQuery
import java.io.IOException
import java.io.InterruptedIOException

/** Network boundary. Only the repository talks to it; UI never does. */
interface FlightNetworkDataSource {
    /** Returns the raw provider answer or throws [FlightSourceException]. */
    suspend fun searchFlights(query: SearchQuery, force: Boolean): SerpApiResponse
}

class SerpApiNetworkDataSource(
    private val service: SerpApiService,
    private val apiKey: String,
) : FlightNetworkDataSource {

    override suspend fun searchFlights(query: SearchQuery, force: Boolean): SerpApiResponse {
        if (apiKey.isBlank()) throw FlightSourceException(FlightSourceError.MissingKey)
        try {
            return service.search(SerpApiParameters.build(query, apiKey, force))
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
    }
}

internal fun HttpException.toSourceError(): FlightSourceError = when (code()) {
    401, 403 -> FlightSourceError.Unauthorized
    429 -> FlightSourceError.RateLimited(response()?.headers()?.get("Retry-After")?.toIntOrNull())
    else -> FlightSourceError.Unavailable
}
