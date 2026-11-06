package ru.skyway.app.ui.scanner

import androidx.navigation.NavGraphBuilder
import ru.skyway.app.ui.navigation.Scanner
import ru.skyway.app.ui.navigation.skyWayComposable

// skyway://scanner (the "Сканировать QR" shortcut) is routed as a tab switch in SkyWayApp.
fun NavGraphBuilder.scannerScreen(
    onOpenTrip: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    skyWayComposable<Scanner> {
        ScannerRoute(
            onOpenTrip = onOpenTrip,
            onShowMessage = onShowMessage,
            onRequestNotificationPermission = onRequestNotificationPermission,
        )
    }
}
