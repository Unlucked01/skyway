package ru.skyway.app.testing

import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import ru.skyway.app.data.remote.TravelpayoutsResponse
import ru.skyway.app.model.Airport
import ru.skyway.app.model.Flight
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.Wire

/** Shared fixtures from contracts/fixtures (test resources root). */
object Fixtures {
    val query = SearchQuery("CDG", "FRA", "2026-11-19")
    val travelpayoutsQuery = SearchQuery("CDG", "FRA", "2026-11-20")

    val airports: Map<String, Airport> = listOf(
        Airport("CDG", "Париж", "Europe/Paris"),
        Airport("FRA", "Франкфурт", "Europe/Berlin"),
        Airport("AMS", "Амстердам", "Europe/Amsterdam"),
        Airport("LHR", "Лондон", "Europe/London"),
    ).associateBy { it.iata }

    /** Normalized flights from search-valid.json fetched at 2026-11-05T00:00:00Z. */
    val flights: List<Flight>
        get() {
            val root = Wire.json.parseToJsonElement(read("/search-valid.json")).jsonObject
            return Wire.json.decodeFromJsonElement(root.getValue("flights"))
        }

    val flight: Flight get() = flights.first()

    val trip: SavedTrip get() = SavedTrip("12345678-1234-1234-1234-123456789abc", flight, "2026-11-05T00:00:00Z")

    val travelpayoutsResponse: TravelpayoutsResponse
        get() = Wire.json.decodeFromString(read("/travelpayouts-cdg-fra.json"))

    fun read(path: String): String = checkNotNull(javaClass.getResource(path)) { "Missing fixture $path" }.readText()
}
