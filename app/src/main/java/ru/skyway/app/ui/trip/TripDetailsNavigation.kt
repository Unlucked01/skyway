package ru.skyway.app.ui.trip

import androidx.navigation.NavGraphBuilder
import androidx.navigation.navDeepLink
import ru.skyway.app.ui.navigation.TripDetails
import androidx.navigation.compose.composable

fun NavGraphBuilder.tripDetailsScreen(onNavigateBack: () -> Unit, onShowMessage: (String) -> Unit) {
    // skyway://trip/{id} opens a saved trip directly (also from departure notifications).
    composable<TripDetails>(
        deepLinks = listOf(navDeepLink<TripDetails>(basePath = TripDetails.DEEP_LINK_BASE)),
    ) {
        TripDetailsRoute(onNavigateBack = onNavigateBack, onShowMessage = onShowMessage)
    }
}
