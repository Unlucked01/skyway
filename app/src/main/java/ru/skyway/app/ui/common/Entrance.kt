package ru.skyway.app.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import ru.skyway.app.ui.theme.EmphasizedEasing
import ru.skyway.app.ui.theme.MotionDurations

/**
 * One clock per screen for the staggered "fade up" entrance of its items.
 * Plays once per destination: returning with Back does not replay it.
 */
@Stable
class EntranceClock internal constructor(private val millis: () -> Float) {
    internal fun progress(index: Int): Float {
        val local = (millis() - index.coerceAtMost(MAX_STAGGERED) * STEP_MILLIS) / MotionDurations.ENTRANCE
        return EmphasizedEasing.transform(local.coerceIn(0f, 1f))
    }

    internal companion object {
        const val STEP_MILLIS = 45f
        const val MAX_STAGGERED = 12
        val TOTAL_MILLIS = MotionDurations.ENTRANCE + MAX_STAGGERED * STEP_MILLIS
    }
}

@Composable
fun rememberEntranceClock(): EntranceClock {
    // Static previews never run effects: show the final frame there.
    val inspection = LocalInspectionMode.current
    var finished by rememberSaveable { mutableStateOf(inspection) }
    val time = remember { Animatable(if (finished) EntranceClock.TOTAL_MILLIS else 0f) }
    LaunchedEffect(Unit) {
        if (!finished) {
            time.animateTo(EntranceClock.TOTAL_MILLIS, tween(EntranceClock.TOTAL_MILLIS.toInt(), easing = LinearEasing))
            finished = true
        }
    }
    return remember(time) { EntranceClock { time.value } }
}

/** Fade-up of the [index]-th item; reads the clock only in the draw phase (no recomposition). */
fun Modifier.entrance(clock: EntranceClock?, index: Int): Modifier =
    if (clock == null) {
        this
    } else {
        graphicsLayer {
            val p = clock.progress(index)
            alpha = p
            translationY = (1f - p) * 12.dp.toPx()
        }
    }
