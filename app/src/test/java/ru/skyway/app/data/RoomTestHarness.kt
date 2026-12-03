package ru.skyway.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import ru.skyway.app.data.local.RoomTransactionRunner
import ru.skyway.app.data.local.SkyWayDatabase
import ru.skyway.app.data.remote.FlightNetworkDataSource
import ru.skyway.app.data.remote.FlightSourceError
import ru.skyway.app.data.remote.FlightSourceException
import ru.skyway.app.data.repository.OfflineFirstFlightRepository
import ru.skyway.app.data.repository.RoomAirportRepository
import ru.skyway.app.data.repository.RoomTripRepository
import ru.skyway.app.model.Airport
import ru.skyway.app.model.PriceInsights
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.SearchResult
import ru.skyway.app.testing.Fixtures
import ru.skyway.app.testing.RecordingReminderScheduler
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

/** In-memory Room + real repositories + a provider-agnostic scripted network source. */
class RoomTestHarness {
    val database: SkyWayDatabase = Room
        .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), SkyWayDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    var now: Instant = Instant.parse("2026-11-05T00:00:00Z")
    var monotonicMillis = 0L
    val network = ScriptedNetwork()

    val airports = RoomAirportRepository(dao = database.airportDao()) { Fixtures.airports.values.toList() }
    val flights = OfflineFirstFlightRepository(
        flightDao = database.flightDao(),
        favoriteDao = database.favoriteDao(),
        network = network,
        airports = airports,
        now = { now },
        monotonicMillis = { monotonicMillis },
    )
    val reminders = RecordingReminderScheduler()
    val trips = RoomTripRepository(
        tripDao = database.tripDao(),
        flightDao = database.flightDao(),
        transactions = RoomTransactionRunner(database),
        reminders = reminders,
        now = { now },
    )

    fun advance(duration: Duration) {
        now = now.plus(duration)
        monotonicMillis += duration.toMillis()
    }

    fun close() = database.close()

    class ScriptedNetwork : FlightNetworkDataSource {
        var calls = 0
        var failure: FlightSourceError? = null
        var response: (SearchQuery, Instant) -> SearchResult = { query, fetchedAt ->
            defaultResult(query, fetchedAt)
        }

        override suspend fun searchFlights(
            query: SearchQuery,
            force: Boolean,
            airports: Map<String, Airport>,
            fetchedAt: Instant,
        ): SearchResult {
            calls++
            failure?.let { throw FlightSourceException(it) }
            return response(query, fetchedAt)
        }
    }

    companion object {
        fun defaultResult(query: SearchQuery, fetchedAt: Instant): SearchResult {
            val stamp = fetchedAt.truncatedTo(ChronoUnit.SECONDS).toString()
            val list = Fixtures.flights.map { it.copy(fetchedAt = stamp) }
            return SearchResult(
                searchKey = query.key,
                fetchedAt = stamp,
                flights = list,
                priceInsights = PriceInsights(lowestPriceMinor = list.minOfOrNull { it.priceMinor }),
            )
        }

        /** The fixture's nonstop AF123 offer at another price, as the only row. */
        fun pricedResult(query: SearchQuery, fetchedAt: Instant, priceRubles: Long): SearchResult {
            val stamp = fetchedAt.truncatedTo(ChronoUnit.SECONDS).toString()
            val priceMinor = priceRubles * 100
            val flight = Fixtures.flight.copy(priceMinor = priceMinor, fetchedAt = stamp)
            return SearchResult(
                searchKey = query.key,
                fetchedAt = stamp,
                flights = listOf(flight),
                priceInsights = PriceInsights(lowestPriceMinor = priceMinor),
            )
        }

        fun emptyResult(query: SearchQuery, fetchedAt: Instant): SearchResult = SearchResult(
            searchKey = query.key,
            fetchedAt = fetchedAt.truncatedTo(ChronoUnit.SECONDS).toString(),
            flights = emptyList(),
        )
    }
}
