package ru.skyway.app.ui.trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.skyway.app.appContainer
import ru.skyway.app.data.repository.TripRepository
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.daysUntilDeparture
import java.time.Instant

sealed interface TripsUiState {
    data object Loading : TripsUiState
    data object Empty : TripsUiState

    /** [upcoming] by departure ascending (the first one is the hero card), [past] most recent first. */
    data class Content(
        val upcoming: List<SavedTrip>,
        val past: List<SavedTrip>,
        /** Days until the nearest upcoming trip, for its "через N дней" chip. */
        val nearestDaysUntil: Long? = null,
    ) : TripsUiState
}

sealed interface TripsEvent {
    data class TripClicked(val tripId: String) : TripsEvent
    data class Delete(val tripId: String) : TripsEvent
    data object UndoDelete : TripsEvent
    data object FindFlightsClicked : TripsEvent
    data object ScanClicked : TripsEvent
}

sealed interface TripsEffect {
    data class OpenTrip(val tripId: String) : TripsEffect
    /** Snackbar with an "Отменить" action that sends [TripsEvent.UndoDelete]. */
    data object ShowUndo : TripsEffect
    data class ShowMessage(val text: String) : TripsEffect
    data object OpenSearch : TripsEffect
    data object OpenScanner : TripsEffect
}

/** Room is the SSOT: swipe deletes the row in Room, Undo puts the same snapshot back. */
class TripsViewModel(
    private val tripRepository: TripRepository,
    private val now: () -> Instant = Instant::now,
) : ViewModel() {
    private val _effects = Channel<TripsEffect>(Channel.BUFFERED)
    val effects: Flow<TripsEffect> = _effects.receiveAsFlow()

    // Only the latest deletion can be undone, like a single snackbar.
    private var recentlyDeleted: SavedTrip? = null

    val uiState: StateFlow<TripsUiState> = tripRepository.observeTrips()
        .map { trips -> split(trips) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripsUiState.Loading)

    fun onEvent(event: TripsEvent) {
        when (event) {
            is TripsEvent.TripClicked -> send(TripsEffect.OpenTrip(event.tripId))
            is TripsEvent.Delete -> delete(event.tripId)
            TripsEvent.UndoDelete -> undo()
            TripsEvent.FindFlightsClicked -> send(TripsEffect.OpenSearch)
            TripsEvent.ScanClicked -> send(TripsEffect.OpenScanner)
        }
    }

    private fun delete(tripId: String) {
        val content = uiState.value as? TripsUiState.Content ?: return
        val trip = (content.upcoming + content.past).find { it.tripId == tripId } ?: return
        viewModelScope.launch {
            try {
                tripRepository.deleteTrip(tripId)
                recentlyDeleted = trip
                _effects.send(TripsEffect.ShowUndo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _effects.send(TripsEffect.ShowMessage("Не удалось удалить поездку"))
            }
        }
    }

    private fun undo() {
        val trip = recentlyDeleted ?: return
        recentlyDeleted = null
        viewModelScope.launch {
            try {
                tripRepository.restoreTrip(trip)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _effects.send(TripsEffect.ShowMessage("Не удалось вернуть поездку"))
            }
        }
    }

    private fun split(trips: List<SavedTrip>): TripsUiState {
        if (trips.isEmpty()) return TripsUiState.Empty
        val current = now()
        val (upcoming, past) = trips.partition { !Instant.parse(it.flight.departureUtc).isBefore(current) }
        val sortedUpcoming = upcoming.sortedBy { it.flight.departureUtc }
        return TripsUiState.Content(
            upcoming = sortedUpcoming,
            past = past.sortedByDescending { it.flight.departureUtc },
            nearestDaysUntil = sortedUpcoming.firstOrNull()?.let { daysUntilDeparture(it.flight, current) },
        )
    }

    private fun send(effect: TripsEffect) {
        viewModelScope.launch { _effects.send(effect) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { TripsViewModel(appContainer.tripRepository) }
        }
    }
}
