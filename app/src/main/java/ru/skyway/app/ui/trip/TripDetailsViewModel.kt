package ru.skyway.app.ui.trip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.toRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.skyway.app.appContainer
import ru.skyway.app.data.repository.FlightRepository
import ru.skyway.app.data.repository.TripRepository
import ru.skyway.app.model.Flight
import ru.skyway.app.model.IMPORT_SOURCE_QR
import ru.skyway.app.model.QrMatrix
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.daysUntilDeparture
import ru.skyway.app.sharing.TripImageExporter
import ru.skyway.app.ui.navigation.TripDetails
import java.time.Instant

sealed interface TripDetailsUiState {
    data object Loading : TripDetailsUiState
    data object NotFound : TripDetailsUiState
    data class Content(
        val trip: SavedTrip,
        val qr: QrMatrix?,
        val isExporting: Boolean = false,
        /** Same flight in the latest cached search; null when it is no longer cached. */
        val latestPrice: CachedPrice? = null,
        /** Calendar days until departure (negative for a past trip). */
        val daysUntil: Long? = null,
    ) : TripDetailsUiState {
        val createdAt: String get() = trip.createdAt
        val importSource: String get() = trip.importSource
        val isImported: Boolean get() = importSource == IMPORT_SOURCE_QR

        /** Latest cached price minus the saved snapshot price (negative = cheaper now). */
        val priceChangeMinor: Long? get() = latestPrice?.let { it.priceMinor - trip.flight.priceMinor }
    }
}

data class CachedPrice(val priceMinor: Long, val fetchedAt: String)

sealed interface TripDetailsEvent {
    data object Share : TripDetailsEvent
    data object SaveImage : TripDetailsEvent
    data class ImageDestinationChosen(val uri: String?) : TripDetailsEvent
    data object AddToCalendar : TripDetailsEvent
    data object DeleteConfirmed : TripDetailsEvent
    data object BackClicked : TripDetailsEvent
}

sealed interface TripDetailsEffect {
    data class ShareImage(val uri: String) : TripDetailsEffect
    data class PickImageDestination(val suggestedName: String) : TripDetailsEffect
    data class OpenCalendar(val flight: Flight) : TripDetailsEffect
    data class ShowMessage(val text: String) : TripDetailsEffect
    data object NavigateBack : TripDetailsEffect
}

private data class TripWithQr(val trip: SavedTrip, val qr: QrMatrix?)

class TripDetailsViewModel(
    private val tripId: String,
    private val tripRepository: TripRepository,
    private val flightRepository: FlightRepository,
    private val exporter: TripImageExporter,
    private val now: () -> Instant = Instant::now,
) : ViewModel() {
    private val isExporting = MutableStateFlow(false)

    private val _effects = Channel<TripDetailsEffect>(Channel.BUFFERED)
    val effects: Flow<TripDetailsEffect> = _effects.receiveAsFlow()

    // Single shared upstream subscription to Room for both QR rendering and live price join.
    private val sharedTrip = tripRepository.observeTrip(tripId)
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val tripWithQr = sharedTrip.map { trip -> trip?.let { TripWithQr(it, renderQr(it)) } }

    // Follows the trip's flightId into the flights table (Room only, no network).
    @OptIn(ExperimentalCoroutinesApi::class)
    private val latestPrice = sharedTrip
        .map { it?.flight?.flightId }
        .distinctUntilChanged()
        .flatMapLatest { flightId ->
            if (flightId == null) flowOf(null) else flightRepository.observeFlight(flightId)
        }
        .map { flight -> flight?.let { CachedPrice(it.priceMinor, it.fetchedAt) } }

    val uiState: StateFlow<TripDetailsUiState> =
        combine(tripWithQr, latestPrice, isExporting) { loaded, latest, exporting ->
            if (loaded == null) {
                TripDetailsUiState.NotFound
            } else {
                TripDetailsUiState.Content(
                    trip = loaded.trip,
                    qr = loaded.qr,
                    isExporting = exporting,
                    latestPrice = latest,
                    daysUntil = daysUntilDeparture(loaded.trip.flight, now()),
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripDetailsUiState.Loading)

    fun onEvent(event: TripDetailsEvent) {
        if (event == TripDetailsEvent.BackClicked) {
            send(TripDetailsEffect.NavigateBack)
            return
        }
        val trip = (uiState.value as? TripDetailsUiState.Content)?.trip ?: return
        when (event) {
            TripDetailsEvent.Share -> export("Не удалось подготовить или передать изображение") {
                _effects.send(TripDetailsEffect.ShareImage(exporter.exportForSharing(trip)))
            }
            TripDetailsEvent.SaveImage -> send(TripDetailsEffect.PickImageDestination(exporter.suggestedFileName(trip)))
            is TripDetailsEvent.ImageDestinationChosen -> event.uri?.let { target ->
                export("Не удалось сохранить изображение") {
                    exporter.saveTo(trip, target)
                    _effects.send(TripDetailsEffect.ShowMessage("Изображение сохранено"))
                }
            }
            TripDetailsEvent.AddToCalendar -> send(TripDetailsEffect.OpenCalendar(trip.flight))
            TripDetailsEvent.DeleteConfirmed -> delete()
            TripDetailsEvent.BackClicked -> Unit
        }
    }

    private suspend fun renderQr(trip: SavedTrip): QrMatrix? =
        try {
            exporter.qrMatrix(trip)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    private fun export(failureMessage: String, block: suspend () -> Unit) {
        if (isExporting.value) return
        isExporting.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _effects.send(TripDetailsEffect.ShowMessage(failureMessage))
            } finally {
                isExporting.value = false
            }
        }
    }

    private fun delete() {
        viewModelScope.launch {
            try {
                tripRepository.deleteTrip(tripId)
                _effects.send(TripDetailsEffect.NavigateBack)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _effects.send(TripDetailsEffect.ShowMessage("Не удалось удалить поездку"))
            }
        }
    }

    private fun send(effect: TripDetailsEffect) {
        viewModelScope.launch { _effects.send(effect) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                TripDetailsViewModel(
                    tripId = createSavedStateHandle().toRoute<TripDetails>().id,
                    tripRepository = appContainer.tripRepository,
                    flightRepository = appContainer.flightRepository,
                    exporter = appContainer.tripImageExporter,
                )
            }
        }
    }
}
