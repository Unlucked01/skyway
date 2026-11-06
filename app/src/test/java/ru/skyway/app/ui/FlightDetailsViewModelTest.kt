package ru.skyway.app.ui

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.skyway.app.model.SaveResult
import ru.skyway.app.testing.FakeFlightRepository
import ru.skyway.app.testing.FakeTripRepository
import ru.skyway.app.testing.Fixtures
import ru.skyway.app.testing.MainDispatcherRule
import ru.skyway.app.testing.keepCollecting
import ru.skyway.app.ui.flight.FlightDetailsEffect
import ru.skyway.app.ui.flight.FlightDetailsEvent
import ru.skyway.app.ui.flight.FlightDetailsUiState
import ru.skyway.app.ui.flight.FlightDetailsViewModel

class FlightDetailsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val flights = FakeFlightRepository()
    private val trips = FakeTripRepository()
    private val flight = Fixtures.flight

    private fun viewModel() = FlightDetailsViewModel(flight.flightId, flights, trips)

    private fun FlightDetailsViewModel.content() = uiState.value as FlightDetailsUiState.Content

    @Test
    fun missingFlightIsNotFound() = runTest {
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)
        assertEquals(FlightDetailsUiState.NotFound, viewModel.uiState.value)
    }

    @Test
    fun confirmedSaveOpensTrip() = runTest {
        flights.putSearch(Fixtures.query, listOf(flight))
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(FlightDetailsEvent.SaveClicked)
        assertEquals(flight, viewModel.content().pendingSave)

        viewModel.onEvent(FlightDetailsEvent.ConfirmSave)

        assertEquals(FlightDetailsEffect.OpenTrip("trip-1"), viewModel.effects.first())
        assertEquals(listOf(flight), trips.saved)
        assertNull(viewModel.content().pendingSave)
    }

    @Test
    fun firstSavedTripAsksForNotificationsBeforeOpening() = runTest {
        trips.saveResult = { SaveResult.Saved("trip-1", isFirstTrip = true) }
        flights.putSearch(Fixtures.query, listOf(flight))
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(FlightDetailsEvent.SaveClicked)
        viewModel.onEvent(FlightDetailsEvent.ConfirmSave)

        assertEquals(
            listOf(FlightDetailsEffect.RequestNotificationPermission, FlightDetailsEffect.OpenTrip("trip-1")),
            viewModel.effects.take(2).toList(),
        )
    }

    @Test
    fun changedOfferAsksAgainWithNewPrice() = runTest {
        flights.putSearch(Fixtures.query, listOf(flight))
        val newer = flight.copy(priceMinor = 1)
        trips.saveResult = { SaveResult.Changed(newer) }
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(FlightDetailsEvent.SaveClicked)
        viewModel.onEvent(FlightDetailsEvent.ConfirmSave)

        assertEquals(newer, viewModel.content().pendingSave)
        assertTrue((viewModel.effects.first() as FlightDetailsEffect.ShowMessage).text.startsWith("Условия изменились"))
    }

    @Test
    fun favoriteToggleAndCalendarEffect() = runTest {
        flights.putSearch(Fixtures.query, listOf(flight))
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(FlightDetailsEvent.ToggleFavorite)
        assertTrue(viewModel.content().isFavorite)

        viewModel.onEvent(FlightDetailsEvent.AddToCalendar)
        assertEquals(FlightDetailsEffect.OpenCalendar(flight), viewModel.effects.first())
    }
}
