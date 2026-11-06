package ru.skyway.app.ui.search

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FlightLand
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.clockTime
import ru.skyway.app.model.dayMonth
import ru.skyway.app.model.daysUntilLabel
import ru.skyway.app.model.localDate
import ru.skyway.app.model.priceLabel
import ru.skyway.app.model.routeLabel
import ru.skyway.app.model.rubles
import ru.skyway.app.model.weekdayDayMonth
import ru.skyway.app.ui.common.EntranceClock
import ru.skyway.app.ui.common.ObserveAsEvents
import ru.skyway.app.ui.common.entrance
import ru.skyway.app.ui.common.rememberEntranceClock
import ru.skyway.app.ui.components.DateTile
import ru.skyway.app.ui.components.TabularNums
import ru.skyway.app.ui.components.TonalIcon
import ru.skyway.app.ui.preview.PreviewData
import ru.skyway.app.ui.theme.EmphasizedEasing
import ru.skyway.app.ui.theme.MotionDurations
import ru.skyway.app.ui.theme.SkyWayTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun SearchRoute(
    onNavigateToResults: (SearchQuery) -> Unit,
    onOpenTrip: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: SearchViewModel = viewModel(factory = SearchViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ObserveAsEvents(viewModel.effects) { effect ->
        when (effect) {
            is SearchEffect.NavigateToResults -> onNavigateToResults(effect.query)
            is SearchEffect.OpenTrip -> onOpenTrip(effect.tripId)
            SearchEffect.OpenSettings -> onOpenSettings()
        }
    }
    SearchScreen(state = state, onEvent = viewModel::onEvent)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(state: SearchUiState, onEvent: (SearchEvent) -> Unit, modifier: Modifier = Modifier) {
    // Pure UI state: which picker is open. Saveable so it survives rotation.
    var pickerTarget by rememberSaveable { mutableStateOf<AirportField?>(null) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val entrance = rememberEntranceClock()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { SkyWayLogo() },
                actions = {
                    IconButton(onClick = { onEvent(SearchEvent.SettingsClicked) }) {
                        Icon(Icons.Outlined.Tune, contentDescription = "Настройки")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            RouteCard(
                state = state,
                onPick = { pickerTarget = it },
                onSwap = { onEvent(SearchEvent.SwapAirports) },
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .entrance(entrance, 0),
            )
            FlowRow(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .entrance(entrance, 1),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SearchChip(Icons.Outlined.CalendarMonth, weekdayDayMonth(state.date), onClickLabel = "Выбрать дату вылета") {
                    showDatePicker = true
                }
                // Passengers are fixed (one adult, economy): informational, not clickable.
                SearchChip(Icons.Outlined.PersonOutline, "1 взрослый, эконом")
            }
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
            }
            Button(
                onClick = { onEvent(SearchEvent.Submit) },
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .entrance(entrance, 2),
                shape = RoundedCornerShape(26.dp),
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Найти рейсы", fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            state.nextTrip?.let { next ->
                NextTripCard(
                    next = next,
                    onClick = { onEvent(SearchEvent.NextTripClicked) },
                    modifier = Modifier
                        .padding(start = 16.dp, end = 16.dp, top = 4.dp)
                        .entrance(entrance, 3),
                )
            }
            if (state.recentSearches.isNotEmpty()) {
                RecentSearches(state.recentSearches, entrance, onEvent)
            }
        }
    }

    pickerTarget?.let { target ->
        AirportPickerSheet(
            title = if (target == AirportField.ORIGIN) "Откуда летим?" else "Куда летим?",
            airports = state.airports,
            recent = state.recentAirports,
            onSelect = { iata -> onEvent(SearchEvent.AirportSelected(target, iata)) },
            onDismiss = { pickerTarget = null },
        )
    }
    if (showDatePicker) {
        DepartureDatePicker(
            date = state.date,
            onSelect = { onEvent(SearchEvent.DateSelected(it)) },
            onDismiss = { showDatePicker = false },
        )
    }
}

/** Plain text logo: "Sky" + "Way" in primary (no plane glyph, per review). */
@Composable
private fun SkyWayLogo() {
    val primary = MaterialTheme.colorScheme.primary
    Text(
        buildAnnotatedString {
            append("Sky")
            withStyle(SpanStyle(color = primary)) { append("Way") }
        },
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.02).em,
    )
}

@Composable
private fun RouteCard(
    state: SearchUiState,
    onPick: (AirportField) -> Unit,
    onSwap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.primaryContainer),
    ) {
        Column {
            AirportButton(
                label = "Откуда",
                icon = Icons.Outlined.FlightTakeoff,
                city = state.originCity,
                iata = state.origin,
                onClick = { onPick(AirportField.ORIGIN) },
                modifier = Modifier.padding(top = 16.dp, bottom = 14.dp),
            )
            HorizontalDivider(
                modifier = Modifier.padding(start = 54.dp, end = 16.dp),
                color = colors.onPrimaryContainer.copy(alpha = 0.18f),
            )
            AirportButton(
                label = "Куда",
                icon = Icons.Outlined.FlightLand,
                city = state.destinationCity,
                iata = state.destination,
                onClick = { onPick(AirportField.DESTINATION) },
                modifier = Modifier.padding(top = 14.dp, bottom = 16.dp),
            )
        }
        SwapButton(onSwap, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
    }
}

@Composable
private fun AirportButton(
    label: String,
    icon: ImageVector,
    city: String?,
    iata: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = MaterialTheme.colorScheme.onPrimaryContainer
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Выбрать аэропорт", role = Role.Button, onClick = onClick)
            .then(modifier)
            .padding(start = 16.dp, end = 72.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = content)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp, color = content.copy(alpha = 0.8f))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(city ?: iata) }
                    withStyle(SpanStyle(color = content.copy(alpha = 0.75f))) { append(" · $iata") }
                },
                fontSize = 18.sp,
                lineHeight = 24.sp,
                color = content,
                maxLines = 1,
            )
        }
    }
}

/** Filled swap button; the arrows turn half a circle on every tap. */
@Composable
private fun SwapButton(onSwap: () -> Unit, modifier: Modifier = Modifier) {
    var turns by rememberSaveable { mutableIntStateOf(0) }
    val rotation by animateFloatAsState(
        targetValue = turns * 180f,
        animationSpec = tween(MotionDurations.MEDIUM, easing = EmphasizedEasing),
        label = "swapRotation",
    )
    val shape = RoundedCornerShape(16.dp)
    FilledIconButton(
        onClick = {
            turns++
            onSwap()
        },
        modifier = modifier
            .size(48.dp)
            .shadow(2.dp, shape),
        shape = shape,
        colors = IconButtonDefaults.filledIconButtonColors(),
    ) {
        Icon(Icons.Outlined.SwapVert, contentDescription = "Поменять местами", modifier = Modifier.rotate(rotation))
    }
}

/** Outlined 32 dp chip of the mockup; clickable only when [onClick] is set. */
@Composable
private fun SearchChip(icon: ImageVector, text: String, onClickLabel: String? = null, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else Modifier)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(start = 8.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NextTripCard(next: NextTripUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val flight = next.trip.flight
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.surfaceContainer) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DateTile(localDate(flight.departureUtc, flight.origin.timezone), colors.tertiaryContainer, colors.onTertiaryContainer)
            Column(Modifier.weight(1f)) {
                Text(
                    "Ближайшая поездка · ${daysUntilLabel(next.daysUntil)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.tertiary,
                )
                Text(flight.routeLabel(), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                Text(
                    "${flight.flightNumber} · ${clockTime(flight.departureUtc, flight.origin.timezone)} · ${flight.priceLabel()}",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = colors.onSurfaceVariant,
                )
            }
            Box(Modifier.size(40.dp).background(colors.surface, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.QrCode2, contentDescription = "Показать QR", tint = colors.primary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun RecentSearches(recent: List<RecentSearchUi>, entrance: EntranceClock, onEvent: (SearchEvent) -> Unit) {
    Column {
        Text(
            "Недавние поиски",
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp)
                .entrance(entrance, 4),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        recent.forEachIndexed { index, item ->
            RecentSearchRow(
                item = item,
                onClick = { onEvent(SearchEvent.RecentSearchSelected(item.query)) },
                modifier = Modifier.entrance(entrance, 5 + index),
            )
        }
    }
}

@Composable
private fun RecentSearchRow(item: RecentSearchUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TonalIcon(Icons.Outlined.Schedule, colors.tertiaryContainer, colors.onTertiaryContainer)
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val day = runCatching { dayMonth(LocalDate.parse(item.query.date)) }.getOrDefault(item.query.date)
            Text("$day · 1 взрослый", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        item.lowestPriceMinor?.let { price ->
            Column(horizontalAlignment = Alignment.End) {
                Text("от", fontSize = 12.sp, lineHeight = 16.sp, color = colors.onSurfaceVariant)
                Text(
                    rubles(price),
                    style = TabularNums,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DepartureDatePicker(date: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val today = remember { LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = runCatching {
            LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrNull(),
        selectableDates = object : SelectableDates {
            // A day of slack: the exact check happens in the departure time zone in the ViewModel.
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= today - 86_400_000L
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    dateState.selectedDateMillis?.let {
                        onSelect(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())
                    }
                    onDismiss()
                },
            ) { Text("Выбрать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    ) {
        DatePicker(dateState)
    }
}

private val previewState = SearchUiState(
    origin = "CDG",
    destination = "FRA",
    date = "2026-11-20",
    originCity = "Париж",
    destinationCity = "Франкфурт",
    airports = PreviewData.airports,
    nextTrip = NextTripUi(PreviewData.trip, daysUntil = 14),
    recentSearches = listOf(
        RecentSearchUi(SearchQuery("IST", "DXB", "2026-12-12"), "Стамбул → Дубай", 2_130_000),
        RecentSearchUi(SearchQuery("CDG", "FRA", "2026-11-20"), "Париж → Франкфурт", 692_000),
        RecentSearchUi(SearchQuery("DXB", "SVO", "2027-01-03"), "Дубай → Москва", null),
    ),
)

@Preview(name = "Поиск — светлая", showBackground = true, heightDp = 844, widthDp = 390)
@Composable
private fun SearchScreenPreview() {
    SkyWayTheme(themeMode = ThemeMode.LIGHT) {
        SearchScreen(state = previewState, onEvent = {})
    }
}

@Preview(name = "Поиск — тёмная", showBackground = true, heightDp = 844, widthDp = 390)
@Composable
private fun SearchScreenDarkPreview() {
    SkyWayTheme(themeMode = ThemeMode.DARK) {
        SearchScreen(state = previewState, onEvent = {})
    }
}

@Preview(name = "Поиск — ошибка, без поездок", showBackground = true)
@Composable
private fun SearchScreenErrorPreview() {
    SkyWayTheme {
        SearchScreen(
            state = SearchUiState(
                origin = "CDG",
                destination = "CDG",
                date = "2026-11-19",
                originCity = "Париж",
                destinationCity = "Париж",
                airports = PreviewData.airports,
                error = "Выберите разные аэропорты",
            ),
            onEvent = {},
        )
    }
}
