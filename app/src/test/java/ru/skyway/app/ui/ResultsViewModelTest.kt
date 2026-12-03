package ru.skyway.app.ui

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.skyway.app.model.DatePrice
import ru.skyway.app.model.PriceInsights
import ru.skyway.app.model.RefreshResult
import ru.skyway.app.model.SearchSnapshot
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import ru.skyway.app.testing.FakeAirportRepository
import ru.skyway.app.testing.FakeFlightRepository
import ru.skyway.app.ui.results.DateOption
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import ru.skyway.app.testing.Fixtures
import ru.skyway.app.testing.MainDispatcherRule
import ru.skyway.app.testing.keepCollecting
import ru.skyway.app.ui.results.ResultsEffect
import ru.skyway.app.ui.results.ResultsEvent
import ru.skyway.app.ui.results.ResultsViewModel
import ru.skyway.app.ui.results.SortOrder

class ResultsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeFlightRepository()
    private val query = Fixtures.query
    private val cheap = Fixtures.flight
    private val fast = Fixtures.flight.copy(flightId = "fast", priceMinor = 9_000_000, durationMinutes = 60)

    private val clock = Clock.fixed(Instant.parse("2026-11-17T08:00:00Z"), ZoneOffset.UTC)

    private fun viewModel() = ResultsViewModel(query, repository, FakeAirportRepository(), SavedStateHandle(), clock)

    @Test
    fun refreshesOnStartAndShowsRoomData() = runTest {
        val gate = CompletableDeferred<RefreshResult>()
        repository.nextRefresh = { gate.await() }
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        assertEquals(listOf(query to false), repository.refreshCalls)
        assertTrue(viewModel.uiState.value.isInitialLoading)

        // The "network" writes into the repository; the ViewModel only observes it.
        repository.putSearch(query, listOf(fast, cheap))
        repository.snapshots.value = mapOf(
            query.key to SearchSnapshot(listOf(fast, cheap), "2026-11-05T00:00:00Z", PriceInsights(priceLevel = "low")),
        )
        repository.cachedDates.value = listOf(DatePrice("2026-11-18", 1_000_000), DatePrice(query.date, cheap.priceMinor))
        gate.complete(RefreshResult.Updated)

        val state = viewModel.uiState.value
        assertFalse(state.isRefreshing)
        assertEquals(listOf(cheap, fast), state.flights)
        assertEquals("low", state.priceInsights?.priceLevel)
        assertEquals(2, state.cachedDates.size)
        assertEquals(cheap.flightId, state.bestFlightId)
        assertEquals("Париж", state.originCity)
        // Whole month of 2026-11, never before "today" (2026-11-17); unknown prices stay null.
        assertEquals(14, state.dateStrip.size)
        assertEquals("2026-11-17", state.dateStrip.first().date)
        assertEquals("2026-11-30", state.dateStrip.last().date)
        assertEquals(DateOption("2026-11-18", 1_000_000), state.dateStrip[1])
        assertEquals(DateOption("2026-11-19", cheap.priceMinor), state.dateStrip[2])
        assertEquals(null, state.dateStrip[3].lowestPriceMinor)
    }

    @Test
    fun rowAndDateTapsBecomeNavigationEffects() = runTest {
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(ResultsEvent.DateSelected(query.date))
        viewModel.onEvent(ResultsEvent.DateSelected("2026-11-20"))
        viewModel.onEvent(ResultsEvent.FlightClicked(cheap.flightId))

        assertEquals(
            "the selected date is not reopened",
            listOf(ResultsEffect.OpenDate(query.copy(date = "2026-11-20")), ResultsEffect.OpenFlight(cheap.flightId)),
            viewModel.effects.take(2).toList(),
        )
    }

    @Test
    fun sortAndFavoritesFollowEvents() = runTest {
        repository.putSearch(query, listOf(fast, cheap))
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(ResultsEvent.SortChanged(SortOrder.DURATION))
        assertEquals(listOf(fast, cheap), viewModel.uiState.value.flights)

        viewModel.onEvent(ResultsEvent.ToggleFavorite(cheap.flightId, enabled = true))
        assertEquals(setOf(cheap.flightId), viewModel.uiState.value.favoriteIds)
    }

    @Test
    fun failedRefreshShowsErrorAndOneShotMessage() = runTest {
        repository.nextRefresh = { RefreshResult.Failed("Ключ SerpApi не задан") }
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        assertEquals("Ключ SerpApi не задан", viewModel.uiState.value.errorMessage)
        assertEquals(ResultsEffect.ShowMessage("Ключ SerpApi не задан"), viewModel.effects.first())
    }

    @Test
    fun manualRefreshIsForcedAndConfirmed() = runTest {
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(ResultsEvent.Refresh)

        assertEquals(listOf(query to false, query to true), repository.refreshCalls)
        assertEquals(ResultsEffect.ShowMessage("Данные обновлены"), viewModel.effects.first())
        assertNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun favoriteFailureBecomesMessage() = runTest {
        repository.failFavorites = true
        val viewModel = viewModel()

        viewModel.onEvent(ResultsEvent.ToggleFavorite(cheap.flightId, enabled = true))

        assertEquals(ResultsEffect.ShowMessage("Не удалось обновить избранное"), viewModel.effects.first())
    }
}
