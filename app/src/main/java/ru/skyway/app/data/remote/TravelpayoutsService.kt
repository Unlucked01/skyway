package ru.skyway.app.data.remote

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.QueryMap
import ru.skyway.app.model.SearchQuery

/** Travelpayouts / Aviasales Data API v3 (`prices_for_dates`), called directly from the device. */
interface TravelpayoutsService {
    @GET("aviasales/v3/prices_for_dates")
    suspend fun pricesForDates(
        @Header("X-Access-Token") token: String,
        @QueryMap parameters: Map<String, String>,
    ): TravelpayoutsResponse

    companion object {
        const val BASE_URL = "https://api.travelpayouts.com/"
    }
}

object TravelpayoutsParameters {
    fun build(query: SearchQuery): Map<String, String> = buildMap {
        put("origin", query.origin)
        put("destination", query.destination)
        put("departure_at", query.date)
        put("one_way", "true")
        put("direct", "true")
        put("currency", "rub")
        put("sorting", "price")
        put("limit", "30")
        put("unique", "false")
    }
}
