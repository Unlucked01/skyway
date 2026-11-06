package ru.skyway.app.ui.common

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.OverlayClip
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.ScaleToBounds
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale

/** Set by SkyWayNavHost; null in previews, where shared transitions simply do nothing. */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/** The AnimatedContentScope of the current NavHost destination. */
val LocalNavAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Keys shared between a list row and the details screen it opens. */
object SharedKeys {
    fun price(flightId: String) = "flight-price-$flightId"
    fun departure(flightId: String) = "flight-departure-$flightId"
    fun arrival(flightId: String) = "flight-arrival-$flightId"
    fun tripCard(tripId: String) = "trip-card-$tripId"
    fun tripRoute(tripId: String) = "trip-route-$tripId"
}

/** Text that flies between screens; it is scaled, not re-laid out, so font size may differ. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedText(key: String): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavAnimatedVisibilityScope.current ?: return this
    return with(shared) {
        this@sharedText.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = visibility,
            enter = fadeIn(),
            exit = fadeOut(),
            resizeMode = ScaleToBounds(ContentScale.FillHeight, Alignment.CenterStart),
        )
    }
}

/** A container (card) that morphs into another container with the same key. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedContainer(key: String, shape: Shape): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalNavAnimatedVisibilityScope.current ?: return this
    return with(shared) {
        this@sharedContainer.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = visibility,
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}
