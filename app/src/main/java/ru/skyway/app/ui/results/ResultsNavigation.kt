package ru.skyway.app.ui.results

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.ui.navigation.Results

private const val DATE_SWITCH_MS = 260

fun NavGraphBuilder.resultsScreen(
    onOpenFlight: (String) -> Unit,
    onOpenDate: (SearchQuery) -> Unit,
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    composable<Results>(
        enterTransition = { dateSlideEnter() },
        exitTransition = { dateSlideExit() },
    ) {
        ResultsRoute(
            onOpenFlight = onOpenFlight,
            onOpenDate = onOpenDate,
            onNavigateBack = onNavigateBack,
            onShowMessage = onShowMessage,
            onRequestNotificationPermission = onRequestNotificationPermission,
        )
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.dateDirection(): Int? {
    val from = runCatching { initialState.toRoute<Results>().date }.getOrNull() ?: return null
    val to = runCatching { targetState.toRoute<Results>().date }.getOrNull() ?: return null
    return when {
        to > from -> 1
        to < from -> -1
        else -> null
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.dateSlideEnter(): EnterTransition {
    val dir = dateDirection() ?: return fadeIn(tween(200))
    return slideInHorizontally(tween(DATE_SWITCH_MS)) { width -> dir * width / 3 } + fadeIn(tween(DATE_SWITCH_MS))
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.dateSlideExit(): ExitTransition {
    val dir = dateDirection() ?: return fadeOut(tween(200))
    return slideOutHorizontally(tween(DATE_SWITCH_MS)) { width -> -dir * width / 3 } + fadeOut(tween(DATE_SWITCH_MS))
}
