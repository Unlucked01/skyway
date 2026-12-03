package ru.skyway.app.data.remote

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import ru.skyway.app.model.Airport
import ru.skyway.app.model.Flight
import ru.skyway.app.model.PriceInsights
import ru.skyway.app.model.SOURCE_TRAVELPAYOUTS
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.SearchResult
import ru.skyway.app.model.TripCodec
import ru.skyway.app.model.Wire
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Pure DTO → domain normalization for Travelpayouts Aviasales Data API v3:
 * nonstop rows only, RUB, ISO-8601 offset timestamps → UTC, dedup by flightId keeping cheapest price.
 */
object TravelpayoutsMapper {
    private const val PLACEHOLDER_TRIP_ID = "00000000-0000-0000-0000-000000000000"
    private val whitespace = Regex("\\s+")

    private val airlineNames = mapOf(
        "SU" to "Аэрофлот",
        "S7" to "S7 Airlines",
        "DP" to "Победа",
        "UT" to "ЮТэйр",
        "U6" to "Уральские авиалинии",
        "N4" to "Nordwind",
        "5N" to "Smartavia",
        "FV" to "Россия",
        "YC" to "Ямал",
        "WZ" to "Red Wings",
        "A4" to "Азимут",
        "IO" to "ИрАэро",
        "AF" to "Air France",
        "LH" to "Lufthansa",
        "BA" to "British Airways",
        "KL" to "KLM",
        "TK" to "Turkish Airlines",
        "PC" to "Pegasus Airlines",
        "EK" to "Emirates",
        "FZ" to "flydubai",
        "QR" to "Qatar Airways",
        "EY" to "Etihad Airways",
        "G9" to "Air Arabia",
        "HY" to "Uzbekistan Airways",
        "KC" to "Air Astana",
        "B2" to "Белавиа",
        "JU" to "Air Serbia",
        "LX" to "SWISS",
        "OS" to "Austrian Airlines",
        "IB" to "Iberia",
        "VY" to "Vueling",
        "FR" to "Ryanair",
        "U2" to "easyJet",
        "W6" to "Wizz Air",
        "AY" to "Finnair",
        "LO" to "LOT Polish Airlines",
        "AZ" to "ITA Airways",
        "SK" to "SAS",
        "TP" to "TAP Air Portugal",
        "A3" to "Aegean Airlines",
        "CA" to "Air China",
        "MU" to "China Eastern",
        "CZ" to "China Southern",
    )

    fun toSearchResult(
        response: TravelpayoutsResponse,
        query: SearchQuery,
        fetchedAt: Instant,
        airports: Map<String, Airport>,
        monthResponse: TravelpayoutsResponse? = null,
    ): SearchResult {
        val stamp = fetchedAt.truncatedTo(ChronoUnit.SECONDS).toString()
        if (response.success == false) {
            val error = response.error.orEmpty()
            if (error.contains("token", ignoreCase = true) || error.contains("unauthorized", ignoreCase = true)) {
                throw FlightSourceException(FlightSourceError.Unauthorized)
            }
            throw invalidResponse()
        }
        val rows = response.data ?: throw invalidResponse()
        val currency = response.currency?.uppercase() ?: "RUB"
        if (currency != "RUB") throw invalidResponse()

        val cheapestById = LinkedHashMap<String, Flight>()
        var rejected = 0
        for (row in rows) {
            val flight = runCatching { toFlight(row, query, stamp, airports, exactDateOnly = true) }.getOrNull()
            if (flight == null) {
                rejected++
                continue
            }
            val known = cheapestById[flight.flightId]
            if (known == null || flight.priceMinor < known.priceMinor) {
                cheapestById[flight.flightId] = flight
            }
        }
        if (rows.isNotEmpty() && cheapestById.isEmpty()) throw invalidResponse()

        // Group optional month response by local departure date to prefill neighbouring dates in Room.
        val neighbouring = LinkedHashMap<String, MutableMap<String, Flight>>()
        if (monthResponse != null && monthResponse.success != false) {
            for (row in monthResponse.data.orEmpty()) {
                val parsed = runCatching { toFlightWithDate(row, query, stamp, airports, exactDateOnly = false) }.getOrNull()
                    ?: continue
                val (localDate, flight) = parsed
                if (localDate == query.date) {
                    val known = cheapestById[flight.flightId]
                    if (known == null || flight.priceMinor < known.priceMinor) {
                        cheapestById[flight.flightId] = flight
                    }
                } else {
                    val byId = neighbouring.getOrPut(localDate) { LinkedHashMap() }
                    val known = byId[flight.flightId]
                    if (known == null || flight.priceMinor < known.priceMinor) {
                        byId[flight.flightId] = flight
                    }
                }
            }
        }

        val sorted = cheapestById.values.sortedBy { it.priceMinor }
        val insights = sorted.firstOrNull()?.let { cheapest ->
            PriceInsights(lowestPriceMinor = cheapest.priceMinor)
        }
        return SearchResult(
            searchKey = query.key,
            fetchedAt = stamp,
            flights = sorted,
            rejectedCount = rejected,
            priceInsights = insights,
            neighbouringDays = neighbouring.mapValues { (_, byId) -> byId.values.sortedBy { it.priceMinor } },
        )
    }

    private fun toFlight(
        row: JsonElement,
        query: SearchQuery,
        stamp: String,
        airports: Map<String, Airport>,
        exactDateOnly: Boolean,
    ): Flight = toFlightWithDate(row, query, stamp, airports, exactDateOnly).second

    private fun toFlightWithDate(
        row: JsonElement,
        query: SearchQuery,
        stamp: String,
        airports: Map<String, Airport>,
        exactDateOnly: Boolean,
    ): Pair<String, Flight> {
        val dto = Wire.json.decodeFromJsonElement<TravelpayoutsFlightRow>(row)
        require(dto.transfers == 0) { "not nonstop" }
        require(dto.price >= 0) { "price" }

        val originCode = (dto.originAirport?.takeIf { it.isNotBlank() } ?: dto.origin).uppercase()
        val destCode = (dto.destinationAirport?.takeIf { it.isNotBlank() } ?: dto.destination).uppercase()
        val origin = airports.getValue(originCode)
        val destination = airports.getValue(destCode)
        require(origin.iata == query.origin && destination.iata == query.destination) { "route mismatch" }

        val durationMinutes = (dto.durationTo?.takeIf { it > 0 } ?: dto.duration ?: 0)
        require(durationMinutes in 1..10_080) { "duration" }

        val departure = OffsetDateTime.parse(dto.departureAt).toInstant().truncatedTo(ChronoUnit.SECONDS)
        val localDate = departure.atZone(ZoneId.of(origin.timezone)).toLocalDate().toString()
        if (exactDateOnly) {
            require(localDate == query.date) { "date mismatch" }
        } else {
            require(localDate.startsWith(query.date.take(7))) { "month mismatch" }
        }

        val arrival = departure.plus(Duration.ofMinutes(durationMinutes.toLong()))

        val airlineCode = dto.airline.trim().uppercase()
        require(airlineCode.isNotEmpty()) { "airline" }
        val rawNumber = dto.flightNumber?.content?.replace(whitespace, "")?.uppercase().orEmpty()
        require(rawNumber.isNotEmpty()) { "flight_number" }
        val flightNumber = if (rawNumber.startsWith(airlineCode)) rawNumber else "$airlineCode$rawNumber"

        val departureUtc = departure.toString()
        val flight = Flight(
            flightId = TripCodec.flightId(flightNumber, origin.iata, destination.iata, departureUtc),
            flightNumber = flightNumber,
            airline = airlineNames[airlineCode] ?: airlineCode,
            origin = origin,
            destination = destination,
            departureUtc = departureUtc,
            arrivalUtc = arrival.toString(),
            durationMinutes = durationMinutes,
            priceMinor = dto.price * 100,
            fetchedAt = stamp,
            source = SOURCE_TRAVELPAYOUTS,
            airlineLogo = "https://pics.avs.io/200/200/$airlineCode.png",
        )
        // Ensure every stored flight satisfies QR payload validation rules.
        TripCodec.encode(SavedTrip(PLACEHOLDER_TRIP_ID, flight, stamp))
        return localDate to flight
    }

    private fun invalidResponse() = FlightSourceException(FlightSourceError.InvalidResponse)
}
