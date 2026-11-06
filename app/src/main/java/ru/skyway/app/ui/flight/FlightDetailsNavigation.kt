package ru.skyway.app.ui.flight

import androidx.navigation.NavGraphBuilder
import ru.skyway.app.ui.navigation.FlightDetails
import ru.skyway.app.ui.navigation.skyWayComposable

fun NavGraphBuilder.flightDetailsScreen(
    onOpenTrip: (String) -> Unit,
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    skyWayComposable<FlightDetails> {
        FlightDetailsRoute(
            onOpenTrip = onOpenTrip,
            onNavigateBack = onNavigateBack,
            onShowMessage = onShowMessage,
            onRequestNotificationPermission = onRequestNotificationPermission,
        )
    }
}
