package ru.skyway.app.ui.favorites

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
import ru.skyway.app.data.repository.FlightRepository
import ru.skyway.app.model.Flight

sealed interface FavoritesUiState {
    data object Loading : FavoritesUiState
    data object Empty : FavoritesUiState
    data class Content(val flights: List<Flight>) : FavoritesUiState
}

sealed interface FavoritesEvent {
    data class FlightClicked(val flightId: String) : FavoritesEvent
    /** Swipe or heart: removes from Room and offers Undo. */
    data class Remove(val flightId: String) : FavoritesEvent
    data object UndoRemove : FavoritesEvent
    data object FindFlightsClicked : FavoritesEvent
}

sealed interface FavoritesEffect {
    data class OpenFlight(val flightId: String) : FavoritesEffect
    data object ShowUndo : FavoritesEffect
    data class ShowMessage(val text: String) : FavoritesEffect
    data object OpenSearch : FavoritesEffect
}

class FavoritesViewModel(private val flightRepository: FlightRepository) : ViewModel() {
    private val _effects = Channel<FavoritesEffect>(Channel.BUFFERED)
    val effects: Flow<FavoritesEffect> = _effects.receiveAsFlow()

    private var recentlyRemoved: String? = null

    val uiState: StateFlow<FavoritesUiState> = flightRepository.observeFavorites()
        .map { flights -> if (flights.isEmpty()) FavoritesUiState.Empty else FavoritesUiState.Content(flights) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FavoritesUiState.Loading)

    fun onEvent(event: FavoritesEvent) {
        when (event) {
            is FavoritesEvent.FlightClicked -> send(FavoritesEffect.OpenFlight(event.flightId))
            is FavoritesEvent.Remove -> remove(event.flightId)
            FavoritesEvent.UndoRemove -> undo()
            FavoritesEvent.FindFlightsClicked -> send(FavoritesEffect.OpenSearch)
        }
    }

    private fun remove(flightId: String) {
        viewModelScope.launch {
            if (setFavorite(flightId, enabled = false)) {
                recentlyRemoved = flightId
                _effects.send(FavoritesEffect.ShowUndo)
            }
        }
    }

    private fun undo() {
        val flightId = recentlyRemoved ?: return
        recentlyRemoved = null
        viewModelScope.launch { setFavorite(flightId, enabled = true) }
    }

    private suspend fun setFavorite(flightId: String, enabled: Boolean): Boolean =
        try {
            flightRepository.setFavorite(flightId, enabled)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _effects.send(FavoritesEffect.ShowMessage("Не удалось обновить избранное"))
            false
        }

    private fun send(effect: FavoritesEffect) {
        viewModelScope.launch { _effects.send(effect) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { FavoritesViewModel(appContainer.flightRepository) }
        }
    }
}
