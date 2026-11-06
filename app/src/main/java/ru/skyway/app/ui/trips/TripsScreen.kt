package ru.skyway.app.ui.trips

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.model.IMPORT_SOURCE_QR
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.daysUntilLabel
import ru.skyway.app.model.departureDayLabel
import ru.skyway.app.model.localDate
import ru.skyway.app.model.priceLabel
import ru.skyway.app.model.routeLabel
import ru.skyway.app.model.timesLabel
import ru.skyway.app.ui.common.EntranceClock
import ru.skyway.app.ui.common.ObserveAsEvents
import ru.skyway.app.ui.common.SharedKeys
import ru.skyway.app.ui.common.entrance
import ru.skyway.app.ui.common.rememberEntranceClock
import ru.skyway.app.ui.common.sharedContainer
import ru.skyway.app.ui.common.sharedText
import ru.skyway.app.ui.components.DateTile
import ru.skyway.app.ui.components.EmptyState
import ru.skyway.app.ui.components.HorizontalFlightTimeline
import ru.skyway.app.ui.components.LoadingContent
import ru.skyway.app.ui.components.Pill
import ru.skyway.app.ui.components.QrTag
import ru.skyway.app.ui.components.SectionHeader
import ru.skyway.app.ui.components.SwipeToDeleteBox
import ru.skyway.app.ui.components.TabularNums
import ru.skyway.app.ui.preview.PreviewData
import ru.skyway.app.ui.theme.SkyWayTheme

@Composable
fun TripsRoute(
    onOpenTrip: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenScanner: () -> Unit,
    onShowMessage: (String) -> Unit,
    onShowUndo: (message: String, onUndo: () -> Unit) -> Unit,
    viewModel: TripsViewModel = viewModel(factory = TripsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ObserveAsEvents(viewModel.effects) { effect ->
        when (effect) {
            is TripsEffect.OpenTrip -> onOpenTrip(effect.tripId)
            TripsEffect.ShowUndo -> onShowUndo("Поездка удалена") { viewModel.onEvent(TripsEvent.UndoDelete) }
            is TripsEffect.ShowMessage -> onShowMessage(effect.text)
            TripsEffect.OpenSearch -> onOpenSearch()
            TripsEffect.OpenScanner -> onOpenScanner()
        }
    }
    TripsScreen(state = state, onEvent = viewModel::onEvent)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsScreen(state: TripsUiState, onEvent: (TripsEvent) -> Unit, modifier: Modifier = Modifier) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = { TripsTopBar(scrollBehavior) },
    ) { padding ->
        when (state) {
            TripsUiState.Loading -> LoadingContent(Modifier.padding(padding))
            TripsUiState.Empty -> EmptyState(
                icon = Icons.Outlined.WorkOutline,
                title = "Поездок пока нет",
                text = "Сохраните рейс из поиска или добавьте поездку по QR-коду друга.",
                modifier = Modifier.padding(padding),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onEvent(TripsEvent.FindFlightsClicked) }) { Text("Найти рейсы") }
                    OutlinedButton(onClick = { onEvent(TripsEvent.ScanClicked) }) {
                        Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Сканировать QR", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
            is TripsUiState.Content -> TripsList(state, onEvent, padding)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TripsTopBar(scrollBehavior: TopAppBarScrollBehavior) {
    LargeTopAppBar(
        title = { Text("Поездки") },
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.largeTopAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    )
}

@Composable
private fun TripsList(state: TripsUiState.Content, onEvent: (TripsEvent) -> Unit, padding: PaddingValues) {
    val entrance = rememberEntranceClock()
    val hero = state.upcoming.firstOrNull()
    val later = state.upcoming.drop(1)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 16.dp)) {
        if (hero != null) {
            item(key = hero.tripId) {
                SwipeToDeleteBox(
                    onDelete = { onEvent(TripsEvent.Delete(hero.tripId)) },
                    modifier = Modifier
                        .animateItem()
                        .padding(start = 16.dp, end = 16.dp, top = 4.dp)
                        .entrance(entrance, 0),
                    shape = RoundedCornerShape(24.dp),
                ) {
                    HeroTripCard(hero, state.nearestDaysUntil, onClick = { onEvent(TripsEvent.TripClicked(hero.tripId)) })
                }
            }
        }
        tripSection("Дальше", later, muted = false, entrance, firstIndex = 1, onEvent)
        tripSection("Прошедшие", state.past, muted = true, entrance, firstIndex = 2 + later.size, onEvent)
    }
}

private fun LazyListScope.tripSection(
    title: String,
    trips: List<SavedTrip>,
    muted: Boolean,
    entrance: EntranceClock,
    firstIndex: Int,
    onEvent: (TripsEvent) -> Unit,
) {
    if (trips.isEmpty()) return
    item(key = "header-$title") {
        SectionHeader(title, Modifier.animateItem().entrance(entrance, firstIndex))
    }
    itemsIndexed(trips, key = { _, trip -> trip.tripId }) { index, trip ->
        SwipeToDeleteBox(
            onDelete = { onEvent(TripsEvent.Delete(trip.tripId)) },
            modifier = Modifier
                .animateItem()
                .entrance(entrance, firstIndex + 1 + index),
        ) {
            TripRow(trip, tileIndex = index, muted = muted, onClick = { onEvent(TripsEvent.TripClicked(trip.tripId)) })
        }
    }
}

/** Nearest trip: the only place with the horizontal timeline. Morphs into the QR card of trip details. */
@Composable
private fun HeroTripCard(trip: SavedTrip, daysUntil: Long?, onClick: () -> Unit) {
    val flight = trip.flight
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .sharedContainer(SharedKeys.tripCard(trip.tripId), shape),
        shape = shape,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Ближайшая · ${flight.departureDayLabel()}",
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = colors.onPrimaryContainer.copy(alpha = 0.85f),
                )
                daysUntil?.let { Pill(daysUntilLabel(it), colors.tertiaryContainer, colors.onTertiaryContainer, height = 24.dp) }
            }
            HorizontalFlightTimeline(flight, colors.onPrimaryContainer)
            HorizontalDivider(color = colors.onPrimaryContainer.copy(alpha = 0.15f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${flight.airline} ${flight.flightNumber} · ${flight.priceLabel()}",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("QR", modifier = Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun TripRow(trip: SavedTrip, tileIndex: Int, muted: Boolean, onClick: () -> Unit) {
    val flight = trip.flight
    val colors = MaterialTheme.colorScheme
    val (tileBg, tileFg) = when {
        muted -> colors.surfaceContainerHigh to colors.onSurfaceVariant
        tileIndex % 2 == 0 -> colors.tertiaryContainer to colors.onTertiaryContainer
        else -> colors.secondaryContainer to colors.onSecondaryContainer
    }
    val textColor = if (muted) colors.onSurfaceVariant else colors.onSurface
    Surface(onClick = onClick, color = Color.Transparent) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DateTile(localDate(flight.departureUtc, flight.origin.timezone), tileBg, tileFg)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        flight.routeLabel(),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .sharedText(SharedKeys.tripRoute(trip.tripId)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (trip.importSource == IMPORT_SOURCE_QR) QrTag()
                }
                Text(
                    "${flight.timesLabel()} · ${flight.flightNumber}",
                    style = MaterialTheme.typography.bodyMedium.merge(TabularNums),
                    color = colors.onSurfaceVariant,
                )
            }
            Text(
                flight.priceLabel(),
                style = TabularNums,
                fontSize = 15.sp,
                fontWeight = if (muted) FontWeight.Normal else FontWeight.Medium,
                color = textColor,
            )
        }
    }
}

private val previewContent = TripsUiState.Content(
    upcoming = listOf(
        PreviewData.trip,
        PreviewData.trip.copy(tripId = "qr", flight = PreviewData.otherFlight, importSource = IMPORT_SOURCE_QR),
    ),
    past = listOf(PreviewData.trip.copy(tripId = "past", flight = PreviewData.otherFlight.copy(departureUtc = "2026-10-14T09:30:00Z"))),
    nearestDaysUntil = 14,
)

@Preview(name = "Поездки — светлая", showBackground = true, heightDp = 844, widthDp = 390)
@Composable
private fun TripsContentPreview() {
    SkyWayTheme(themeMode = ThemeMode.LIGHT) {
        TripsScreen(previewContent, onEvent = {})
    }
}

@Preview(name = "Поездки — тёмная", showBackground = true, heightDp = 844, widthDp = 390)
@Composable
private fun TripsContentDarkPreview() {
    SkyWayTheme(themeMode = ThemeMode.DARK) {
        TripsScreen(previewContent, onEvent = {})
    }
}

@Preview(name = "Поездки — пусто", showBackground = true)
@Composable
private fun TripsEmptyPreview() {
    SkyWayTheme {
        TripsScreen(TripsUiState.Empty, onEvent = {})
    }
}
