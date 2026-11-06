package ru.skyway.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.skyway.app.model.Flight
import ru.skyway.app.model.clockTime
import ru.skyway.app.model.durationLabel
import ru.skyway.app.model.shortCity
import ru.skyway.app.model.shortMonth
import ru.skyway.app.ui.preview.PreviewData
import ru.skyway.app.ui.theme.EmphasizedEasing
import ru.skyway.app.ui.theme.MotionDurations
import ru.skyway.app.ui.theme.SkyWayTheme
import java.time.LocalDate

/** Day + month tile of trip rows ("12 / дек"). */
@Composable
fun DateTile(date: LocalDate?, containerColor: Color, contentColor: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .size(width = 48.dp, height = 52.dp)
            .background(containerColor, RoundedCornerShape(14.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            date?.dayOfMonth?.toString() ?: "—",
            color = contentColor,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Medium,
        )
        if (date != null) Text(shortMonth(date), color = contentColor, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

/** "из QR" tag for imported trips. */
@Composable
fun QrTag(modifier: Modifier = Modifier) {
    Pill(
        "из QR",
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        height = 18.dp,
        leadingIcon = Icons.Outlined.QrCode2,
        modifier = modifier,
    )
}

/**
 * Departure — line — arrival in one row (Trips hero card and the scanner sheet).
 * The line draws itself in from the left once, like the mockups' `grow` keyframes.
 */
@Composable
fun HorizontalFlightTimeline(
    flight: Flight,
    contentColor: Color,
    modifier: Modifier = Modifier,
    timeSize: TextUnit = 26.sp,
    lineDelayMillis: Long = 250,
) {
    val inspection = LocalInspectionMode.current
    val line = remember { Animatable(if (inspection) 1f else 0f) }
    LaunchedEffect(Unit) {
        delay(lineDelayMillis)
        line.animateTo(1f, tween(MotionDurations.LONG, easing = EmphasizedEasing))
    }
    val timeStyle = MaterialTheme.typography.headlineSmall.merge(TabularNums)
        .copy(fontSize = timeSize, lineHeight = timeSize * 1.25f, fontWeight = FontWeight.Medium)
    val placeStyle = MaterialTheme.typography.bodyMedium
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text(clockTime(flight.departureUtc, flight.origin.timezone), style = timeStyle, color = contentColor)
            Text("${flight.origin.iata} · ${flight.origin.shortCity}", style = placeStyle, color = contentColor.copy(alpha = 0.8f))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp, end = 12.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                durationLabel(flight.durationMinutes),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal),
                color = contentColor.copy(alpha = 0.8f),
            )
            Row(Modifier.fillMaxWidth().height(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).border(2.dp, contentColor, CircleShape))
                Box(
                    Modifier
                        .weight(1f)
                        .height(2.dp)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            scaleX = line.value
                        }
                        .background(contentColor.copy(alpha = 0.5f)),
                )
                Box(Modifier.size(8.dp).background(contentColor, CircleShape))
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(clockTime(flight.arrivalUtc, flight.destination.timezone), style = timeStyle, color = contentColor)
            Text(
                "${flight.destination.iata} · ${flight.destination.shortCity}",
                style = placeStyle,
                color = contentColor.copy(alpha = 0.8f),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TripVisualsPreview() {
    SkyWayTheme {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                DateTile(
                    LocalDate.of(2026, 12, 12),
                    MaterialTheme.colorScheme.tertiaryContainer,
                    MaterialTheme.colorScheme.onTertiaryContainer,
                )
                QrTag()
            }
            Box(Modifier.background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(24.dp)).padding(20.dp)) {
                HorizontalFlightTimeline(PreviewData.flight, MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}
