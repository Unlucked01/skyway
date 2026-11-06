package ru.skyway.app.ui.favorites

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.model.departureDayLabel
import ru.skyway.app.ui.common.ObserveAsEvents
import ru.skyway.app.ui.common.entrance
import ru.skyway.app.ui.common.rememberEntranceClock
import ru.skyway.app.ui.components.EmptyState
import ru.skyway.app.ui.components.FlightRow
import ru.skyway.app.ui.components.LoadingContent
import ru.skyway.app.ui.components.SwipeToDeleteBox
import ru.skyway.app.ui.preview.PreviewData
import ru.skyway.app.ui.theme.SkyWayTheme

@Composable
fun FavoritesRoute(
    onOpenFlight: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onShowMessage: (String) -> Unit,
    onShowUndo: (message: String, onUndo: () -> Unit) -> Unit,
    viewModel: FavoritesViewModel = viewModel(factory = FavoritesViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ObserveAsEvents(viewModel.effects) { effect ->
        when (effect) {
            is FavoritesEffect.OpenFlight -> onOpenFlight(effect.flightId)
            FavoritesEffect.ShowUndo -> onShowUndo("Убрано из избранного") { viewModel.onEvent(FavoritesEvent.UndoRemove) }
            is FavoritesEffect.ShowMessage -> onShowMessage(effect.text)
            FavoritesEffect.OpenSearch -> onOpenSearch()
        }
    }
    FavoritesScreen(state = state, onEvent = viewModel::onEvent)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(state: FavoritesUiState, onEvent: (FavoritesEvent) -> Unit, modifier: Modifier = Modifier) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Избранное") },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        when (state) {
            FavoritesUiState.Loading -> LoadingContent(Modifier.padding(padding))
            FavoritesUiState.Empty -> EmptyState(
                icon = Icons.Outlined.FavoriteBorder,
                title = "Здесь пока пусто",
                text = "Отмечайте рейсы сердечком в выдаче — они появятся здесь, даже без сети.",
                modifier = Modifier.padding(padding),
            ) {
                Button(onClick = { onEvent(FavoritesEvent.FindFlightsClicked) }) { Text("Найти рейсы") }
            }
            is FavoritesUiState.Content -> {
                val entrance = rememberEntranceClock()
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 16.dp)) {
                    itemsIndexed(state.flights, key = { _, flight -> flight.flightId }) { index, flight ->
                        SwipeToDeleteBox(
                            onDelete = { onEvent(FavoritesEvent.Remove(flight.flightId)) },
                            modifier = Modifier.animateItem().entrance(entrance, index),
                        ) {
                            FlightRow(
                                flight = flight,
                                isFavorite = true,
                                onClick = { onEvent(FavoritesEvent.FlightClicked(flight.flightId)) },
                                onToggleFavorite = { onEvent(FavoritesEvent.Remove(flight.flightId)) },
                                subtitle = "${flight.origin.iata} → ${flight.destination.iata} · ${flight.departureDayLabel()} · ${flight.airline}",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Избранное", showBackground = true, heightDp = 640)
@Composable
private fun FavoritesContentPreview() {
    SkyWayTheme {
        FavoritesScreen(FavoritesUiState.Content(listOf(PreviewData.flight, PreviewData.otherFlight)), onEvent = {})
    }
}

@Preview(name = "Избранное — пусто, тёмная", showBackground = true, heightDp = 640)
@Composable
private fun FavoritesEmptyPreview() {
    SkyWayTheme(themeMode = ThemeMode.DARK) {
        FavoritesScreen(FavoritesUiState.Empty, onEvent = {})
    }
}
