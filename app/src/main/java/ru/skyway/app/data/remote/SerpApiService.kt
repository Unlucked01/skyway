package ru.skyway.app.data.remote

import retrofit2.http.GET
import retrofit2.http.QueryMap
import ru.skyway.app.model.SearchQuery

/** SerpApi Google Flights endpoint, called directly from the device. */
interface SerpApiService {
    @GET("search.json")
    suspend fun search(@QueryMap parameters: Map<String, String>): SerpApiResponse

    companion object {
        const val BASE_URL = "https://serpapi.com/"
    }
}

object SerpApiParameters {
    fun build(query: SearchQuery, apiKey: String, force: Boolean): Map<String, String> = buildMap {
        put("engine", "google_flights")
        put("type", "2") // one way
        put("departure_id", query.origin)
        put("arrival_id", query.destination)
        put("outbound_date", query.date)
        put("adults", "1")
        put("travel_class", "1") // economy
        put("stops", "1") // nonstop only
        put("currency", "RUB")
        put("hl", "ru")
        put("api_key", apiKey)
        if (force) put("no_cache", "true")
    }
}
