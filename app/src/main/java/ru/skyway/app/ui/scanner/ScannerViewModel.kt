package ru.skyway.app.ui.scanner

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.skyway.app.appContainer
import ru.skyway.app.data.repository.TripRepository
import ru.skyway.app.model.ImportResult
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.TripCodec
import ru.skyway.app.scanner.QrImageReader

data class ScannerUiState(
    /** Decoded QR waiting for the user's confirmation; Room is untouched until then. */
    val preview: SavedTrip? = null,
    val isScanning: Boolean = false,
    val isBusy: Boolean = false,
    val error: String? = null,
)

sealed interface ScannerEvent {
    data object StartScanning : ScannerEvent
    data object StopScanning : ScannerEvent
    class CodeDetected(val payload: ByteArray) : ScannerEvent
    data class CameraFailed(val message: String) : ScannerEvent
    data object ImagePickerOpened : ScannerEvent
    data class ImagePicked(val uri: String?) : ScannerEvent
    data object ImportClicked : ScannerEvent
}

sealed interface ScannerEffect {
    data class OpenTrip(val tripId: String) : ScannerEffect
    data class ShowMessage(val text: String) : ScannerEffect
    /** A valid SkyWay QR was decoded: confirm with a haptic tick. */
    data object CodeFound : ScannerEffect
    /** The imported trip is the first one: departure reminders need POST_NOTIFICATIONS. */
    data object RequestNotificationPermission : ScannerEffect
}

class ScannerViewModel(
    private val tripRepository: TripRepository,
    private val qrImageReader: QrImageReader,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ScannerUiState(preview = restorePreview()))
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    private val _effects = Channel<ScannerEffect>(Channel.BUFFERED)
    val effects: Flow<ScannerEffect> = _effects.receiveAsFlow()

    // Persisted in SavedStateHandle so cancelling the photo picker after process death still resumes cleanly.
    private var resumeAfterPicker: Boolean
        get() = savedStateHandle[KEY_RESUME_AFTER_PICKER] ?: false
        set(value) {
            savedStateHandle[KEY_RESUME_AFTER_PICKER] = value
        }

    fun onEvent(event: ScannerEvent) {
        when (event) {
            ScannerEvent.StartScanning -> startScanning()
            ScannerEvent.StopScanning -> _uiState.update { it.copy(isScanning = false) }
            is ScannerEvent.CodeDetected -> accept(event.payload)
            is ScannerEvent.CameraFailed -> showError(event.message)
            ScannerEvent.ImagePickerOpened -> {
                resumeAfterPicker = _uiState.value.isScanning
                _uiState.update { it.copy(isScanning = false) }
            }
            is ScannerEvent.ImagePicked -> onImagePicked(event.uri)
            ScannerEvent.ImportClicked -> importPreview()
        }
    }

    private fun startScanning() {
        setPreview(null)
        _uiState.value = ScannerUiState(isScanning = true)
    }

    private fun onImagePicked(uri: String?) {
        val resume = resumeAfterPicker
        resumeAfterPicker = false
        if (uri == null) {
            if (resume) startScanning()
            return
        }
        _uiState.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch {
            try {
                accept(qrImageReader.read(uri))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError(e.message ?: "Ошибка чтения изображения")
            }
        }
    }

    private fun accept(payload: ByteArray) {
        val trip = runCatching { TripCodec.decode(payload) }.getOrElse {
            showError(it.message ?: "Неподходящий QR SkyWay")
            return
        }
        setPreview(trip)
        _uiState.value = ScannerUiState(preview = trip)
        viewModelScope.launch { _effects.send(ScannerEffect.CodeFound) }
    }

    private fun importPreview() {
        val trip = _uiState.value.preview ?: return
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            try {
                when (val result = tripRepository.importTrip(trip)) {
                    is ImportResult.Saved -> {
                        if (result.isFirstTrip) _effects.send(ScannerEffect.RequestNotificationPermission)
                        openTrip(result.id, message = null)
                    }
                    is ImportResult.Duplicate -> openTrip(result.id, "Поездка уже добавлена")
                    is ImportResult.Conflict -> openTrip(result.id, "Конфликт с сохранённой поездкой — открыта существующая")
                    is ImportResult.Rejected -> showError(result.reason)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showError("Не удалось сохранить поездку")
            }
        }
    }

    private suspend fun openTrip(tripId: String, message: String?) {
        setPreview(null)
        _uiState.value = ScannerUiState()
        message?.let { _effects.send(ScannerEffect.ShowMessage(it)) }
        _effects.send(ScannerEffect.OpenTrip(tripId))
    }

    private fun showError(message: String) {
        _uiState.update { it.copy(isScanning = false, isBusy = false, error = message) }
    }

    // The validated payload is kept as a string so the preview survives process death.
    private fun setPreview(trip: SavedTrip?) {
        savedStateHandle[KEY_PAYLOAD] = trip?.let { String(TripCodec.encode(it), Charsets.UTF_8) }
    }

    private fun restorePreview(): SavedTrip? =
        savedStateHandle.get<String>(KEY_PAYLOAD)?.let { payload ->
            runCatching { TripCodec.decode(payload.toByteArray(Charsets.UTF_8)) }.getOrNull()
        }

    companion object {
        private const val KEY_PAYLOAD = "payload"
        private const val KEY_RESUME_AFTER_PICKER = "resume_after_picker"

        val Factory = viewModelFactory {
            initializer {
                ScannerViewModel(
                    tripRepository = appContainer.tripRepository,
                    qrImageReader = appContainer.qrImageReader,
                    savedStateHandle = createSavedStateHandle(),
                )
            }
        }
    }
}
