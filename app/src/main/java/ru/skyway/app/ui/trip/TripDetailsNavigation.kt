package ru.skyway.app.ui.trip

import androidx.navigation.NavGraphBuilder
import androidx.navigation.navDeepLink
import ru.skyway.app.ui.navigation.TripDetails
import ru.skyway.app.ui.navigation.skyWayComposable

fun NavGraphBuilder.tripDetailsScreen(onNavigateBack: () -> Unit, onShowMessage: (String) -> Unit) {
    // skyway://trip/{id} opens a saved trip directly (also from departure notifications).
    skyWayComposable<TripDetails>(
        deepLinks = listOf(navDeepLink<TripDetails>(basePath = TripDetails.DEEP_LINK_BASE)),
    ) {
        TripDetailsRoute(onNavigateBack = onNavigateBack, onShowMessage = onShowMessage)
    }
}
