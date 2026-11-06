package ru.skyway.app.data.remote

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import ru.skyway.app.model.Airport
import ru.skyway.app.model.CarbonEmissions
import ru.skyway.app.model.Flight
import ru.skyway.app.model.PriceInsights
import ru.skyway.app.model.PricePoint
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.SearchResult
import ru.skyway.app.model.TripCodec
import ru.skyway.app.model.Wire
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Pure DTO → domain normalization: nonstop rows only, RUB, local times → UTC via airport
 * time zones (DST resolved by duration), dedup by flightId keeping the cheapest price.
 */
object SerpApiMapper {
    private const val NO_RESULTS_MARKER = "hasn't returned any results"
    private const val PLACEHOLDER_TRIP_ID = "00000000-0000-0000-0000-000000000000"
    private const val MAX_AMENITIES = 20
    private const val MAX_TEXT = 512
    private val localFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val whitespace = Regex("\\s+")

    fun toSearchResult(
        response: SerpApiResponse,
        query: SearchQuery,
        fetchedAt: Instant,
        airports: Map<String, Airport>,
    ): SearchResult {
        val stamp = fetchedAt.truncatedTo(ChronoUnit.SECONDS).toString()
        response.error?.let { message ->
            // SerpApi reports an empty search as an error string; that is a valid empty result.
            if (message.contains(NO_RESULTS_MARKER, ignoreCase = true)) {
                return SearchResult(query.key, stamp, emptyList())
            }
            throw invalidResponse()
        }
        if (response.bestFlights == null && response.otherFlights == null) throw invalidResponse()
        if ((response.searchParameters?.currency ?: "RUB") != "RUB") throw invalidResponse()

        val rows = response.bestFlights.orEmpty() + response.otherFlights.orEmpty()
        val cheapestById = LinkedHashMap<String, Flight>()
        var rejected = 0
        for (row in rows) {
            val flight = runCatching { toFlight(row, query, stamp, airports) }.getOrNull()
            if (flight == null) {
                rejected++
                continue
            }
            val known = cheapestById[flight.flightId]
            if (known == null || flight.priceMinor < known.priceMinor) cheapestById[flight.flightId] = flight
        }
        if (rows.isNotEmpty() && cheapestById.isEmpty()) throw invalidResponse()
        return SearchResult(
            searchKey = query.key,
            fetchedAt = stamp,
            flights = cheapestById.values.sortedBy { it.priceMinor },
            rejectedCount = rejected,
            priceInsights = response.priceInsights?.decodeOrNull<SerpApiPriceInsights>()?.toDomain(),
        )
    }

    private fun SerpApiPriceInsights.toDomain(): PriceInsights? {
        val range = typicalPriceRange.takeIf { it.size == 2 }
        val history = priceHistory
            .filter { it.size >= 2 && it[0] > 0 && it[1] >= 0 }
            .map { PricePoint(epochSecond = it[0], priceMinor = it[1] * 100) }
            .distinctBy { it.epochSecond }
        val insights = PriceInsights(
            lowestPriceMinor = lowestPrice?.takeIf { it >= 0 }?.times(100),
            priceLevel = priceLevel?.takeIf { it.isNotBlank() },
            typicalLowMinor = range?.get(0)?.times(100),
            typicalHighMinor = range?.get(1)?.times(100),
            history = history,
        )
        return insights.takeUnless { it == PriceInsights() }
    }

    /** Adds optional display details; any malformed part is simply left empty. */
    private fun Flight.withExtras(row: JsonElement): Flight {
        val option = row.decodeOrNull<SerpApiOptionExtras>()
        val segment = runCatching { row.jsonObject.getValue("flights").jsonArray.first() }
            .getOrNull()
            ?.decodeOrNull<SerpApiSegmentExtras>()
        val carbon = option?.carbonEmissions?.let {
            CarbonEmissions(it.thisFlight, it.typicalForThisRoute, it.differencePercent)
        }
        return copy(
            airlineLogo = (segment?.airlineLogo ?: option?.airlineLogo).clean(),
            airplane = segment?.airplane.clean(),
            legroom = segment?.legroom.clean(),
            travelClass = segment?.travelClass.clean(),
            amenities = segment?.extensions.orEmpty().mapNotNull { it.clean() }.take(MAX_AMENITIES),
            carbonEmissions = carbon?.takeUnless { it == CarbonEmissions() },
        )
    }

    private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_TEXT }

    private inline fun <reified T> JsonElement.decodeOrNull(): T? =
        runCatching { Wire.json.decodeFromJsonElement<T>(this) }.getOrNull()

    private fun toFlight(row: JsonElement, query: SearchQuery, stamp: String, airports: Map<String, Airport>): Flight {
        val option = Wire.json.decodeFromJsonElement<SerpApiFlightOption>(row)
        require(option.flights.size == 1) { "not nonstop" }
        val segment = option.flights.single()
        val origin = airports.getValue(segment.departureAirport.id)
        val destination = airports.getValue(segment.arrivalAirport.id)
        require(origin.iata == query.origin && destination.iata == query.destination) { "route mismatch" }
        require(segment.departureAirport.time.take(10) == query.date) { "date mismatch" }
        require(segment.duration in 1..10_080) { "duration" }

        val expected = Duration.ofMinutes(segment.duration.toLong())
        val pairs = candidates(segment.departureAirport.time, origin.timezone).flatMap { departure ->
            candidates(segment.arrivalAirport.time, destination.timezone)
                .filter { arrival -> Duration.between(departure, arrival) == expected }
                .map { arrival -> departure to arrival }
        }
        require(pairs.size == 1) { "ambiguous time" }
        val (departure, arrival) = pairs.single()

        require(option.price >= 0) { "price" }
        val number = segment.flightNumber.replace(whitespace, "").uppercase()
        val departureUtc = departure.toString()
        val flight = Flight(
            flightId = TripCodec.flightId(number, origin.iata, destination.iata, departureUtc),
            flightNumber = number,
            airline = segment.airline,
            origin = origin,
            destination = destination,
            departureUtc = departureUtc,
            arrivalUtc = arrival.toString(),
            durationMinutes = segment.duration,
            priceMinor = option.price * 100,
            fetchedAt = stamp,
        )
        // Same rules as a saved trip, so every stored flight can later be saved and shared.
        TripCodec.encode(SavedTrip(PLACEHOLDER_TRIP_ID, flight, stamp))
        return flight.withExtras(row)
    }

    /** All instants a local wall-clock time can mean: 0 in a DST gap, 2 in an overlap. */
    internal fun candidates(local: String, zone: String): List<Instant> {
        val dateTime = LocalDateTime.parse(local, localFormat)
        return ZoneId.of(zone).rules.getValidOffsets(dateTime).map { dateTime.toInstant(it) }
    }

    private fun invalidResponse() = FlightSourceException(FlightSourceError.InvalidResponse)
}
