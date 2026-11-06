package ru.skyway.app.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Top level of a SerpApi response. Rows stay raw so one bad row does not fail the whole answer. */
@Serializable
data class SerpApiResponse(
    val error: String? = null,
    @SerialName("search_parameters") val searchParameters: SerpApiSearchParameters? = null,
    @SerialName("best_flights") val bestFlights: List<JsonElement>? = null,
    @SerialName("other_flights") val otherFlights: List<JsonElement>? = null,
    // Raw: malformed insights must not fail the search.
    @SerialName("price_insights") val priceInsights: JsonElement? = null,
)

@Serializable
data class SerpApiPriceInsights(
    @SerialName("lowest_price") val lowestPrice: Long? = null,
    @SerialName("price_level") val priceLevel: String? = null,
    @SerialName("typical_price_range") val typicalPriceRange: List<Long> = emptyList(),
    @SerialName("price_history") val priceHistory: List<List<Long>> = emptyList(),
)

@Serializable
data class SerpApiSearchParameters(
    val currency: String? = null,
)

@Serializable
data class SerpApiFlightOption(
    val price: Long,
    val flights: List<SerpApiSegment>,
    @SerialName("total_duration") val totalDuration: Int? = null,
)

@Serializable
data class SerpApiSegment(
    @SerialName("departure_airport") val departureAirport: SerpApiAirportTime,
    @SerialName("arrival_airport") val arrivalAirport: SerpApiAirportTime,
    @SerialName("flight_number") val flightNumber: String,
    val airline: String,
    val duration: Int,
)

/** Optional option-level details, decoded separately so bad values never drop the flight. */
@Serializable
data class SerpApiOptionExtras(
    @SerialName("airline_logo") val airlineLogo: String? = null,
    @SerialName("carbon_emissions") val carbonEmissions: SerpApiCarbonEmissions? = null,
)

@Serializable
data class SerpApiCarbonEmissions(
    @SerialName("this_flight") val thisFlight: Long? = null,
    @SerialName("typical_for_this_route") val typicalForThisRoute: Long? = null,
    @SerialName("difference_percent") val differencePercent: Int? = null,
)

/** Optional segment-level details. */
@Serializable
data class SerpApiSegmentExtras(
    @SerialName("airline_logo") val airlineLogo: String? = null,
    val airplane: String? = null,
    val legroom: String? = null,
    @SerialName("travel_class") val travelClass: String? = null,
    val extensions: List<String> = emptyList(),
)

@Serializable
data class SerpApiAirportTime(
    val id: String,
    val time: String,
)
