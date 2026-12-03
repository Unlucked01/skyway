package ru.skyway.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * Top level of a Travelpayouts Aviasales Data API v3 response.
 * Individual rows stay as [JsonElement] so one malformed row does not fail the whole response.
 */
@Serializable
data class TravelpayoutsResponse(
    val success: Boolean? = null,
    val data: List<JsonElement>? = null,
    val currency: String? = null,
    val error: String? = null,
)

@Serializable
data class TravelpayoutsFlightRow(
    val origin: String,
    val destination: String,
    @SerialName("origin_airport") val originAirport: String? = null,
    @SerialName("destination_airport") val destinationAirport: String? = null,
    val price: Long,
    val airline: String,
    @SerialName("flight_number") val flightNumber: JsonPrimitive? = null,
    @SerialName("departure_at") val departureAt: String,
    val transfers: Int = 0,
    val duration: Int? = null,
    @SerialName("duration_to") val durationTo: Int? = null,
    val link: String? = null,
)
