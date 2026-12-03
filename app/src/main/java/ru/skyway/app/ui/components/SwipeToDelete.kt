package ru.skyway.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

/**
 * End-to-start swipe reveals "Удалить" on errorContainer. The row only reports the intent;
 * the ViewModel deletes from Room and offers Undo, so the list follows the database.
 */
@Composable
fun SwipeToDeleteBox(
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState(positionalThreshold = { distance -> distance * 0.4f })
    val currentOnDelete by rememberUpdatedState(onDelete)
    LaunchedEffect(state.currentValue) {
        if (state.currentValue == SwipeToDismissBoxValue.EndToStart) currentOnDelete()
    }
    SwipeToDismissBox(
        state = state,
        modifier = modifier.clip(shape),
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            val progress = if (state.targetValue == SwipeToDismissBoxValue.EndToStart) state.progress else 0f
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(end = 28.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    modifier = Modifier.graphicsLayer {
                        val scale = lerp(0.6f, 1f, progress.coerceIn(0f, 1f))
                        scaleX = scale
                        scaleY = scale
                        alpha = lerp(0.4f, 1f, progress.coerceIn(0f, 1f))
                    },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                    Text(
                        "Удалить",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        },
    ) {
        Box(Modifier.background(MaterialTheme.colorScheme.surface)) { content() }
    }
}

/**
 * Bidirectional snap-back swipe actions on a flight row (slot API):
 * - Start-to-end (right) → toggle in "Мои поездки" (add or remove)
 * - End-to-start (left) → toggle "Избранное"
 */
@Composable
fun SwipeFlightActionsBox(
    isFavorite: Boolean,
    isInTrips: Boolean = false,
    onToggleTrip: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val currentToggleTrip by rememberUpdatedState(onToggleTrip)
    val currentToggleFavorite by rememberUpdatedState(onToggleFavorite)
    val currentFavorite by rememberUpdatedState(isFavorite)
    val currentInTrips by rememberUpdatedState(isInTrips)
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptics.performHapticFeedback(
                        if (currentInTrips) HapticFeedbackType.ToggleOff else HapticFeedbackType.Confirm,
                    )
                    currentToggleTrip()
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    haptics.performHapticFeedback(
                        if (currentFavorite) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
                    )
                    currentToggleFavorite()
                }
                SwipeToDismissBoxValue.Settled -> Unit
            }
            // Snap back instead of removing the row from search results.
            false
        },
        positionalThreshold = { distance -> distance * 0.35f },
    )
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        backgroundContent = {
            val colors = MaterialTheme.colorScheme
            when (state.dismissDirection) {
                SwipeToDismissBoxValue.StartToEnd -> Box(
                    Modifier
                        .fillMaxSize()
                        .background(if (isInTrips) colors.errorContainer else colors.primaryContainer)
                        .padding(start = 24.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val contentColor = if (isInTrips) colors.onErrorContainer else colors.onPrimaryContainer
                        Icon(
                            if (isInTrips) Icons.Outlined.DeleteOutline else Icons.Outlined.Luggage,
                            contentDescription = null,
                            tint = contentColor,
                        )
                        Text(
                            if (isInTrips) "Убрать из поездок" else "В поездки",
                            color = contentColor,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                SwipeToDismissBoxValue.EndToStart -> Box(
                    Modifier
                        .fillMaxSize()
                        .background(colors.tertiaryContainer)
                        .padding(end = 24.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (isFavorite) Icons.Outlined.FavoriteBorder else Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = colors.onTertiaryContainer,
                        )
                        Text(
                            if (isFavorite) "Убрать" else "В избранное",
                            color = colors.onTertiaryContainer,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                SwipeToDismissBoxValue.Settled -> Box(Modifier.fillMaxSize())
            }
        },
    ) {
        Box(Modifier.background(MaterialTheme.colorScheme.surface)) { content() }
    }
}
