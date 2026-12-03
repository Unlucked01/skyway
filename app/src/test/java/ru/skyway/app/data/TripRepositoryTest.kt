package ru.skyway.app.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.skyway.app.model.IMPORT_SOURCE_QR
import ru.skyway.app.model.ImportResult
import ru.skyway.app.model.SaveResult
import ru.skyway.app.model.TripCodec
import ru.skyway.app.testing.Fixtures
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TripRepositoryTest {
    private val harness = RoomTestHarness()
    private val trips = harness.trips

    @Before
    fun seed() = runTest {
        harness.flights.refresh(Fixtures.query, force = false)
    }

    @After
    fun close() = harness.close()

    private suspend fun storedFlight() = harness.flights.observeSearch(Fixtures.query).first().flights.single()

    @Test
    fun savesAreUniqueAndConflictsDoNotOverwrite() = runTest {
        val flight = storedFlight()
        assertTrue(trips.save(flight) is SaveResult.Saved)
        assertTrue(trips.save(flight) is SaveResult.Existing)

        val saved = trips.observeTrips().first().single()
        assertTrue(trips.importTrip(saved) is ImportResult.Duplicate)
        assertTrue(trips.importTrip(saved.copy(flight = saved.flight.copy(priceMinor = 1))) is ImportResult.Conflict)
        assertEquals(flight.priceMinor, trips.observeTrips().first().single().flight.priceMinor)
    }

    @Test
    fun concurrentSavesAndIndependentImport() = runTest {
        val flight = storedFlight()
        val results = (1..10).map { async { trips.save(flight) } }.awaitAll()
        assertEquals(1, results.count { it is SaveResult.Saved })

        val trip = trips.observeTrips().first().single()
        trips.deleteTrip(trip.tripId)
        assertTrue(trips.importTrip(trip) is ImportResult.Saved)
        val imported = trips.observeTrips().first().single()
        assertEquals(IMPORT_SOURCE_QR, imported.importSource)
    }

    @Test
    fun tripIsSnapshotThatSurvivesFlightRefresh() = runTest {
        val flight = storedFlight()
        val id = (trips.save(flight) as SaveResult.Saved).id

        harness.network.response = { q, at -> RoomTestHarness.pricedResult(q, at, 99_999) }
        harness.monotonicMillis += 15_000
        harness.flights.refresh(Fixtures.query, force = true)

        assertEquals(9_999_900L, storedFlight().priceMinor)
        val trip = trips.observeTrip(id).first()!!
        assertEquals(flight.priceMinor, trip.flight.priceMinor)
        assertEquals(flight.airplane, trip.flight.airplane)
    }

    @Test
    fun importWithUnknownAirportsNeedsNoReferenceRows() = runTest {
        val trip = Fixtures.trip
        val foreign = trip.flight.copy(origin = trip.flight.origin.copy(iata = "SVO", city = "Москва", timezone = "Europe/Moscow"))
        val flightId = TripCodec.flightId(foreign.flightNumber, "SVO", foreign.destination.iata, foreign.departureUtc)
        val result = trips.importTrip(trip.copy(flight = foreign.copy(flightId = flightId)))
        assertTrue(result is ImportResult.Saved)
    }

    @Test
    fun remindersFollowSaveDeleteAndUndo() = runTest {
        val saved = trips.save(storedFlight()) as SaveResult.Saved
        assertTrue("the very first trip is flagged for the permission request", saved.isFirstTrip)
        assertEquals(listOf(saved.id), harness.reminders.scheduled)

        val trip = trips.observeTrip(saved.id).first()!!
        trips.deleteTrip(saved.id)
        assertEquals(listOf(saved.id), harness.reminders.cancelled)
        assertNull(trips.observeTrip(saved.id).first())

        trips.restoreTrip(trip)
        assertEquals(trip, trips.observeTrip(saved.id).first())
        assertEquals(listOf(saved.id, saved.id), harness.reminders.scheduled)

        trips.restoreTrip(trip)
        assertEquals("restoring twice is a no-op", 2, harness.reminders.scheduled.size)
    }

    @Test
    fun secondTripIsNotFirst() = runTest {
        trips.save(storedFlight())
        val other = Fixtures.trip.flight.copy(origin = Fixtures.trip.flight.origin.copy(iata = "SVO", city = "Москва", timezone = "Europe/Moscow"))
        val flightId = TripCodec.flightId(other.flightNumber, "SVO", other.destination.iata, other.departureUtc)
        val imported = trips.importTrip(Fixtures.trip.copy(tripId = "22345678-1234-1234-1234-123456789abc", flight = other.copy(flightId = flightId)))
        assertEquals(false, (imported as ImportResult.Saved).isFirstTrip)
        assertEquals(2, harness.reminders.scheduled.size)
    }

    @Test
    fun nextTripIgnoresPastDepartures() = runTest {
        trips.save(storedFlight())
        assertEquals(Fixtures.flight.flightId, trips.observeNextTrip().first()?.flight?.flightId)

        harness.now = Instant.parse("2026-12-01T00:00:00Z")
        assertNull(trips.observeNextTrip().first())
    }
}
