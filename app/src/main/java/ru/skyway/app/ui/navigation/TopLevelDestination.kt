package ru.skyway.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import kotlin.reflect.KClass

enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    SEARCH(Search, Search::class, "Поиск", Icons.Outlined.Search, Icons.Filled.Search),
    FAVORITES(Favorites, Favorites::class, "Избранное", Icons.Outlined.FavoriteBorder, Icons.Filled.Favorite),
    TRIPS(Trips, Trips::class, "Поездки", Icons.Outlined.WorkOutline, Icons.Filled.Work),
    SCANNER(Scanner, Scanner::class, "Сканер", Icons.Outlined.QrCodeScanner, Icons.Filled.QrCodeScanner),
}

/**
 * Launcher shortcuts (skyway://trips, skyway://scanner) open a tab. They are routed through
 * [navigateToTopLevel] rather than navDeepLink: a synthetic [Search, Trips] stack would make the
 * Trips screen part of the Search tab's saved state.
 */
fun topLevelForDeepLink(uri: String?): TopLevelDestination? = when (uri?.trimEnd('/')) {
    Trips.DEEP_LINK -> TopLevelDestination.TRIPS
    Scanner.DEEP_LINK -> TopLevelDestination.SCANNER
    else -> null
}

fun NavDestination?.topLevelDestination(): TopLevelDestination? =
    TopLevelDestination.entries.firstOrNull { this?.hasRoute(it.routeClass) == true }

/** Bottom-bar navigation: one copy per tab, each tab keeps its own back stack. */
fun NavController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
