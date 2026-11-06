package ru.skyway.app.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Wire { val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = true } }
@Serializable data class Airport(val iata:String,val city:String,val timezone:String)
@Serializable data class Flight(
    val flightId:String, val flightNumber:String, val airline:String,
    val origin:Airport, val destination:Airport, val departureUtc:String, val arrivalUtc:String,
    val durationMinutes:Int, val priceMinor:Long, val currency:String="RUB", val baggage:String?=null,
    val fetchedAt:String, val providerObservedAt:String?=null, val source:String="SerpApi / Google Flights"
)
@Serializable data class SearchResponse(val searchKey:String,val requestId:String,val fetchedAt:String,
    val providerObservedAt:String?=null,val source:String="SerpApi / Google Flights",val flights:List<Flight>,val rejectedCount:Int=0)
data class SearchQuery(val origin:String,val destination:String,val date:String) {
    val key get() = "$origin|$destination|$date|1|ECONOMY|RUB|NONSTOP"
}
data class SearchSnapshot(val flights:List<Flight> = emptyList(),val fetchedAt:String?=null)
@Serializable data class SavedTrip(val tripId:String,val flight:Flight,val createdAt:String,val importSource:String="LOCAL")
sealed interface RefreshResult {
    data object Updated:RefreshResult
    data object UsedCache:RefreshResult
    data class Failed(val message:String):RefreshResult
}
sealed interface SaveResult {
    data class Saved(val id:String):SaveResult
    data class Existing(val id:String):SaveResult
    data class Changed(val flight:Flight):SaveResult
    data class Rejected(val reason:String):SaveResult
}
sealed interface ImportResult {
    data class Saved(val id:String):ImportResult
    data class Duplicate(val id:String):ImportResult
    data class Conflict(val id:String):ImportResult
    data class Rejected(val reason:String):ImportResult
}
fun Flight.priceLabel() = java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("ru")).format(priceMinor/100) + " ₽"
fun localTime(utc:String,zone:String,pattern:String="dd MMM · HH:mm"):String = runCatching {
    Instant.parse(utc).atZone(ZoneId.of(zone)).format(DateTimeFormatter.ofPattern(pattern,java.util.Locale.forLanguageTag("ru")))
}.getOrDefault(utc)
