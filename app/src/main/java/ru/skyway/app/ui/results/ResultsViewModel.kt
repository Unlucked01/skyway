package ru.skyway.app.ui.results

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.toRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.skyway.app.appContainer
import ru.skyway.app.data.repository.AirportRepository
import ru.skyway.app.data.repository.FlightRepository
import ru.skyway.app.model.DatePrice
import ru.skyway.app.model.Flight
import ru.skyway.app.model.PriceInsights
import ru.skyway.app.model.RefreshResult
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.shortCity
import ru.skyway.app.ui.navigation.Results
import java.time.Clock
import java.time.LocalDate

enum class SortOrder(val label: String) {
    PRICE("Дешевле"),
    DURATION("Быстрее"),
    DEPARTURE("Раньше"),
}

/** One day of the date strip; [lowestPriceMinor] is null when that date is not cached (shown as "—"). */
data class DateOption(val date: String, val lowestPriceMinor: Long?)

data class ResultsUiState(
    val query: SearchQuery,
    val originCity: String? = null,
    val destinationCity: String? = null,
    val flights: List<Flight> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val fetchedAt: String? = null,
    val sortOrder: SortOrder = SortOrder.PRICE,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    /** Kept in Room and state for the lab's SSOT demo; deliberately not rendered (quiet results screen). */
    val priceInsights: PriceInsights? = null,
    /** Cached neighbouring dates of this route (±3 days), read from Room only. */
    val cachedDates: List<DatePrice> = emptyList(),
    /** ±3 days around the query date (no past days); prices filled from [cachedDates]. */
    val dateStrip: List<DateOption> = emptyList(),
) {
    /** Nothing cached yet and the first request is still running. */
    val isInitialLoading: Boolean get() = isRefreshing && fetchedAt == null
    val isEmpty: Boolean get() = flights.isEmpty() && !isRefreshing

    /** Cheapest offer gets the "лучшая" badge, whatever the sort order. */
    val bestFlightId: String? get() = flights.minByOrNull { it.priceMinor }?.flightId
}

sealed interface ResultsEvent {
    data class SortChanged(val order: SortOrder) : ResultsEvent
    data object Refresh : ResultsEvent
    data class ToggleFavorite(val flightId: String, val enabled: Boolean) : ResultsEvent
    data class FlightClicked(val flightId: String) : ResultsEvent
    data class DateSelected(val date: String) : ResultsEvent
    data object BackClicked : ResultsEvent
}

sealed interface ResultsEffect {
    data class ShowMessage(val text: String) : ResultsEffect
    data class OpenFlight(val flightId: String) : ResultsEffect
    data class OpenDate(val query: SearchQuery) : ResultsEffect
    data object NavigateBack : ResultsEffect
}

private data class RefreshState(val isRefreshing: Boolean = false, val errorMessage: String? = null)

/** UI reads only Room (via the repository); refresh() writes network data into Room. */
class ResultsViewModel(
    private val query: SearchQuery,
    private val flightRepository: FlightRepository,
    airportRepository: AirportRepository,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {
    private val sortOrder = savedStateHandle.getStateFlow(KEY_SORT, SortOrder.PRICE)
    private val refreshState = MutableStateFlow(RefreshState())

    private val _effects = Channel<ResultsEffect>(Channel.BUFFERED)
    val effects: Flow<ResultsEffect> = _effects.receiveAsFlow()

    private val listing = combine(
        flightRepository.observeSearch(query),
        flightRepository.observeFavoriteIds(),
        sortOrder,
        refreshState,
    ) { snapshot, favoriteIds, sort, refresh ->
        ResultsUiState(
            query = query,
            flights = snapshot.flights.sortedWith(sort.comparator()),
            favoriteIds = favoriteIds,
            fetchedAt = snapshot.fetchedAt,
            sortOrder = sort,
            isRefreshing = refresh.isRefreshing,
            errorMessage = refresh.errorMessage,
            priceInsights = snapshot.priceInsights,
        )
    }

    val uiState: StateFlow<ResultsUiState> =
        combine(
            listing,
            flightRepository.observeCachedDates(query, days = STRIP_DAYS),
            airportRepository.observeAirports(),
        ) { state, cachedDates, airports ->
            val byIata = airports.associateBy { it.iata }
            state.copy(
                originCity = byIata[query.origin]?.shortCity,
                destinationCity = byIata[query.destination]?.shortCity,
                cachedDates = cachedDates,
                dateStrip = dateStrip(query.date, cachedDates, LocalDate.now(clock)),
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ResultsUiState(query = query, sortOrder = sortOrder.value, isRefreshing = true),
        )

    init {
        refresh(force = false)
    }

    fun onEvent(event: ResultsEvent) {
        when (event) {
            is ResultsEvent.SortChanged -> savedStateHandle[KEY_SORT] = event.order
            ResultsEvent.Refresh -> refresh(force = true)
            is ResultsEvent.ToggleFavorite -> toggleFavorite(event.flightId, event.enabled)
            is ResultsEvent.FlightClicked -> send(ResultsEffect.OpenFlight(event.flightId))
            is ResultsEvent.DateSelected ->
                if (event.date != query.date) send(ResultsEffect.OpenDate(query.copy(date = event.date)))
            ResultsEvent.BackClicked -> send(ResultsEffect.NavigateBack)
        }
    }

    private fun refresh(force: Boolean) {
        if (refreshState.value.isRefreshing) return
        refreshState.value = RefreshState(isRefreshing = true)
        viewModelScope.launch {
            val result = flightRepository.refresh(query, force)
            refreshState.update { RefreshState(errorMessage = (result as? RefreshResult.Failed)?.message) }
            when {
                result is RefreshResult.Failed -> _effects.send(ResultsEffect.ShowMessage(result.message))
                force && result is RefreshResult.Updated -> _effects.send(ResultsEffect.ShowMessage("Данные обновлены"))
            }
        }
    }

    private fun toggleFavorite(flightId: String, enabled: Boolean) {
        viewModelScope.launch {
            try {
                flightRepository.setFavorite(flightId, enabled)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _effects.send(ResultsEffect.ShowMessage("Не удалось обновить избранное"))
            }
        }
    }

    private fun send(effect: ResultsEffect) {
        viewModelScope.launch { _effects.send(effect) }
    }

    companion object {
        private const val KEY_SORT = "sort"
        private const val STRIP_DAYS = 3L

        val Factory = viewModelFactory {
            initializer {
                val savedStateHandle = createSavedStateHandle()
                ResultsViewModel(
                    query = savedStateHandle.toRoute<Results>().toQuery(),
                    flightRepository = appContainer.flightRepository,
                    airportRepository = appContainer.airportRepository,
                    savedStateHandle = savedStateHandle,
                )
            }
        }
    }
}

/** Days query±3, never before [today]; unknown prices stay null. */
internal fun dateStrip(date: String, cached: List<DatePrice>, today: LocalDate): List<DateOption> {
    val center = runCatching { LocalDate.parse(date) }.getOrNull() ?: return emptyList()
    val prices = cached.associate { it.date to it.lowestPriceMinor }
    return (-3L..3L)
        .map { center.plusDays(it) }
        .filter { !it.isBefore(today) }
        .map { DateOption(it.toString(), prices[it.toString()]) }
}

private fun SortOrder.comparator(): Comparator<Flight> = when (this) {
    SortOrder.PRICE -> compareBy { it.priceMinor }
    SortOrder.DURATION -> compareBy<Flight> { it.durationMinutes }.thenBy { it.priceMinor }
    SortOrder.DEPARTURE -> compareBy { it.departureUtc }
}
