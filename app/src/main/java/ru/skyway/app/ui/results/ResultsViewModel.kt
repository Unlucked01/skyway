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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.skyway.app.appContainer
import ru.skyway.app.data.repository.AirportRepository
import ru.skyway.app.data.repository.FlightRepository
import ru.skyway.app.data.repository.TripRepository
import ru.skyway.app.model.DatePrice
import ru.skyway.app.model.Flight
import ru.skyway.app.model.PriceInsights
import ru.skyway.app.model.RefreshResult
import ru.skyway.app.model.SaveResult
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
    /** Cached flights on neighbouring dates (within the 7-day window, excluding [query.date]), sorted with [sortOrder]. */
    val nearbyFlights: List<Flight> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val savedFlightIds: Set<String> = emptySet(),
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
    val isEmpty: Boolean get() = flights.isEmpty() && nearbyFlights.isEmpty() && !isRefreshing

    /** Cheapest offer across exact day and nearby days gets the "лучшая" badge, whatever the sort order. */
    val bestFlightId: String? get() = (flights + nearbyFlights).minByOrNull { it.priceMinor }?.flightId
}

sealed interface ResultsEvent {
    data class SortChanged(val order: SortOrder) : ResultsEvent
    data object Refresh : ResultsEvent
    data class ToggleFavorite(val flightId: String, val enabled: Boolean) : ResultsEvent
    data class SaveTrip(val flight: Flight) : ResultsEvent
    data class FlightClicked(val flightId: String) : ResultsEvent
    data class DateSelected(val date: String) : ResultsEvent
    data object PreviousDay : ResultsEvent
    data object NextDay : ResultsEvent
    data object BackClicked : ResultsEvent
}

sealed interface ResultsEffect {
    data class ShowMessage(val text: String) : ResultsEffect
    data class OpenFlight(val flightId: String) : ResultsEffect
    data class OpenDate(val query: SearchQuery) : ResultsEffect
    data object RequestNotificationPermission : ResultsEffect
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
    private val tripRepository: TripRepository? = null,
) : ViewModel() {
    private val sortOrder = savedStateHandle.getStateFlow(KEY_SORT, SortOrder.PRICE)
    private val refreshState = MutableStateFlow(RefreshState())

    private val _effects = Channel<ResultsEffect>(Channel.BUFFERED)
    val effects: Flow<ResultsEffect> = _effects.receiveAsFlow()

    private val nearbyBounds: Pair<String, String> = nearbyWindow(query.date, LocalDate.now(clock))

    private val listing = combine(
        flightRepository.observeSearch(query),
        flightRepository.observeNearbyFlights(query, fromDate = nearbyBounds.first, toDate = nearbyBounds.second),
        flightRepository.observeFavoriteIds(),
        sortOrder,
        refreshState,
    ) { snapshot, nearby, favoriteIds, sort, refresh ->
        val comparator = sort.comparator()
        ResultsUiState(
            query = query,
            flights = snapshot.flights.sortedWith(comparator),
            nearbyFlights = nearby.sortedWith(comparator),
            favoriteIds = favoriteIds,
            fetchedAt = snapshot.fetchedAt,
            sortOrder = sort,
            isRefreshing = refresh.isRefreshing,
            errorMessage = refresh.errorMessage,
            priceInsights = snapshot.priceInsights,
        )
    }

    private val savedFlightIds: Flow<Set<String>> =
        tripRepository?.observeTrips()?.map { list -> list.map { it.flight.flightId }.toSet() } ?: flowOf(emptySet())

    val uiState: StateFlow<ResultsUiState> =
        combine(
            listing,
            flightRepository.observeCachedDates(query, days = STRIP_DAYS),
            airportRepository.observeAirports(),
            savedFlightIds,
        ) { state, cachedDates, airports, savedIds ->
            val byIata = airports.associateBy { it.iata }
            state.copy(
                originCity = byIata[query.origin]?.shortCity,
                destinationCity = byIata[query.destination]?.shortCity,
                savedFlightIds = savedIds,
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
            is ResultsEvent.SaveTrip -> saveTrip(event.flight)
            is ResultsEvent.FlightClicked -> send(ResultsEffect.OpenFlight(event.flightId))
            is ResultsEvent.DateSelected ->
                if (event.date != query.date) send(ResultsEffect.OpenDate(query.copy(date = event.date)))
            ResultsEvent.PreviousDay -> shiftDate(-1)
            ResultsEvent.NextDay -> shiftDate(1)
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

    private fun shiftDate(days: Long) {
        val current = runCatching { LocalDate.parse(query.date) }.getOrNull() ?: return
        val target = current.plusDays(days)
        if (target.isBefore(LocalDate.now(clock))) return
        send(ResultsEffect.OpenDate(query.copy(date = target.toString())))
    }

    private fun saveTrip(flight: Flight) {
        val repo = tripRepository ?: return
        viewModelScope.launch {
            try {
                when (val result = repo.save(flight)) {
                    is SaveResult.Saved -> {
                        if (result.isFirstTrip) _effects.send(ResultsEffect.RequestNotificationPermission)
                        _effects.send(ResultsEffect.ShowMessage("Добавлено в «Мои поездки»"))
                    }
                    is SaveResult.Existing -> {
                        repo.deleteTrip(result.id)
                        _effects.send(ResultsEffect.ShowMessage("Удалено из «Моих поездок»"))
                    }
                    is SaveResult.Changed -> _effects.send(ResultsEffect.ShowMessage("Цена обновилась — откройте рейс для проверки"))
                    is SaveResult.Rejected -> _effects.send(ResultsEffect.ShowMessage(result.reason))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _effects.send(ResultsEffect.ShowMessage("Не удалось сохранить поездку"))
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
        private const val STRIP_DAYS = 31L
        private const val NEARBY_DAYS = 7L

        val Factory = viewModelFactory {
            initializer {
                val savedStateHandle = createSavedStateHandle()
                ResultsViewModel(
                    query = savedStateHandle.toRoute<Results>().toQuery(),
                    flightRepository = appContainer.flightRepository,
                    airportRepository = appContainer.airportRepository,
                    savedStateHandle = savedStateHandle,
                    tripRepository = appContainer.tripRepository,
                )
            }
        }
    }
}

/** Nearby flights window: ±7 days around [date], never before [today]. */
internal fun nearbyWindow(date: String, today: LocalDate): Pair<String, String> {
    val center = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date to date
    val start = maxOf(today, center.minusDays(7))
    val end = center.plusDays(7)
    return start.toString() to end.toString()
}

/** Whole month of [date], never before [today]; unknown prices stay null. */
internal fun dateStrip(date: String, cached: List<DatePrice>, today: LocalDate): List<DateOption> {
    val center = runCatching { LocalDate.parse(date) }.getOrNull() ?: return emptyList()
    val prices = cached.associate { it.date to it.lowestPriceMinor }
    val firstDay = maxOf(today, center.withDayOfMonth(1))
    val lastDay = center.withDayOfMonth(center.lengthOfMonth())
    if (firstDay.isAfter(lastDay)) return emptyList()
    return generateSequence(firstDay) { day -> day.plusDays(1).takeUnless { it.isAfter(lastDay) } }
        .map { DateOption(it.toString(), prices[it.toString()]) }
        .toList()
}

private fun SortOrder.comparator(): Comparator<Flight> = when (this) {
    SortOrder.PRICE -> compareBy { it.priceMinor }
    SortOrder.DURATION -> compareBy<Flight> { it.durationMinutes }.thenBy { it.priceMinor }
    SortOrder.DEPARTURE -> compareBy { it.departureUtc }
}
