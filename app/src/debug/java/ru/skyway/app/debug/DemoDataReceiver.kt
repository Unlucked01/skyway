package ru.skyway.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import ru.skyway.app.SkyWayApplication
import ru.skyway.app.data.local.FavoriteEntity
import ru.skyway.app.data.local.SearchEntity
import ru.skyway.app.data.local.toAmenityEntities
import ru.skyway.app.data.local.toEntity
import ru.skyway.app.di.DefaultAppContainer
import ru.skyway.app.model.Airport
import ru.skyway.app.model.CarbonEmissions
import ru.skyway.app.model.Flight
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.TripCodec
import ru.skyway.app.model.Wire
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * DEBUG ONLY (src/debug): replaces Room contents with demo data so every screen can be shown
 * without a SerpApi key. Every flight carries source "Демо-данные (debug-сборка)", which the
 * flight details caption displays. Extra `--ez countdown true` adds a trip departing in ~3 h.
 */
class DemoDataReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val withCountdown = intent.getBooleanExtra("countdown", false)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val container = (context.applicationContext as SkyWayApplication).container as DefaultAppContainer
                DemoData(context.applicationContext, container, Instant.now().truncatedTo(ChronoUnit.SECONDS)).seed(withCountdown)
                Log.i(TAG, "Demo data seeded")
            } catch (e: Exception) {
                Log.e(TAG, "Demo data failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "SkyWayDemo"
    }
}

private class DemoData(
    private val context: Context,
    private val container: DefaultAppContainer,
    private val now: Instant,
) {
    private val database = container.database
    private val today: LocalDate = LocalDate.now()
    private val baseDate = today.plusDays(14)
    private lateinit var airports: Map<String, Airport>

    suspend fun seed(withCountdown: Boolean) {
        database.clearAllTables()
        // The repository seeds airports once per process, so put the reference rows back here.
        val reference = context.assets.open("airports.json").bufferedReader().use { it.readText() }
        val list = Wire.json.decodeFromString<List<Airport>>(reference)
        database.airportDao().upsert(list.map { it.toEntity() })
        airports = list.associateBy { it.iata }

        val main = listOf(
            flight("AF1040", "Air France", "CDG", "FRA", baseDate, "10:05", 75, 845_000),
            flight("AF1018", "Air France", "CDG", "FRA", baseDate, "07:10", 75, 692_000),
            flight("LH1027", "Lufthansa", "CDG", "FRA", baseDate, "09:35", 75, 748_000, wifi = false),
            flight("LH1029", "Lufthansa", "CDG", "FRA", baseDate, "13:20", 80, 911_000, wifi = false),
            flight("AF1418", "Air France", "CDG", "FRA", baseDate, "17:45", 75, 1_030_000),
            flight("LH1033", "Lufthansa", "CDG", "FRA", baseDate, "20:30", 75, 1_176_000, wifi = false),
        )
        val istanbul = flight("TK1430", "Turkish Airlines", "IST", "DXB", today.plusDays(36), "07:40", 265, 2_130_000)
        val dubai = flight("EK131", "Emirates", "DXB", "SVO", today.plusDays(58), "09:15", 335, 3_490_000)
        val moscow = flight("TK414", "Turkish Airlines", "SVO", "IST", today.plusDays(36), "07:40", 205, 2_130_000)

        // Neighbouring dates feed the date strip; they are older so they stay out of "Недавние поиски".
        search(baseDate.minusDays(3), listOf(flight("AF1012", "Air France", "CDG", "FRA", baseDate.minusDays(3), "08:00", 75, 720_000)), hoursAgo = 5)
        search(baseDate.minusDays(1), listOf(flight("AF1016", "Air France", "CDG", "FRA", baseDate.minusDays(1), "08:40", 75, 790_000)), hoursAgo = 4)
        search(baseDate.plusDays(2), listOf(flight("AF1020", "Air France", "CDG", "FRA", baseDate.plusDays(2), "09:00", 75, 810_000)), hoursAgo = 3)
        val storedDubai = search(dubai.date(), listOf(dubai), hoursAgo = 2).single()
        search(istanbul.date(), listOf(istanbul), hoursAgo = 1)
        val storedMain = search(baseDate, main, hoursAgo = 0)

        database.favoriteDao().insert(FavoriteEntity(main[2].flightId, now.toString()))
        database.favoriteDao().insert(FavoriteEntity(dubai.flightId, now.minusSeconds(60).toString()))

        val trips = container.tripRepository
        trips.save(storedMain.first())
        trips.save(storedDubai)
        trips.importTrip(SavedTrip(UUID.randomUUID().toString(), moscow, now.minus(Duration.ofDays(2)).toString()))
        // A past trip: inserted directly, saving would schedule reminders for nothing.
        val past = flight("SU1866", "Аэрофлот", "SVO", "LED", today.minusDays(23), "12:30", 90, 1_520_000)
        database.tripDao().insert(SavedTrip(UUID.randomUUID().toString(), past, now.minus(Duration.ofDays(40)).toString()).toEntity())

        if (withCountdown) {
            val soon = now.plus(Duration.ofHours(3)).truncatedTo(ChronoUnit.MINUTES)
            val zone = ZoneId.of(airports.getValue("CDG").timezone)
            val local = soon.atZone(zone)
            val countdown = flight("AF1100", "Air France", "CDG", "FRA", local.toLocalDate(), local.toLocalTime().toString(), 75, 905_000)
            trips.save(search(local.toLocalDate(), listOf(countdown), hoursAgo = 6).single())
        }
    }

    /** Writes one cached search; returns the flights exactly as stored (save() compares with Room). */
    private suspend fun search(date: LocalDate, flights: List<Flight>, hoursAgo: Long): List<Flight> {
        val first = flights.first()
        val query = SearchQuery(first.origin.iata, first.destination.iata, date.toString())
        val fetchedAt = now.minus(Duration.ofHours(hoursAgo)).toString()
        val stamped = flights.map { it.copy(fetchedAt = fetchedAt) }
        database.flightDao().applySearch(
            search = SearchEntity(query.key, query.origin, query.destination, query.date, fetchedAt, 0, null, null, null, null),
            flights = stamped.map { it.toEntity() },
            amenities = stamped.flatMap { it.toAmenityEntities() },
        )
        return stamped
    }

    private fun flight(
        number: String,
        airline: String,
        from: String,
        to: String,
        date: LocalDate,
        time: String,
        minutes: Int,
        priceMinor: Long,
        wifi: Boolean = true,
    ): Flight {
        val origin = airports.getValue(from)
        val destination = airports.getValue(to)
        val departure = date.atTime(LocalTime.parse(time)).atZone(ZoneId.of(origin.timezone)).toInstant()
        val departureUtc = departure.toString()
        return Flight(
            flightId = TripCodec.flightId(number, from, to, departureUtc),
            flightNumber = number,
            airline = airline,
            origin = origin,
            destination = destination,
            departureUtc = departureUtc,
            arrivalUtc = departure.plus(Duration.ofMinutes(minutes.toLong())).toString(),
            durationMinutes = minutes,
            priceMinor = priceMinor,
            fetchedAt = now.toString(),
            source = DEMO_SOURCE,
            airplane = if (minutes > 200) "Boeing 777" else "Airbus A319",
            legroom = "74 cm",
            travelClass = "Economy",
            amenities = listOfNotNull(
                "Average legroom (74 cm)",
                "Wi-Fi for a fee".takeIf { wifi },
                "In-seat USB outlet",
                "Stream media to your device",
            ),
            carbonEmissions = CarbonEmissions(thisFlightGrams = 62_000, typicalForRouteGrams = 70_000, differencePercent = -12),
        )
    }

    private fun Flight.date(): LocalDate = Instant.parse(departureUtc).atZone(ZoneId.of(origin.timezone)).toLocalDate()

    private companion object {
        const val DEMO_SOURCE = "Демо-данные (debug-сборка)"
    }
}
