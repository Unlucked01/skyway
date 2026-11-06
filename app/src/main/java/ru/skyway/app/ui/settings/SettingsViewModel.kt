package ru.skyway.app.ui.settings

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
import ru.skyway.app.BuildConfig
import ru.skyway.app.appContainer
import ru.skyway.app.data.repository.FlightRepository
import ru.skyway.app.data.settings.SettingsRepository
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.ui.theme.supportsDynamicColor

sealed interface SettingsUiState {
    data object Loading : SettingsUiState
    data class Content(
        val themeMode: ThemeMode,
        val dynamicColor: Boolean,
        val dynamicColorSupported: Boolean,
        val appVersion: String = "",
    ) : SettingsUiState
}

sealed interface SettingsEvent {
    data class ThemeSelected(val mode: ThemeMode) : SettingsEvent
    data class DynamicColorChanged(val enabled: Boolean) : SettingsEvent
    data object ClearCacheClicked : SettingsEvent
    data object BackClicked : SettingsEvent
}

sealed interface SettingsEffect {
    data class ShowMessage(val text: String) : SettingsEffect
    data object NavigateBack : SettingsEffect
}

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val flightRepository: FlightRepository,
    private val dynamicColorSupported: Boolean,
    private val appVersion: String = "",
) : ViewModel() {
    private val _effects = Channel<SettingsEffect>(Channel.BUFFERED)
    val effects: Flow<SettingsEffect> = _effects.receiveAsFlow()

    val uiState: StateFlow<SettingsUiState> = settingsRepository.settings
        .map { SettingsUiState.Content(it.themeMode, it.dynamicColor, dynamicColorSupported, appVersion) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState.Loading)

    fun onEvent(event: SettingsEvent) {
        viewModelScope.launch {
            when (event) {
                is SettingsEvent.ThemeSelected -> settingsRepository.setThemeMode(event.mode)
                is SettingsEvent.DynamicColorChanged -> settingsRepository.setDynamicColor(event.enabled)
                SettingsEvent.ClearCacheClicked -> clearCache()
                SettingsEvent.BackClicked -> _effects.send(SettingsEffect.NavigateBack)
            }
        }
    }

    private suspend fun clearCache() {
        val message = try {
            flightRepository.clearSearchCache()
            "Кэш поиска очищен"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Не удалось очистить кэш"
        }
        _effects.send(SettingsEffect.ShowMessage(message))
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                SettingsViewModel(
                    settingsRepository = appContainer.settingsRepository,
                    flightRepository = appContainer.flightRepository,
                    dynamicColorSupported = supportsDynamicColor(),
                    appVersion = BuildConfig.VERSION_NAME,
                )
            }
        }
    }
}
