package ru.skyway.app.ui.trip

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AirlineSeatReclineNormal
import androidx.compose.material.icons.outlined.CurrencyRuble
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TrendingDown
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.model.IMPORT_SOURCE_QR
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.dayMonth
import ru.skyway.app.model.daysUntilLabel
import ru.skyway.app.model.departureDayLabel
import ru.skyway.app.model.durationLabel
import ru.skyway.app.model.localDate
import ru.skyway.app.model.routeLabel
import ru.skyway.app.model.rubles
import ru.skyway.app.model.timesLabel
import ru.skyway.app.sharing.SystemIntents
import ru.skyway.app.ui.common.ObserveAsEvents
import ru.skyway.app.ui.common.SharedKeys
import ru.skyway.app.ui.common.entrance
import ru.skyway.app.ui.common.rememberEntranceClock
import ru.skyway.app.ui.common.sharedContainer
import ru.skyway.app.ui.common.sharedText
import ru.skyway.app.ui.components.InfoRow
import ru.skyway.app.ui.components.InfoValue
import ru.skyway.app.ui.components.LoadingContent
import ru.skyway.app.ui.components.MessageContent
import ru.skyway.app.ui.components.Pill
import ru.skyway.app.ui.components.SkyWayTopBar
import ru.skyway.app.ui.components.TabularNums
import ru.skyway.app.ui.flight.aircraftLabel
import ru.skyway.app.ui.preview.PreviewData
import ru.skyway.app.ui.theme.EmphasizedEasing
import ru.skyway.app.ui.theme.SkyWayTheme
import java.time.ZoneId

@Composable
fun TripDetailsRoute(
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: TripDetailsViewModel = viewModel(factory = TripDetailsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Activity Result API: the user picks where the PNG goes (Storage Access Framework).
    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        viewModel.onEvent(TripDetailsEvent.ImageDestinationChosen(uri))
    }
    MaxScreenBrightness()
    ObserveAsEvents(viewModel.effects) { effect ->
        when (effect) {
            is TripDetailsEffect.ShareImage ->
                if (!SystemIntents.shareImage(context, effect.uri)) onShowMessage("Нет приложения, чтобы поделиться")
            is TripDetailsEffect.PickImageDestination -> createDocument.launch(effect.suggestedName)
            is TripDetailsEffect.OpenCalendar ->
                if (!SystemIntents.addToCalendar(context, effect.flight)) onShowMessage("Не найдено приложение календаря")
            is TripDetailsEffect.ShowMessage -> onShowMessage(effect.text)
            TripDetailsEffect.NavigateBack -> onNavigateBack()
        }
    }
    TripDetailsScreen(state = state, onEvent = viewModel::onEvent)
}

/** A boarding-gate scanner reads the QR more reliably at full brightness; restored on leave. */
@Composable
private fun MaxScreenBrightness() {
    val context = LocalContext.current
    DisposableEffect(context) {
        val window = context.findActivity()?.window
        val previous = window?.attributes?.screenBrightness
        window?.attributes = window.attributes.apply { screenBrightness = 1f }
        onDispose {
            if (window != null && previous != null) {
                window.attributes = window.attributes.apply { screenBrightness = previous }
            }
        }
    }
}

@Composable
fun TripDetailsScreen(state: TripDetailsUiState, onEvent: (TripDetailsEvent) -> Unit, modifier: Modifier = Modifier) {
    val content = state as? TripDetailsUiState.Content
    Scaffold(
        modifier = modifier,
        topBar = {
            SkyWayTopBar(
                title = {
                    content?.let {
                        Text(
                            it.trip.flight.routeLabel(),
                            modifier = Modifier.sharedText(SharedKeys.tripRoute(it.trip.tripId)),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                onNavigateBack = { onEvent(TripDetailsEvent.BackClicked) },
                actions = {
                    content?.daysUntil?.let {
                        Pill(
                            daysUntilLabel(it),
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                    }
                },
            )
        },
    ) { padding ->
        when (state) {
            TripDetailsUiState.Loading -> LoadingContent(Modifier.padding(padding))
            TripDetailsUiState.NotFound -> MessageContent("Поездка не найдена. Возможно, она удалена.", Modifier.padding(padding))
            is TripDetailsUiState.Content -> TripDetailsContent(state, onEvent, Modifier.padding(padding))
        }
    }
}

@Composable
private fun TripDetailsContent(state: TripDetailsUiState.Content, onEvent: (TripDetailsEvent) -> Unit, modifier: Modifier) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val entrance = rememberEntranceClock()
    val trip = state.trip
    val flight = trip.flight
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        QrCard(state, Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp).entrance(entrance, 0))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)
                .entrance(entrance, 3),
        ) {
            val enabled = !state.isExporting
            QrAction(Icons.Outlined.Share, "Поделиться", colors.primary, colors.onPrimary, enabled, Modifier.weight(1f)) {
                onEvent(TripDetailsEvent.Share)
            }
            QrAction(Icons.Outlined.Download, "Сохранить PNG", colors.secondaryContainer, colors.onSecondaryContainer, enabled, Modifier.weight(1f)) {
                onEvent(TripDetailsEvent.SaveImage)
            }
            QrAction(Icons.Outlined.EditCalendar, "В календарь", colors.tertiaryContainer, colors.onTertiaryContainer, true, Modifier.weight(1f)) {
                onEvent(TripDetailsEvent.AddToCalendar)
            }
        }
        Column(Modifier.padding(top = 12.dp).entrance(entrance, 4)) {
            HorizontalDivider(color = colors.surfaceContainerHigh)
            InfoRow(Icons.Outlined.CurrencyRuble, "Цена при сохранении") { InfoValue(rubles(flight.priceMinor)) }
            state.latestPrice?.let { latest ->
                val change = state.priceChangeMinor ?: 0
                InfoRow(if (change > 0) Icons.Outlined.TrendingUp else Icons.Outlined.TrendingDown, "В последнем поиске") {
                    InfoValue(rubles(latest.priceMinor))
                    if (change != 0L) {
                        Pill(
                            if (change > 0) "+${rubles(change)}" else "−${rubles(-change)}",
                            colors.secondaryContainer,
                            colors.onSecondaryContainer,
                            height = 20.dp,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
            flight.aircraftLabel()?.let { InfoRow(Icons.Outlined.AirlineSeatReclineNormal, "Самолёт") { InfoValue(it) } }
            InfoRow(Icons.Outlined.Info, "Статус") {
                InfoValue(if (state.isImported) "Из QR, не сверялась с источником" else "План, билет не куплен")
            }
            InfoRow(Icons.Outlined.Add, "Добавлена") { InfoValue("${createdLabel(trip)} · ${if (state.isImported) "из QR" else "из поиска"}") }
        }
        TextButton(
            onClick = { confirmDelete = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .height(48.dp),
        ) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Удалить поездку", color = colors.error, fontSize = 15.sp)
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить поездку?") },
            text = { Text("Удалится только запись на этом устройстве. Напоминания о вылете отменятся.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onEvent(TripDetailsEvent.DeleteConfirmed)
                    },
                ) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } },
        )
    }
}

/** Big QR on primaryContainer; this card is the shared container of the Trips hero card. */
@Composable
private fun QrCard(state: TripDetailsUiState.Content, modifier: Modifier = Modifier) {
    val flight = state.trip.flight
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .sharedContainer(SharedKeys.tripCard(state.trip.tripId), shape)
            .background(colors.primaryContainer, shape)
            .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        QrImage(state.qr)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "${flight.departureDayLabel()} · ${flight.timesLabel()}",
                style = TabularNums,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onPrimaryContainer,
            )
            Text(
                "${flight.origin.iata} → ${flight.destination.iata} · ${flight.airline} ${flight.flightNumber} · " +
                    durationLabel(flight.durationMinutes),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = colors.onPrimaryContainer.copy(alpha = 0.8f),
            )
        }
    }
}

/** White plate with the code; it scales in once the bitmap is ready (mockup keyframes "reveal"). */
@Composable
private fun QrImage(qr: ImageBitmap?) {
    val inspection = LocalInspectionMode.current
    val reveal = remember { Animatable(if (inspection) 1f else 0f) }
    LaunchedEffect(qr != null) {
        if (qr != null) {
            delay(200)
            reveal.animateTo(1f, tween(550, easing = EmphasizedEasing))
        }
    }
    val plate = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .graphicsLayer {
                alpha = if (qr == null) 1f else reveal.value
                val scale = if (qr == null) 1f else 0.92f + 0.08f * reveal.value
                scaleX = scale
                scaleY = scale
            }
            .shadow(4.dp, plate)
            .background(Color.White, plate)
            .padding(14.dp)
            .size(200.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (qr != null) {
            // The code is pure black/white modules on white, in both themes.
            Image(
                bitmap = qr,
                contentDescription = "QR плана поездки SkyWay",
                modifier = Modifier.fillMaxSize(),
                filterQuality = FilterQuality.None,
            )
        } else {
            CircularProgressIndicator(color = Color(0xFF415F91))
        }
    }
}

/** 56 dp tonal square whose corners round fully while pressed. */
@Composable
private fun QrAction(
    icon: ImageVector,
    label: String,
    container: Color,
    content: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 28.dp else 16.dp, tween(250, easing = EmphasizedEasing), label = "corner")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(corner),
            color = container,
            contentColor = content,
            interactionSource = interaction,
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null) }
        }
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

private fun createdLabel(trip: SavedTrip): String =
    localDate(trip.createdAt, ZoneId.systemDefault().id)?.let(::dayMonth) ?: trip.createdAt

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private val previewContent = TripDetailsUiState.Content(
    trip = PreviewData.trip,
    qr = null,
    latestPrice = CachedPrice(priceMinor = 1_179_500, fetchedAt = "2026-11-06T08:00:00Z"),
    daysUntil = 14,
)

@Preview(name = "Поездка — светлая", showBackground = true, heightDp = 844, widthDp = 390)
@Composable
private fun TripDetailsPreview() {
    SkyWayTheme(themeMode = ThemeMode.LIGHT) {
        TripDetailsScreen(previewContent, onEvent = {})
    }
}

@Preview(name = "Поездка — тёмная", showBackground = true, heightDp = 844, widthDp = 390)
@Composable
private fun TripDetailsDarkPreview() {
    SkyWayTheme(themeMode = ThemeMode.DARK) {
        TripDetailsScreen(previewContent, onEvent = {})
    }
}

@Preview(name = "Поездка из QR, экспорт", showBackground = true)
@Composable
private fun TripDetailsImportedPreview() {
    SkyWayTheme {
        TripDetailsScreen(
            TripDetailsUiState.Content(PreviewData.trip.copy(importSource = IMPORT_SOURCE_QR), qr = null, isExporting = true, daysUntil = 0),
            onEvent = {},
        )
    }
}
