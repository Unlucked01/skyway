package ru.skyway.app.ui.settings

import androidx.navigation.NavGraphBuilder
import ru.skyway.app.ui.navigation.Settings
import androidx.navigation.compose.composable

fun NavGraphBuilder.settingsScreen(onNavigateBack: () -> Unit, onShowMessage: (String) -> Unit) {
    composable<Settings> {
        SettingsRoute(onNavigateBack = onNavigateBack, onShowMessage = onShowMessage)
    }
}
