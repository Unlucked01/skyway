package ru.skyway.app.ui

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import ru.skyway.app.model.RecentSearch
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.testing.FakeAirportRepository
import ru.skyway.app.testing.FakeFlightRepository
import ru.skyway.app.testing.FakeTripRepository
import ru.skyway.app.testing.Fixtures
import ru.skyway.app.testing.MainDispatcherRule
import ru.skyway.app.testing.keepCollecting
import ru.skyway.app.ui.search.AirportField
import ru.skyway.app.ui.search.NextTripUi
import ru.skyway.app.ui.search.RecentSearchUi
import ru.skyway.app.ui.search.SearchEffect
import ru.skyway.app.ui.search.SearchEvent
import ru.skyway.app.ui.search.SearchViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class SearchViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val clock = Clock.fixed(Instant.parse("2026-11-05T12:00:00Z"), ZoneOffset.UTC)
    private val flights = FakeFlightRepository()
    private val trips = FakeTripRepository()
    private val savedStateHandle = SavedStateHandle()

    private fun viewModel() =
        SearchViewModel(FakeAirportRepository(), flights, trips, savedStateHandle, clock)

    @Test
    fun validSubmitNavigatesWithQuery() = runTest {
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(SearchEvent.DateSelected("2026-11-19"))
        viewModel.onEvent(SearchEvent.Submit)

        assertEquals(SearchEffect.NavigateToResults(Fixtures.query), viewModel.effects.first())
        assertNull(viewModel.uiState.value.error)
    }

    @Test
    fun sameAirportsAndPastDateAreRejected() = runTest {
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(SearchEvent.AirportSelected(AirportField.DESTINATION, "CDG"))
        viewModel.onEvent(SearchEvent.Submit)
        assertEquals("Выберите разные аэропорты", viewModel.uiState.value.error)

        viewModel.onEvent(SearchEvent.AirportSelected(AirportField.DESTINATION, "FRA"))
        assertNull("editing clears the error", viewModel.uiState.value.error)
        viewModel.onEvent(SearchEvent.DateSelected("2026-11-01"))
        viewModel.onEvent(SearchEvent.Submit)
        assertEquals("Выберите сегодняшнюю или будущую дату", viewModel.uiState.value.error)
    }

    @Test
    fun swapAndFieldsSurviveRecreation() = runTest {
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)
        viewModel.onEvent(SearchEvent.SwapAirports)

        val restored = viewModel()
        keepCollecting(restored.uiState)

        assertEquals("FRA", restored.uiState.value.origin)
        assertEquals("CDG", restored.uiState.value.destination)
    }

    @Test
    fun exposesNextTripAndRecentSearchesFromRepositories() = runTest {
        trips.trips.value = listOf(Fixtures.trip)
        val recent = RecentSearch(SearchQuery("LHR", "CDG", "2026-12-01"), "2026-11-05T00:00:00Z", 690_000)
        flights.recentSearches.value = listOf(recent)
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        // Departure 2026-11-19 in Paris, "today" 2026-11-05: the card reads "через 14 дней".
        assertEquals(NextTripUi(Fixtures.trip, daysUntil = 14), viewModel.uiState.value.nextTrip)
        assertEquals(
            "cities are resolved in state, the screen only renders them",
            listOf(RecentSearchUi(recent.query, "Лондон → Париж", 690_000)),
            viewModel.uiState.value.recentSearches,
        )
        assertEquals("Париж", viewModel.uiState.value.originCity)
        assertEquals(listOf("LHR", "CDG"), viewModel.uiState.value.recentAirports.map { it.iata })

        viewModel.onEvent(SearchEvent.NextTripClicked)
        assertEquals(SearchEffect.OpenTrip(Fixtures.trip.tripId), viewModel.effects.first())

        viewModel.onEvent(SearchEvent.RecentSearchSelected(recent.query))
        assertEquals(SearchEffect.NavigateToResults(recent.query), viewModel.effects.first())
        assertEquals("LHR", viewModel.uiState.value.origin)
    }
}
