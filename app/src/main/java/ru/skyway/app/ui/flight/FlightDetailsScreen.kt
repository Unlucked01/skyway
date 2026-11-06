package ru.skyway.app.ui.flight

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AirlineSeatReclineNormal
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.model.Flight
import ru.skyway.app.model.clockTime
import ru.skyway.app.model.departureDayLabel
import ru.skyway.app.model.deviceLocalTime
import ru.skyway.app.model.durationLabel
import ru.skyway.app.model.localDate
import ru.skyway.app.model.priceLabel
import ru.skyway.app.model.shortCity
import ru.skyway.app.model.weekdayDayMonth
import ru.skyway.app.sharing.SystemIntents
import ru.skyway.app.ui.common.ObserveAsEvents
import ru.skyway.app.ui.common.SharedKeys
import ru.skyway.app.ui.common.entrance
import ru.skyway.app.ui.common.rememberEntranceClock
import ru.skyway.app.ui.common.sharedText
import ru.skyway.app.ui.components.FavoriteButton
import ru.skyway.app.ui.components.InfoRow
import ru.skyway.app.ui.components.InfoValue
import ru.skyway.app.ui.components.LoadingContent
import ru.skyway.app.ui.components.MessageContent
import ru.skyway.app.ui.components.Pill
import ru.skyway.app.ui.components.SkyWayTopBar
import ru.skyway.app.ui.components.TabularNums
import ru.skyway.app.ui.preview.PreviewData
import ru.skyway.app.ui.theme.EmphasizedEasing
import ru.skyway.app.ui.theme.MotionDurations
import ru.skyway.app.ui.theme.SkyWayTheme

@Composable
fun FlightDetailsRoute(
    onOpenTrip: (String) -> Unit,
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    viewModel: FlightDetailsViewModel = viewModel(factory = FlightDetailsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    ObserveAsEvents(viewModel.effects) { effect ->
        when (effect) {
            is FlightDetailsEffect.OpenTrip -> onOpenTrip(effect.tripId)
            is FlightDetailsEffect.ShowMessage -> onShowMessage(effect.text)
            is FlightDetailsEffect.OpenCalendar ->
                if (!SystemIntents.addToCalendar(context, effect.flight)) {
                    onShowMessage("Не найдено приложение календаря")
                }
            FlightDetailsEffect.RequestNotificationPermission -> onRequestNotificationPermission()
            FlightDetailsEffect.NavigateBack -> onNavigateBack()
        }
    }
    FlightDetailsScreen(state = state, onEvent = viewModel::onEvent)
}

@Composable
fun FlightDetailsScreen(state: FlightDetailsUiState, onEvent: (FlightDetailsEvent) -> Unit, modifier: Modifier = Modifier) {
    val content = state as? FlightDetailsUiState.Content
    Scaffold(
        modifier = modifier,
        topBar = {
            SkyWayTopBar(
                title = { Text(content?.flight?.flightNumber.orEmpty()) },
                onNavigateBack = { onEvent(FlightDetailsEvent.BackClicked) },
                actions = {
                    if (content != null) {
                        FavoriteButton(content.isFavorite, onToggle = { onEvent(FlightDetailsEvent.ToggleFavorite) })
                    }
                },
            )
        },
        bottomBar = { if (content != null) SaveActions(content.flight, onEvent) },
    ) { padding ->
        when (state) {
            FlightDetailsUiState.Loading -> LoadingContent(Modifier.padding(padding))
            FlightDetailsUiState.NotFound ->
                MessageContent("Рейс не найден в сохранённых данных. Вернитесь к поиску.", Modifier.padding(padding))
            is FlightDetailsUiState.Content -> FlightDetailsContent(state.flight, Modifier.padding(padding))
        }
    }
    content?.pendingSave?.let { pending ->
        SaveTripDialog(
            flight = pending,
            isSaving = content.isSaving,
            onConfirm = { onEvent(FlightDetailsEvent.ConfirmSave) },
            onDismiss = { onEvent(FlightDetailsEvent.DismissSave) },
        )
    }
}

@Composable
private fun FlightDetailsContent(flight: Flight, modifier: Modifier) {
    val entrance = rememberEntranceClock()
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            PriceHero(flight, Modifier.entrance(entrance, 0))
            VerticalTimeline(flight, Modifier.entrance(entrance, 1))
        }
        Column(Modifier.entrance(entrance, 2)) {
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
            InfoRow(Icons.Outlined.Flight, "Авиакомпания") { InfoValue(flight.airline) }
            flight.aircraftLabel()?.let { InfoRow(Icons.Outlined.AirlineSeatReclineNormal, "Самолёт") { InfoValue(it) } }
            InfoRow(Icons.Outlined.Luggage, "Багаж") { InfoValue(flight.baggage ?: "Нет данных") }
            flight.carbonEmissions?.let { carbon ->
                carbon.kilogramsLabel()?.let { kilograms ->
                    InfoRow(Icons.Outlined.Eco, "CO₂") {
                        InfoValue(kilograms)
                        carbon.differenceLabel()?.let {
                            Pill(
                                it,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                height = 20.dp,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                }
            }
            val amenities = amenityChips(flight.amenities)
            if (amenities.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    amenities.forEach { AmenityChipView(it) }
                }
            }
        }
    }
}

/** Price on primaryContainer; the price text is a shared element with the results row. */
@Composable
private fun PriceHero(flight: Flight, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                flight.priceLabel(),
                modifier = Modifier.sharedText(SharedKeys.price(flight.flightId)),
                style = TabularNums,
                fontSize = 34.sp,
                lineHeight = 42.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onPrimaryContainer,
            )
            Text(
                "Цена на ${deviceLocalTime(flight.providerObservedAt ?: flight.fetchedAt, "HH:mm")} · может измениться",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = colors.onPrimaryContainer.copy(alpha = 0.8f),
            )
        }
        Pill("прямой", colors.tertiaryContainer, colors.onTertiaryContainer)
    }
}

/** Departure → arrival; the line draws in and the arrival dot pulses (mockup keyframes grow/ping). */
@Composable
private fun VerticalTimeline(flight: Flight, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val inspection = LocalInspectionMode.current
    val line = remember { Animatable(if (inspection) 1f else 0f) }
    LaunchedEffect(Unit) {
        delay(250)
        line.animateTo(1f, tween(MotionDurations.LONG, easing = EmphasizedEasing))
    }
    val ping by rememberInfiniteTransition(label = "ping").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_600, easing = LinearEasing), RepeatMode.Restart, StartOffset(800)),
        label = "pingProgress",
    )
    Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(
            modifier = Modifier
                .width(16.dp)
                .fillMaxHeight()
                .padding(top = 8.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(12.dp).border(2.dp, colors.primary, CircleShape))
            Box(
                Modifier
                    .padding(vertical = 4.dp)
                    .width(2.dp)
                    .weight(1f)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        scaleY = line.value
                    }
                    .background(Brush.verticalGradient(listOf(colors.primary, colors.tertiary)), RoundedCornerShape(1.dp)),
            )
            Box(
                Modifier
                    .size(12.dp)
                    .drawBehind {
                        if (!inspection) {
                            drawCircle(
                                color = colors.primary.copy(alpha = 1f - ping),
                                radius = size.minDimension / 2 + 8.dp.toPx() * ping,
                            )
                        }
                    }
                    .background(colors.tertiary, CircleShape),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TimelineStop(
                time = clockTime(flight.departureUtc, flight.origin.timezone),
                timeKey = SharedKeys.departure(flight.flightId),
                iata = flight.origin.iata,
                place = "${flight.origin.shortCity} · ${flight.departureDayLabel()}",
            )
            Text(
                "В пути ${durationLabel(flight.durationMinutes)} · прямой",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = colors.onSurfaceVariant,
            )
            val arrivalDay = localDate(flight.arrivalUtc, flight.destination.timezone)?.let(::weekdayDayMonth).orEmpty()
            TimelineStop(
                time = clockTime(flight.arrivalUtc, flight.destination.timezone),
                timeKey = SharedKeys.arrival(flight.flightId),
                iata = flight.destination.iata,
                place = "${flight.destination.shortCity} · $arrivalDay",
            )
        }
    }
}

@Composable
private fun TimelineStop(time: String, timeKey: String, iata: String, place: String) {
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(time, modifier = Modifier.sharedText(timeKey), style = TabularNums, fontSize = 22.sp, lineHeight = 28.sp)
            Text(
                " $iata",
                fontSize = 16.sp,
                lineHeight = 26.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(place, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AmenityChipView(chip: AmenityChip) {
    val icon: ImageVector = when (chip.kind) {
        AmenityKind.WIFI -> Icons.Outlined.Wifi
        AmenityKind.POWER -> Icons.Outlined.Power
        AmenityKind.VIDEO -> Icons.Outlined.OndemandVideo
        AmenityKind.OTHER -> Icons.Outlined.CheckCircle
    }
    Row(
        modifier = Modifier
            .height(32.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(chip.label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun SaveActions(flight: Flight, onEvent: (FlightDetailsEvent) -> Unit) {
    Column(
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            flight.sourceCaption(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = { onEvent(FlightDetailsEvent.SaveClicked) },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            Icon(Icons.Outlined.WorkOutline, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Сохранить в поездки", fontSize = 15.sp)
        }
        OutlinedButton(
            onClick = { onEvent(FlightDetailsEvent.AddToCalendar) },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Icon(Icons.Outlined.EditCalendar, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Добавить в календарь", fontSize = 15.sp)
        }
    }
}

@Composable
private fun SaveTripDialog(flight: Flight, isSaving: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сохранить рейс?") },
        text = {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Medium)) {
                        append("${flight.origin.iata} → ${flight.destination.iata} · ${flight.priceLabel()}")
                    }
                    append("\nПлан поездки. Билет не приобретён")
                },
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !isSaving) { Text("Сохранить") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Отмена") }
        },
    )
}

@Preview(name = "Рейс — светлая", showBackground = true, heightDp = 844, widthDp = 390)
@Composable
private fun FlightDetailsPreview() {
    SkyWayTheme(themeMode = ThemeMode.LIGHT) {
        FlightDetailsScreen(FlightDetailsUiState.Content(PreviewData.flight, isFavorite = true), onEvent = {})
    }
}

@Preview(name = "Рейс — тёмная", showBackground = true, heightDp = 844, widthDp = 390)
@Composable
private fun FlightDetailsDarkPreview() {
    SkyWayTheme(themeMode = ThemeMode.DARK) {
        FlightDetailsScreen(FlightDetailsUiState.Content(PreviewData.flight, isFavorite = false), onEvent = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun FlightDetailsSaveDialogPreview() {
    SkyWayTheme {
        FlightDetailsScreen(
            FlightDetailsUiState.Content(PreviewData.flight, isFavorite = false, pendingSave = PreviewData.flight),
            onEvent = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FlightDetailsNotFoundPreview() {
    SkyWayTheme {
        FlightDetailsScreen(FlightDetailsUiState.NotFound, onEvent = {})
    }
}
