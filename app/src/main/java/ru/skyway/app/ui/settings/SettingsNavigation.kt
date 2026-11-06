package ru.skyway.app.ui.settings

import androidx.navigation.NavGraphBuilder
import ru.skyway.app.ui.navigation.Settings
import ru.skyway.app.ui.navigation.skyWayComposable

fun NavGraphBuilder.settingsScreen(onNavigateBack: () -> Unit, onShowMessage: (String) -> Unit) {
    skyWayComposable<Settings> {
        SettingsRoute(onNavigateBack = onNavigateBack, onShowMessage = onShowMessage)
    }
}
