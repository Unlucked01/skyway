package ru.skyway.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import ru.skyway.app.data.settings.SettingsRepository
import ru.skyway.app.data.settings.UserSettings

sealed interface MainUiState {
    /** Settings are still being read; the splash screen stays up meanwhile. */
    data object Loading : MainUiState
    data class Ready(val settings: UserSettings) : MainUiState
}

/** Activity-level state: only the appearance settings needed to build the theme. */
class MainViewModel(settingsRepository: SettingsRepository) : ViewModel() {
    // Eagerly: the splash keep-on-screen condition reads it before Compose subscribes.
    val uiState: StateFlow<MainUiState> = settingsRepository.settings
        .map<UserSettings, MainUiState> { MainUiState.Ready(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, MainUiState.Loading)

    companion object {
        val Factory = viewModelFactory {
            initializer { MainViewModel(appContainer.settingsRepository) }
        }
    }
}
