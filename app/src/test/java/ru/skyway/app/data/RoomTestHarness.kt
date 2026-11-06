package ru.skyway.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import ru.skyway.app.data.local.SkyWayDatabase
import ru.skyway.app.data.remote.FlightNetworkDataSource
import ru.skyway.app.data.remote.FlightSourceError
import ru.skyway.app.data.remote.FlightSourceException
import ru.skyway.app.data.remote.SerpApiResponse
import ru.skyway.app.data.repository.OfflineFirstFlightRepository
import ru.skyway.app.data.repository.RoomAirportRepository
import ru.skyway.app.data.repository.RoomTripRepository
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.testing.Fixtures
import ru.skyway.app.testing.RecordingReminderScheduler
import java.time.Duration
import java.time.Instant

/** In-memory Room + real repositories + a scripted network source. */
class RoomTestHarness {
    val database: SkyWayDatabase = Room
        .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), SkyWayDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    var now: Instant = Instant.parse("2026-11-05T00:00:00Z")
    var monotonicMillis = 0L
    val network = ScriptedNetwork()

    val airports = RoomAirportRepository(database.airportDao()) { Fixtures.airports.values.toList() }
    val flights = OfflineFirstFlightRepository(
        flightDao = database.flightDao(),
        favoriteDao = database.favoriteDao(),
        network = network,
        airports = airports,
        now = { now },
        monotonicMillis = { monotonicMillis },
    )
    val reminders = RecordingReminderScheduler()
    val trips = RoomTripRepository(database, reminders = reminders, now = { now })

    fun advance(duration: Duration) {
        now = now.plus(duration)
        monotonicMillis += duration.toMillis()
    }

    fun close() = database.close()

    class ScriptedNetwork : FlightNetworkDataSource {
        var calls = 0
        var failure: FlightSourceError? = null
        var response: (SearchQuery) -> SerpApiResponse = { Fixtures.serpApiResponse }

        override suspend fun searchFlights(query: SearchQuery, force: Boolean): SerpApiResponse {
            calls++
            failure?.let { throw FlightSourceException(it) }
            return response(query)
        }
    }

    companion object {
        /** The fixture's nonstop AF123 offer at another price, as the only row. */
        fun pricedResponse(price: Long): SerpApiResponse {
            val base = Fixtures.serpApiResponse
            val row = base.otherFlights!!.first().jsonObject
            return base.copy(bestFlights = null, otherFlights = listOf(JsonObject(row + ("price" to JsonPrimitive(price)))))
        }

        val emptyResponse = SerpApiResponse(otherFlights = emptyList())
    }
}
