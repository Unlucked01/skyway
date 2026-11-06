package ru.skyway.app.ui.navigation

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import ru.skyway.app.ui.common.LocalSharedTransitionScope
import ru.skyway.app.ui.favorites.favoritesScreen
import ru.skyway.app.ui.flight.flightDetailsScreen
import ru.skyway.app.ui.results.resultsScreen
import ru.skyway.app.ui.scanner.scannerScreen
import ru.skyway.app.ui.search.searchScreen
import ru.skyway.app.ui.settings.settingsScreen
import ru.skyway.app.ui.theme.EmphasizedEasing
import ru.skyway.app.ui.theme.MotionDurations
import ru.skyway.app.ui.trip.tripDetailsScreen
import ru.skyway.app.ui.trips.tripsScreen

/** App-level side channels the screens may use; implemented once in SkyWayApp. */
class AppActions(
    val showMessage: (String) -> Unit,
    val showUndo: (message: String, onUndo: () -> Unit) -> Unit,
    val requestNotificationPermission: () -> Unit,
)

/**
 * Wires feature graphs together; each feature declares its own destinations.
 * SharedTransitionLayout lets rows morph into details; the pop transition is what
 * predictive back scrubs while the user drags.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SkyWayNavHost(
    navController: NavHostController,
    actions: AppActions,
    modifier: Modifier = Modifier,
) {
    val openFlight: (String) -> Unit = { id -> navController.navigate(FlightDetails(id)) }
    val openTrip: (String) -> Unit = { id -> navController.navigate(TripDetails(id)) { launchSingleTop = true } }
    val back: () -> Unit = { navController.navigateUp() }

    SharedTransitionLayout(modifier) {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            NavHost(
                navController = navController,
                startDestination = Search,
                enterTransition = {
                    fadeIn(tween(MotionDurations.MEDIUM, easing = EmphasizedEasing)) +
                        scaleIn(tween(MotionDurations.MEDIUM, easing = EmphasizedEasing), initialScale = 0.96f)
                },
                exitTransition = { fadeOut(tween(MotionDurations.SHORT)) },
                popEnterTransition = { fadeIn(tween(MotionDurations.MEDIUM, easing = EmphasizedEasing)) },
                popExitTransition = {
                    fadeOut(tween(MotionDurations.SHORT)) +
                        scaleOut(tween(MotionDurations.MEDIUM, easing = EmphasizedEasing), targetScale = 0.9f)
                },
            ) {
                searchScreen(
                    onNavigateToResults = { query -> navController.navigate(Results(query)) },
                    onOpenTrip = openTrip,
                    onOpenSettings = { navController.navigate(Settings) { launchSingleTop = true } },
                )
                resultsScreen(
                    onOpenFlight = openFlight,
                    // Switching dates replaces the current results instead of stacking them.
                    onOpenDate = { query ->
                        navController.navigate(Results(query)) {
                            popUpTo<Results> { inclusive = true }
                        }
                    },
                    onNavigateBack = back,
                    onShowMessage = actions.showMessage,
                )
                flightDetailsScreen(
                    onOpenTrip = openTrip,
                    onNavigateBack = back,
                    onShowMessage = actions.showMessage,
                    onRequestNotificationPermission = actions.requestNotificationPermission,
                )
                favoritesScreen(
                    onOpenFlight = openFlight,
                    onOpenSearch = { navController.navigateToTopLevel(TopLevelDestination.SEARCH) },
                    onShowMessage = actions.showMessage,
                    onShowUndo = actions.showUndo,
                )
                tripsScreen(
                    onOpenTrip = openTrip,
                    onOpenSearch = { navController.navigateToTopLevel(TopLevelDestination.SEARCH) },
                    onOpenScanner = { navController.navigateToTopLevel(TopLevelDestination.SCANNER) },
                    onShowMessage = actions.showMessage,
                    onShowUndo = actions.showUndo,
                )
                tripDetailsScreen(onNavigateBack = back, onShowMessage = actions.showMessage)
                scannerScreen(
                    onOpenTrip = openTrip,
                    onShowMessage = actions.showMessage,
                    onRequestNotificationPermission = actions.requestNotificationPermission,
                )
                settingsScreen(onNavigateBack = back, onShowMessage = actions.showMessage)
            }
        }
    }
}
