package ru.skyway.app.ui.results

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.skyway.app.model.ThemeMode
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.compactRubles
import ru.skyway.app.model.departureDayLabel
import ru.skyway.app.model.deviceLocalTime
import ru.skyway.app.model.durationLabel
import ru.skyway.app.model.flightsCountLabel
import ru.skyway.app.model.shortWeekday
import ru.skyway.app.model.weekdayDayMonth
import ru.skyway.app.ui.common.ObserveAsEvents
import ru.skyway.app.ui.common.SkeletonBlock
import ru.skyway.app.ui.common.rememberShimmerBrush
import ru.skyway.app.ui.components.EmptyState
import ru.skyway.app.ui.components.FlightRow
import ru.skyway.app.ui.components.SectionHeader
import ru.skyway.app.ui.components.SkyWayTopBar
import ru.skyway.app.ui.components.SwipeFlightActionsBox
import ru.skyway.app.ui.preview.PreviewData
import ru.skyway.app.ui.theme.SkyWayTheme
import java.time.LocalDate

@Composable
fun ResultsRoute(
    onOpenFlight: (String) -> Unit,
    onOpenDate: (SearchQuery) -> Unit,
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit = {},
    viewModel: ResultsViewModel = viewModel(factory = ResultsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ObserveAsEvents(viewModel.effects) { effect ->
        when (effect) {
            is ResultsEffect.ShowMessage -> onShowMessage(effect.text)
            is ResultsEffect.OpenFlight -> onOpenFlight(effect.flightId)
            is ResultsEffect.OpenDate -> onOpenDate(effect.query)
            ResultsEffect.RequestNotificationPermission -> onRequestNotificationPermission()
            ResultsEffect.NavigateBack -> onNavigateBack()
        }
    }
    ResultsScreen(state = state, onEvent = viewModel::onEvent)
}

/** Quiet list (mockup "Выдача"): filters, date strip, caption, rows. Pull down to refresh. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultsScreen(state: ResultsUiState, onEvent: (ResultsEvent) -> Unit, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        topBar = {
            SkyWayTopBar(
                title = {
                    Column {
                        Text(
                            "${state.originCity ?: state.query.origin} → ${state.destinationCity ?: state.query.destination}",
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${weekdayDayMonth(state.query.date)} · 1 взрослый",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                onNavigateBack = { onEvent(ResultsEvent.BackClicked) },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SortChips(state.sortOrder, onEvent)
            if (state.dateStrip.isNotEmpty()) {
                DateStrip(state.dateStrip, state.query.date) { onEvent(ResultsEvent.DateSelected(it)) }
            }
            state.fetchedAt?.let { fetchedAt ->
                val total = state.flights.size + state.nearbyFlights.size
                Caption("${flightsCountLabel(total)} · обновлено в ${deviceLocalTime(fetchedAt, "HH:mm")}")
            }
            // Replaces the old "Обновить" button; horizontal swipe on empty area switches date (left = prev, right = next).
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = { onEvent(ResultsEvent.Refresh) },
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(state.query.date) {
                        var totalDrag = 0f
                        val thresholdPx = 64.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                            onDragEnd = {
                                when {
                                    totalDrag < -thresholdPx -> onEvent(ResultsEvent.NextDay)
                                    totalDrag > thresholdPx -> onEvent(ResultsEvent.PreviousDay)
                                }
                            },
                        )
                    },
            ) {
                when {
                    state.isInitialLoading -> SkeletonList()
                    state.isEmpty -> ResultsEmpty(state, onEvent)
                    else -> FlightList(state, onEvent)
                }
            }
        }
    }
}

@Composable
private fun SortChips(selected: SortOrder, onEvent: (ResultsEvent) -> Unit) {
    Row(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SortOrder.entries.forEach { order ->
            val isSelected = selected == order
            FilterChip(
                selected = isSelected,
                onClick = { onEvent(ResultsEvent.SortChanged(order)) },
                label = { Text(order.label) },
                leadingIcon = if (isSelected) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
    }
}

/** Scrollable month strip; auto-scrolls to keep the selected day in view. */
@Composable
private fun DateStrip(days: List<DateOption>, selectedDate: String, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val selectedIndex = days.indexOfFirst { it.date == selectedDate }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 2).coerceAtLeast(0))
    LaunchedEffect(selectedDate) {
        if (days.isNotEmpty()) {
            listState.animateScrollToItem((selectedIndex - 2).coerceAtLeast(0))
        }
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(days, key = { it.date }) { day ->
            val date = LocalDate.parse(day.date)
            val selected = day.date == selectedDate
            val price = day.lowestPriceMinor?.let(::compactRubles) ?: "—"
            Column(
                modifier = Modifier
                    .size(width = 52.dp, height = 56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selected) colors.primary else colors.surface)
                    .clickable(role = Role.Tab) { onSelect(day.date) }
                    .semantics {
                        this.selected = selected
                        contentDescription = "${weekdayDayMonth(date)}, ${day.lowestPriceMinor?.let { "от $price" } ?: "цена неизвестна"}"
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val content = if (selected) colors.onPrimary else colors.onSurface
                Text(shortWeekday(date), fontSize = 12.sp, lineHeight = 16.sp, color = content)
                Text(date.dayOfMonth.toString(), fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, color = content)
                Text(
                    price,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = if (selected) colors.onPrimary.copy(alpha = 0.85f) else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Caption(text: String) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Outlined.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FlightList(state: ResultsUiState, onEvent: (ResultsEvent) -> Unit) {
    val best = state.bestFlightId
    LazyColumn(Modifier.fillMaxSize()) {
        if (state.flights.isNotEmpty()) {
            itemsIndexed(state.flights, key = { _, flight -> "day-${flight.flightId}" }) { _, flight ->
                val isFavorite = flight.flightId in state.favoriteIds
                val isInTrips = flight.flightId in state.savedFlightIds
                SwipeFlightActionsBox(
                    isFavorite = isFavorite,
                    isInTrips = isInTrips,
                    onToggleTrip = { onEvent(ResultsEvent.SaveTrip(flight)) },
                    onToggleFavorite = { onEvent(ResultsEvent.ToggleFavorite(flight.flightId, !isFavorite)) },
                    modifier = Modifier.animateItem(),
                ) {
                    FlightRow(
                        flight = flight,
                        isFavorite = isFavorite,
                        isBest = flight.flightId == best,
                        onClick = { onEvent(ResultsEvent.FlightClicked(flight.flightId)) },
                        onToggleFavorite = { onEvent(ResultsEvent.ToggleFavorite(flight.flightId, !isFavorite)) },
                    )
                }
            }
        } else if (state.nearbyFlights.isNotEmpty()) {
            item(key = "no-exact-day") {
                Text(
                    "На ${weekdayDayMonth(state.query.date)} прямых рейсов не найдено",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (state.nearbyFlights.isNotEmpty()) {
            item(key = "nearby-header") {
                SectionHeader("В ближайшие дни", Modifier.animateItem())
            }
            itemsIndexed(state.nearbyFlights, key = { _, flight -> "nearby-${flight.flightId}" }) { _, flight ->
                val isFavorite = flight.flightId in state.favoriteIds
                val isInTrips = flight.flightId in state.savedFlightIds
                SwipeFlightActionsBox(
                    isFavorite = isFavorite,
                    isInTrips = isInTrips,
                    onToggleTrip = { onEvent(ResultsEvent.SaveTrip(flight)) },
                    onToggleFavorite = { onEvent(ResultsEvent.ToggleFavorite(flight.flightId, !isFavorite)) },
                    modifier = Modifier.animateItem(),
                ) {
                    FlightRow(
                        flight = flight,
                        isFavorite = isFavorite,
                        isBest = flight.flightId == best,
                        onClick = { onEvent(ResultsEvent.FlightClicked(flight.flightId)) },
                        onToggleFavorite = { onEvent(ResultsEvent.ToggleFavorite(flight.flightId, !isFavorite)) },
                        subtitle = "${flight.departureDayLabel()} · ${flight.airline} · ${flight.durationLabel()}",
                    )
                }
            }
        }
    }
}

/** Shimmer placeholders while the first request runs with nothing cached (mockup "Загрузка"). */
@Composable
private fun SkeletonList() {
    val brush = rememberShimmerBrush()
    val widths = listOf(0.62f to 0.84f, 0.54f to 0.76f, 0.6f to 0.88f, 0.5f to 0.7f, 0.58f to 0.8f, 0.56f to 0.74f, 0.6f to 0.82f)
    // Scrollable so the pull gesture still reaches PullToRefreshBox.
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .semantics { contentDescription = "Загрузка рейсов" },
    ) {
        widths.forEach { (first, second) ->
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SkeletonBlock(brush, Modifier.size(40.dp), CircleShape)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBlock(brush, Modifier.fillMaxWidth(first).height(14.dp))
                    SkeletonBlock(brush, Modifier.fillMaxWidth(second).height(12.dp))
                }
                SkeletonBlock(brush, Modifier.size(width = 64.dp, height = 16.dp))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
        }
    }
}

@Composable
private fun ResultsEmpty(state: ResultsUiState, onEvent: (ResultsEvent) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (state.fetchedAt != null) {
            EmptyState(
                icon = Icons.Outlined.SearchOff,
                title = "Рейсов не нашлось",
                text = "Источник не нашёл прямых рейсов на эту дату. Попробуйте соседний день в ленте выше или другой маршрут.",
            ) {
                OutlinedButton(onClick = { onEvent(ResultsEvent.BackClicked) }) { Text("Изменить поиск") }
            }
        } else {
            EmptyState(
                icon = Icons.Outlined.CloudOff,
                title = "Нет сохранённой выдачи",
                text = state.errorMessage ?: "Потяните вниз, чтобы загрузить рейсы.",
            ) {
                Button(onClick = { onEvent(ResultsEvent.Refresh) }) { Text("Повторить") }
            }
        }
    }
}

private val previewQuery = SearchQuery("CDG", "FRA", "2026-11-19")

private fun previewState() = ResultsUiState(
    query = previewQuery,
    originCity = "Париж",
    destinationCity = "Франкфурт",
    flights = listOf(PreviewData.flight, PreviewData.otherFlight),
    favoriteIds = setOf(PreviewData.otherFlight.flightId),
    fetchedAt = "2026-11-05T11:32:00Z",
    dateStrip = listOf(
        DateOption("2026-11-16", 720_000),
        DateOption("2026-11-17", null),
        DateOption("2026-11-18", 790_000),
        DateOption("2026-11-19", 1_234_500),
        DateOption("2026-11-20", null),
        DateOption("2026-11-21", 810_000),
        DateOption("2026-11-22", null),
    ),
)

@Preview(name = "Выдача — светлая", showBackground = true, heightDp = 844, widthDp = 390)
@Composable
private fun ResultsContentPreview() {
    SkyWayTheme(themeMode = ThemeMode.LIGHT) {
        ResultsScreen(previewState(), onEvent = {})
    }
}

@Preview(name = "Выдача — тёмная", showBackground = true, heightDp = 844, widthDp = 390)
@Composable
private fun ResultsContentDarkPreview() {
    SkyWayTheme(themeMode = ThemeMode.DARK) {
        ResultsScreen(previewState(), onEvent = {})
    }
}

@Preview(name = "Выдача — скелетоны", showBackground = true, heightDp = 700)
@Composable
private fun ResultsLoadingPreview() {
    SkyWayTheme {
        ResultsScreen(ResultsUiState(query = previewQuery, originCity = "Париж", destinationCity = "Франкфурт", isRefreshing = true), onEvent = {})
    }
}

@Preview(name = "Выдача — пусто", showBackground = true, heightDp = 700)
@Composable
private fun ResultsEmptyPreview() {
    SkyWayTheme {
        ResultsScreen(previewState().copy(flights = emptyList()), onEvent = {})
    }
}

@Preview(name = "Выдача — ошибка без кэша", showBackground = true, heightDp = 700)
@Composable
private fun ResultsErrorPreview() {
    SkyWayTheme(themeMode = ThemeMode.DARK) {
        ResultsScreen(ResultsUiState(query = previewQuery, errorMessage = "Ключ SerpApi не задан"), onEvent = {})
    }
}
