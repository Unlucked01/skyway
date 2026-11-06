package ru.skyway.app.ui

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.testing.FakeFlightRepository
import ru.skyway.app.testing.FakeSettingsRepository
import ru.skyway.app.testing.FakeTripRepository
import ru.skyway.app.testing.Fixtures
import ru.skyway.app.testing.MainDispatcherRule
import ru.skyway.app.testing.keepCollecting
import ru.skyway.app.ui.favorites.FavoritesEffect
import ru.skyway.app.ui.favorites.FavoritesEvent
import ru.skyway.app.ui.favorites.FavoritesUiState
import ru.skyway.app.ui.favorites.FavoritesViewModel
import ru.skyway.app.ui.settings.SettingsEffect
import ru.skyway.app.ui.settings.SettingsEvent
import ru.skyway.app.ui.settings.SettingsUiState
import ru.skyway.app.ui.settings.SettingsViewModel
import ru.skyway.app.ui.trips.TripsEffect
import ru.skyway.app.ui.trips.TripsEvent
import ru.skyway.app.ui.trips.TripsUiState
import ru.skyway.app.ui.trips.TripsViewModel
import java.time.Instant

class TripsAndSettingsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val past = Fixtures.trip
    private val future = past.copy(tripId = "future", flight = past.flight.copy(departureUtc = "2026-12-01T09:00:00Z"))

    @Test
    fun tripsSplitIntoUpcomingAndPast() = runTest {
        val repository = FakeTripRepository()
        val viewModel = TripsViewModel(repository, now = { Instant.parse("2026-11-20T00:00:00Z") })
        keepCollecting(viewModel.uiState)
        assertEquals(TripsUiState.Empty, viewModel.uiState.value)

        repository.trips.value = listOf(past, future)

        assertEquals(
            TripsUiState.Content(upcoming = listOf(future), past = listOf(past), nearestDaysUntil = 11),
            viewModel.uiState.value,
        )
    }

    @Test
    fun swipeDeleteGoesThroughRoomAndUndoRestoresTheSameTrip() = runTest {
        val repository = FakeTripRepository().apply { trips.value = listOf(past, future) }
        val viewModel = TripsViewModel(repository, now = { Instant.parse("2026-11-20T00:00:00Z") })
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(TripsEvent.Delete(future.tripId))

        assertEquals(TripsEffect.ShowUndo, viewModel.effects.first())
        assertEquals(listOf(past), repository.trips.value)
        assertEquals(TripsUiState.Content(upcoming = emptyList(), past = listOf(past)), viewModel.uiState.value)

        viewModel.onEvent(TripsEvent.UndoDelete)
        assertEquals(setOf(past, future), repository.trips.value.toSet())
        assertEquals(listOf(future), (viewModel.uiState.value as TripsUiState.Content).upcoming)

        viewModel.onEvent(TripsEvent.UndoDelete)
        assertEquals("undo works once", 2, repository.trips.value.size)
    }

    @Test
    fun tripsNavigationGoesThroughEffects() = runTest {
        val viewModel = TripsViewModel(FakeTripRepository())
        viewModel.onEvent(TripsEvent.TripClicked("id"))
        viewModel.onEvent(TripsEvent.ScanClicked)
        assertEquals(TripsEffect.OpenTrip("id"), viewModel.effects.first())
        assertEquals(TripsEffect.OpenScanner, viewModel.effects.first())
    }

    @Test
    fun favoriteRemovalCanBeUndone() = runTest {
        val flights = FakeFlightRepository().apply {
            putSearch(Fixtures.query, listOf(Fixtures.flight))
            favoriteIds.value = setOf(Fixtures.flight.flightId)
        }
        val viewModel = FavoritesViewModel(flights)
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(FavoritesEvent.Remove(Fixtures.flight.flightId))
        assertEquals(FavoritesEffect.ShowUndo, viewModel.effects.first())
        assertEquals(FavoritesUiState.Empty, viewModel.uiState.value)

        viewModel.onEvent(FavoritesEvent.UndoRemove)
        assertEquals(FavoritesUiState.Content(listOf(Fixtures.flight)), viewModel.uiState.value)
    }

    @Test
    fun settingsArePersistedThroughRepository() = runTest {
        val repository = FakeSettingsRepository()
        val viewModel = SettingsViewModel(repository, FakeFlightRepository(), dynamicColorSupported = true)
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(SettingsEvent.ThemeSelected(ThemeMode.DARK))
        viewModel.onEvent(SettingsEvent.DynamicColorChanged(true))

        assertEquals(SettingsUiState.Content(ThemeMode.DARK, dynamicColor = true, dynamicColorSupported = true), viewModel.uiState.value)
        assertEquals(ThemeMode.DARK, repository.settings.first().themeMode)
    }

    @Test
    fun clearingCacheReportsBack() = runTest {
        val flights = FakeFlightRepository()
        val viewModel = SettingsViewModel(FakeSettingsRepository(), flights, dynamicColorSupported = false)

        viewModel.onEvent(SettingsEvent.ClearCacheClicked)

        assertTrue(flights.cacheCleared)
        assertEquals(SettingsEffect.ShowMessage("Кэш поиска очищен"), viewModel.effects.first())
    }
}
