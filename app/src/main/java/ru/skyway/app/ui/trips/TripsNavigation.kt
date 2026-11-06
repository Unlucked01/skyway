package ru.skyway.app.ui.trips

import androidx.navigation.NavGraphBuilder
import ru.skyway.app.ui.navigation.Trips
import ru.skyway.app.ui.navigation.skyWayComposable

// skyway://trips (the "Мои поездки" shortcut) is routed as a tab switch in SkyWayApp.
fun NavGraphBuilder.tripsScreen(
    onOpenTrip: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenScanner: () -> Unit,
    onShowMessage: (String) -> Unit,
    onShowUndo: (message: String, onUndo: () -> Unit) -> Unit,
) {
    skyWayComposable<Trips> {
        TripsRoute(
            onOpenTrip = onOpenTrip,
            onOpenSearch = onOpenSearch,
            onOpenScanner = onOpenScanner,
            onShowMessage = onShowMessage,
            onShowUndo = onShowUndo,
        )
    }
}
