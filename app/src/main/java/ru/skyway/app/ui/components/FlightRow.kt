package ru.skyway.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.skyway.app.model.Flight
import ru.skyway.app.model.airlineCode
import ru.skyway.app.model.clockTime
import ru.skyway.app.model.durationLabel
import ru.skyway.app.model.priceLabel
import ru.skyway.app.ui.common.SharedKeys
import ru.skyway.app.ui.common.sharedText
import ru.skyway.app.ui.preview.PreviewData
import ru.skyway.app.ui.theme.EmphasizedEasing
import ru.skyway.app.ui.theme.SkyWayTheme

/**
 * Quiet results row (mockup "Выдача"): avatar, times, "Авиакомпания · в пути", price, heart.
 * Price and times are shared elements with the flight details screen.
 */
@Composable
fun FlightRow(
    flight: Flight,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    isBest: Boolean = false,
    subtitle: String = "${flight.airline} · ${flight.durationLabel()}",
) {
    Column(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AirlineAvatar(flight)
            Column(Modifier.weight(1f)) {
                Row {
                    val timeStyle = MaterialTheme.typography.bodyLarge.merge(TabularNums)
                    Text(
                        clockTime(flight.departureUtc, flight.origin.timezone),
                        modifier = Modifier.sharedText(SharedKeys.departure(flight.flightId)),
                        style = timeStyle,
                    )
                    Text(" – ", style = timeStyle)
                    Text(
                        clockTime(flight.arrivalUtc, flight.destination.timezone),
                        modifier = Modifier.sharedText(SharedKeys.arrival(flight.flightId)),
                        style = timeStyle,
                    )
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    flight.priceLabel(),
                    modifier = Modifier.sharedText(SharedKeys.price(flight.flightId)),
                    style = MaterialTheme.typography.bodyLarge.merge(TabularNums),
                    fontWeight = FontWeight.Medium,
                    color = if (isBest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                if (isBest) {
                    Pill(
                        "лучшая",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        height = 20.dp,
                        leadingIcon = Icons.Filled.Star,
                    )
                }
            }
            FavoriteButton(isFavorite = isFavorite, onToggle = onToggleFavorite, modifier = Modifier.width(40.dp))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
    }
}

/** Tonal initials of the airline; the colour alternates by airline so neighbours differ. */
@Composable
fun AirlineAvatar(flight: Flight, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val tertiary = Math.floorMod(flight.airline.hashCode(), 2) == 1
    Box(
        modifier = modifier
            .size(40.dp)
            .background(if (tertiary) colors.tertiaryContainer else colors.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            flight.airlineCode(),
            color = if (tertiary) colors.onTertiaryContainer else colors.onPrimaryContainer,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** Heart with a haptic tick and a small "pop" when it becomes filled. */
@Composable
fun FavoriteButton(isFavorite: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val scale = remember { Animatable(1f) }
    // Starts equal to the current value: no pop for the state the screen opened with.
    var wasFavorite by remember { mutableStateOf(isFavorite) }
    LaunchedEffect(isFavorite) {
        if (isFavorite && !wasFavorite) {
            scale.animateTo(1.3f, tween(200, easing = EmphasizedEasing))
            scale.animateTo(1f, tween(300, easing = EmphasizedEasing))
        }
        wasFavorite = isFavorite
    }
    IconButton(
        onClick = {
            haptics.performHapticFeedback(if (isFavorite) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
            onToggle()
        },
        modifier = modifier,
    ) {
        Icon(
            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = if (isFavorite) "Убрать из избранного" else "В избранное",
            tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FlightRowPreview() {
    SkyWayTheme {
        Column {
            FlightRow(PreviewData.flight, isFavorite = false, isBest = true, onClick = {}, onToggleFavorite = {})
            FlightRow(PreviewData.otherFlight, isFavorite = true, onClick = {}, onToggleFavorite = {})
        }
    }
}
