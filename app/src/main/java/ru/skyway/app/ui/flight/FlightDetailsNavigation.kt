package ru.skyway.app.ui.flight

import androidx.navigation.NavGraphBuilder
import ru.skyway.app.ui.navigation.FlightDetails
import androidx.navigation.compose.composable

fun NavGraphBuilder.flightDetailsScreen(
    onOpenTrip: (String) -> Unit,
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    composable<FlightDetails> {
        FlightDetailsRoute(
            onOpenTrip = onOpenTrip,
            onNavigateBack = onNavigateBack,
            onShowMessage = onShowMessage,
            onRequestNotificationPermission = onRequestNotificationPermission,
        )
    }
}
