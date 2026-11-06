package ru.skyway.app.ui.favorites

import androidx.navigation.NavGraphBuilder
import ru.skyway.app.ui.navigation.Favorites
import ru.skyway.app.ui.navigation.skyWayComposable

fun NavGraphBuilder.favoritesScreen(
    onOpenFlight: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onShowMessage: (String) -> Unit,
    onShowUndo: (message: String, onUndo: () -> Unit) -> Unit,
) {
    skyWayComposable<Favorites> {
        FavoritesRoute(
            onOpenFlight = onOpenFlight,
            onOpenSearch = onOpenSearch,
            onShowMessage = onShowMessage,
            onShowUndo = onShowUndo,
        )
    }
}
