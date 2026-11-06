package ru.skyway.app.ui.flight

import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.toRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.skyway.app.appContainer
import ru.skyway.app.data.repository.FlightRepository
import ru.skyway.app.data.repository.TripRepository
import ru.skyway.app.model.Flight
import ru.skyway.app.model.SaveResult
import ru.skyway.app.ui.navigation.FlightDetails

sealed interface FlightDetailsUiState {
    data object Loading : FlightDetailsUiState
    data object NotFound : FlightDetailsUiState
    data class Content(
        val flight: Flight,
        val isFavorite: Boolean,
        /** Offer shown in the save confirmation dialog, or null when the dialog is closed. */
        val pendingSave: Flight? = null,
        val isSaving: Boolean = false,
    ) : FlightDetailsUiState
}

sealed interface FlightDetailsEvent {
    data object ToggleFavorite : FlightDetailsEvent
    data object SaveClicked : FlightDetailsEvent
    data object ConfirmSave : FlightDetailsEvent
    data object DismissSave : FlightDetailsEvent
    data object AddToCalendar : FlightDetailsEvent
    data object BackClicked : FlightDetailsEvent
}

sealed interface FlightDetailsEffect {
    data class OpenTrip(val tripId: String) : FlightDetailsEffect
    data class OpenCalendar(val flight: Flight) : FlightDetailsEffect
    data class ShowMessage(val text: String) : FlightDetailsEffect
    /** The first trip was just saved: the app may ask for POST_NOTIFICATIONS for departure reminders. */
    data object RequestNotificationPermission : FlightDetailsEffect
    data object NavigateBack : FlightDetailsEffect
}

private data class SaveDialogState(val pending: Flight? = null, val isSaving: Boolean = false)

class FlightDetailsViewModel(
    private val flightId: String,
    private val flightRepository: FlightRepository,
    private val tripRepository: TripRepository,
) : ViewModel() {
    private val saveDialog = MutableStateFlow(SaveDialogState())

    private val _effects = Channel<FlightDetailsEffect>(Channel.BUFFERED)
    val effects: Flow<FlightDetailsEffect> = _effects.receiveAsFlow()

    val uiState: StateFlow<FlightDetailsUiState> =
        combine(
            flightRepository.observeFlight(flightId),
            flightRepository.observeFavoriteIds(),
            saveDialog,
        ) { flight, favoriteIds, dialog ->
            if (flight == null) {
                FlightDetailsUiState.NotFound
            } else {
                FlightDetailsUiState.Content(
                    flight = flight,
                    isFavorite = flight.flightId in favoriteIds,
                    pendingSave = dialog.pending,
                    isSaving = dialog.isSaving,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FlightDetailsUiState.Loading)

    fun onEvent(event: FlightDetailsEvent) {
        if (event == FlightDetailsEvent.BackClicked) {
            send(FlightDetailsEffect.NavigateBack)
            return
        }
        val content = uiState.value as? FlightDetailsUiState.Content ?: return
        when (event) {
            FlightDetailsEvent.ToggleFavorite -> toggleFavorite(!content.isFavorite)
            FlightDetailsEvent.SaveClicked -> saveDialog.value = SaveDialogState(pending = content.flight)
            FlightDetailsEvent.DismissSave -> if (!saveDialog.value.isSaving) saveDialog.value = SaveDialogState()
            FlightDetailsEvent.ConfirmSave -> confirmSave()
            FlightDetailsEvent.AddToCalendar -> send(FlightDetailsEffect.OpenCalendar(content.flight))
            FlightDetailsEvent.BackClicked -> Unit
        }
    }

    private fun toggleFavorite(enabled: Boolean) {
        viewModelScope.launch {
            try {
                flightRepository.setFavorite(flightId, enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _effects.send(FlightDetailsEffect.ShowMessage("Не удалось обновить избранное"))
            }
        }
    }

    private fun confirmSave() {
        val dialog = saveDialog.value
        val expected = dialog.pending ?: return
        if (dialog.isSaving) return
        saveDialog.value = dialog.copy(isSaving = true)
        viewModelScope.launch {
            try {
                when (val result = tripRepository.save(expected)) {
                    is SaveResult.Saved -> {
                        if (result.isFirstTrip) _effects.send(FlightDetailsEffect.RequestNotificationPermission)
                        openTrip(result.id)
                    }
                    is SaveResult.Existing -> openTrip(result.id)
                    is SaveResult.Changed -> {
                        // The offer was refreshed meanwhile: ask again with the new price.
                        saveDialog.value = SaveDialogState(pending = result.flight)
                        _effects.send(FlightDetailsEffect.ShowMessage("Условия изменились. Подтвердите новую цену"))
                    }
                    is SaveResult.Rejected -> {
                        saveDialog.value = SaveDialogState()
                        _effects.send(FlightDetailsEffect.ShowMessage(result.reason))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saveDialog.update { it.copy(isSaving = false) }
                _effects.send(FlightDetailsEffect.ShowMessage("Не удалось сохранить поездку"))
            }
        }
    }

    private suspend fun openTrip(tripId: String) {
        saveDialog.value = SaveDialogState()
        _effects.send(FlightDetailsEffect.OpenTrip(tripId))
    }

    private fun send(effect: FlightDetailsEffect) {
        viewModelScope.launch { _effects.send(effect) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                FlightDetailsViewModel(
                    flightId = createSavedStateHandle().toRoute<FlightDetails>().id,
                    flightRepository = appContainer.flightRepository,
                    tripRepository = appContainer.tripRepository,
                )
            }
        }
    }
}
