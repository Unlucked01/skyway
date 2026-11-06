package ru.skyway.app.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.skyway.app.data.remote.FlightSourceError
import ru.skyway.app.data.remote.SerpApiMapper
import ru.skyway.app.model.DatePrice
import ru.skyway.app.model.RefreshResult
import ru.skyway.app.model.SaveResult
import ru.skyway.app.testing.Fixtures
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FlightRepositoryTest {
    private val harness = RoomTestHarness()
    private val repository = harness.flights
    private val query = Fixtures.query

    @After
    fun close() = harness.close()

    @Test
    fun ttlEmptyAndOfflinePreservation() = runTest {
        repository.refresh(query, force = false)
        assertEquals(1, harness.network.calls)

        harness.advance(Duration.ofSeconds(899))
        assertEquals(RefreshResult.UsedCache, repository.refresh(query, force = false))
        assertEquals(1, harness.network.calls)

        harness.advance(Duration.ofSeconds(1))
        repository.refresh(query, force = false)
        assertEquals(2, harness.network.calls)

        harness.network.failure = FlightSourceError.Offline
        harness.advance(Duration.ofMinutes(15))
        assertTrue(repository.refresh(query, force = false) is RefreshResult.Failed)
        assertEquals("cached data survives a failed refresh", 1, repository.observeSearch(query).first().flights.size)

        harness.network.failure = null
        harness.network.response = { RoomTestHarness.emptyResponse }
        harness.advance(Duration.ofMinutes(15))
        repository.refresh(query, force = false)
        val snapshot = repository.observeSearch(query).first()
        assertTrue(snapshot.flights.isEmpty())
        assertNotNull("empty result is still a fetched result", snapshot.fetchedAt)
    }

    @Test
    fun normalizedFlightAndInsightsRoundTripThroughRoom() = runTest {
        repository.refresh(query, force = false)

        val snapshot = repository.observeSearch(query).first()
        val expected = SerpApiMapper.toSearchResult(Fixtures.serpApiResponse, query, harness.now, Fixtures.airports)

        assertEquals(Fixtures.flights, snapshot.flights)
        assertEquals(expected.priceInsights, snapshot.priceInsights)
        assertEquals(3, snapshot.flights.single().amenities.size)
        assertEquals(snapshot.flights.single(), repository.observeFlight(Fixtures.flight.flightId).first())
    }

    @Test
    fun missingKeyIsReportedNotThrown() = runTest {
        harness.network.failure = FlightSourceError.MissingKey
        val result = repository.refresh(query, force = false)
        assertTrue((result as RefreshResult.Failed).message.startsWith("Ключ SerpApi не задан"))
    }

    @Test
    fun forceCooldownClockRollbackAndChangedSnapshot() = runTest {
        repository.refresh(query, force = true)
        harness.monotonicMillis += 14_000
        assertTrue(repository.refresh(query, force = true) is RefreshResult.Failed)
        assertEquals(1, harness.network.calls)

        harness.monotonicMillis += 1_000
        repository.refresh(query, force = true)
        assertEquals(2, harness.network.calls)

        // Wall clock moved back: cache age is negative, so it is not trusted.
        harness.now = harness.now.minusSeconds(100)
        repository.refresh(query, force = false)
        assertEquals(3, harness.network.calls)

        val shown = repository.observeSearch(query).first().flights.single()
        harness.network.response = { RoomTestHarness.pricedResponse(1) }
        harness.monotonicMillis += 15_000
        repository.refresh(query, force = true)
        assertTrue(harness.trips.save(shown) is SaveResult.Changed)
    }

    @Test
    fun favoritesSurviveRefreshAndSeeNewPrice() = runTest {
        repository.refresh(query, force = false)
        repository.setFavorite(Fixtures.flight.flightId, enabled = true)

        harness.network.response = { RoomTestHarness.pricedResponse(20_000) }
        harness.monotonicMillis += 15_000
        repository.refresh(query, force = true)

        val favorite = repository.observeFavorites().first().single()
        assertEquals(2_000_000L, favorite.priceMinor)
        assertTrue("upsert must not cascade-delete favorites", Fixtures.flight.flightId in repository.observeFavoriteIds().first())
        assertTrue("amenities are replaced, not duplicated", favorite.amenities.size == 3)

        repository.setFavorite(Fixtures.flight.flightId, enabled = false)
        assertTrue(repository.observeFavorites().first().isEmpty())
    }

    @Test
    fun recentSearchesAndCachedNeighbourDates() = runTest {
        harness.network.response = { if (it.date == query.date) Fixtures.serpApiResponse else RoomTestHarness.emptyResponse }
        for (date in listOf("2026-11-25", "2026-11-18", "2026-11-22", "2026-11-19")) {
            repository.refresh(query.copy(date = date), force = false)
            harness.advance(Duration.ofMinutes(1))
        }

        val recent = repository.observeRecentSearches(limit = 3).first()
        assertEquals(listOf("2026-11-19", "2026-11-22", "2026-11-18"), recent.map { it.query.date })
        assertEquals("cheapest cached offer per search", listOf(1_234_500L, null, null), recent.map { it.lowestPriceMinor })

        val dates = repository.observeCachedDates(query, days = 3).first()
        assertEquals(
            listOf(DatePrice("2026-11-18", null), DatePrice("2026-11-19", 1_234_500), DatePrice("2026-11-22", null)),
            dates,
        )
        assertTrue("other routes are excluded", repository.observeCachedDates(query.copy(origin = "LHR")).first().isEmpty())
    }

    @Test
    fun clearingCacheKeepsFavoritesAndTrips() = runTest {
        repository.refresh(query, force = false)
        val flights = repository.observeSearch(query).first().flights
        val favorite = flights.first()
        repository.setFavorite(favorite.flightId, enabled = true)
        val saved = harness.trips.save(flights.last()) as SaveResult.Saved

        repository.clearSearchCache()

        assertTrue(repository.observeSearch(query).first().flights.isEmpty())
        assertTrue(repository.observeRecentSearches().first().isEmpty())
        assertEquals(listOf(favorite.flightId), repository.observeFavorites().first().map { it.flightId })
        assertNotNull(harness.trips.observeTrip(saved.id).first())
    }
}
