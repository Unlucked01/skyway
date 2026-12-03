package ru.skyway.app.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val SOURCE_TRAVELPAYOUTS = "Aviasales / Travelpayouts"
const val SOURCE_QR_IMPORT = "Импорт QR"
const val IMPORT_SOURCE_LOCAL = "LOCAL"
const val IMPORT_SOURCE_QR = "QR"

object Wire {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
    }
}

@Serializable
data class Airport(
    val iata: String,
    val city: String,
    val timezone: String,
)

@Serializable
data class Flight(
    val flightId: String,
    val flightNumber: String,
    val airline: String,
    val origin: Airport,
    val destination: Airport,
    val departureUtc: String,
    val arrivalUtc: String,
    val durationMinutes: Int,
    val priceMinor: Long,
    val currency: String = "RUB",
    val baggage: String? = null,
    val fetchedAt: String,
    val providerObservedAt: String? = null,
    val source: String = SOURCE_TRAVELPAYOUTS,
    // Optional provider details for display; never part of the QR payload or flight identity.
    val airlineLogo: String? = null,
    val airplane: String? = null,
    val legroom: String? = null,
    val travelClass: String? = null,
    val amenities: List<String> = emptyList(),
    val carbonEmissions: CarbonEmissions? = null,
)

@Serializable
data class CarbonEmissions(
    val thisFlightGrams: Long? = null,
    val typicalForRouteGrams: Long? = null,
    val differencePercent: Int? = null,
)

/** Google Flights price insights for one search; prices in minor units (kopecks). */
data class PriceInsights(
    val lowestPriceMinor: Long? = null,
    val priceLevel: String? = null,
    val typicalLowMinor: Long? = null,
    val typicalHighMinor: Long? = null,
    val history: List<PricePoint> = emptyList(),
)

data class PricePoint(val epochSecond: Long, val priceMinor: Long)

/** A cached search; [lowestPriceMinor] is null when it returned no flights. */
data class RecentSearch(val query: SearchQuery, val fetchedAt: String, val lowestPriceMinor: Long? = null)

/** Cheapest cached offer for a date of the same route; null price means a cached empty result. */
data class DatePrice(val date: String, val lowestPriceMinor: Long?)

/** One-way, one adult, economy, RUB, nonstop: the only search the app supports. */
data class SearchQuery(
    val origin: String,
    val destination: String,
    val date: String,
) {
    val key: String
        get() = "$origin|$destination|$date|1|ECONOMY|RUB|NONSTOP"
}

/** Normalized provider answer, ready to be written to Room. */
data class SearchResult(
    val searchKey: String,
    val fetchedAt: String,
    val flights: List<Flight>,
    val rejectedCount: Int = 0,
    val priceInsights: PriceInsights? = null,
    /** Optional flights for other dates of the same route fetched in the same sync (fills date strip cache). */
    val neighbouringDays: Map<String, List<Flight>> = emptyMap(),
)

/** What Room currently holds for a query; [fetchedAt] is null when it was never fetched. */
data class SearchSnapshot(
    val flights: List<Flight> = emptyList(),
    val fetchedAt: String? = null,
    val priceInsights: PriceInsights? = null,
)

@Serializable
data class SavedTrip(
    val tripId: String,
    val flight: Flight,
    val createdAt: String,
    val importSource: String = IMPORT_SOURCE_LOCAL,
)

sealed interface RefreshResult {
    data object Updated : RefreshResult
    data object UsedCache : RefreshResult
    data class Failed(val message: String) : RefreshResult
}

sealed interface SaveResult {
    /** [isFirstTrip]: the list was empty before, so the UI may offer departure reminders. */
    data class Saved(val id: String, val isFirstTrip: Boolean = false) : SaveResult
    data class Existing(val id: String) : SaveResult
    data class Changed(val flight: Flight) : SaveResult
    data class Rejected(val reason: String) : SaveResult
}

sealed interface ImportResult {
    data class Saved(val id: String, val isFirstTrip: Boolean = false) : ImportResult
    data class Duplicate(val id: String) : ImportResult
    data class Conflict(val id: String) : ImportResult
    data class Rejected(val reason: String) : ImportResult
}
