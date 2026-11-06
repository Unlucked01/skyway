package ru.skyway.app.ui.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.skyway.app.appContainer
import ru.skyway.app.data.repository.AirportRepository
import ru.skyway.app.data.repository.FlightRepository
import ru.skyway.app.data.repository.TripRepository
import ru.skyway.app.model.Airport
import ru.skyway.app.model.RecentSearch
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.daysUntilDeparture
import ru.skyway.app.model.shortCity
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

/** Nearest saved trip with the day count already computed for the card. */
data class NextTripUi(val trip: SavedTrip, val daysUntil: Long)

/** Recent search ready for display: [title] is "Париж → Франкфурт". */
data class RecentSearchUi(val query: SearchQuery, val title: String, val lowestPriceMinor: Long?)

data class SearchUiState(
    val origin: String,
    val destination: String,
    val date: String,
    /** City names resolved from the airport list; null until airports are loaded or for unknown codes. */
    val originCity: String? = null,
    val destinationCity: String? = null,
    val airports: List<Airport> = emptyList(),
    /** Airports of recent searches, newest first, for the picker's "Недавние" section. */
    val recentAirports: List<Airport> = emptyList(),
    val error: String? = null,
    val nextTrip: NextTripUi? = null,
    val recentSearches: List<RecentSearchUi> = emptyList(),
)

enum class AirportField { ORIGIN, DESTINATION }

sealed interface SearchEvent {
    data class AirportSelected(val field: AirportField, val iata: String) : SearchEvent
    data class DateSelected(val date: String) : SearchEvent
    data object SwapAirports : SearchEvent
    data object Submit : SearchEvent
    data class RecentSearchSelected(val query: SearchQuery) : SearchEvent
    data object NextTripClicked : SearchEvent
    data object SettingsClicked : SearchEvent
}

sealed interface SearchEffect {
    data class NavigateToResults(val query: SearchQuery) : SearchEffect
    data class OpenTrip(val tripId: String) : SearchEffect
    data object OpenSettings : SearchEffect
}

/** Search form. Field values live in SavedStateHandle so they survive process death. */
class SearchViewModel(
    airportRepository: AirportRepository,
    flightRepository: FlightRepository,
    tripRepository: TripRepository,
    private val savedStateHandle: SavedStateHandle,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {
    private val origin = savedStateHandle.getStateFlow(KEY_ORIGIN, DEFAULT_ORIGIN)
    private val destination = savedStateHandle.getStateFlow(KEY_DESTINATION, DEFAULT_DESTINATION)
    private val date = savedStateHandle.getStateFlow(KEY_DATE, LocalDate.now(clock).plusDays(14).toString())
    private val error = MutableStateFlow<String?>(null)

    private val _effects = Channel<SearchEffect>(Channel.BUFFERED)
    val effects: Flow<SearchEffect> = _effects.receiveAsFlow()

    private val form = combine(origin, destination, date, error) { origin, destination, date, error ->
        SearchUiState(origin, destination, date, error = error)
    }

    val uiState: StateFlow<SearchUiState> =
        combine(
            form,
            airportRepository.observeAirports(),
            tripRepository.observeNextTrip(),
            flightRepository.observeRecentSearches(limit = 3),
        ) { form, airports, nextTrip, recent ->
            val byIata = airports.associateBy { it.iata }
            form.copy(
                originCity = byIata[form.origin]?.shortCity,
                destinationCity = byIata[form.destination]?.shortCity,
                airports = airports,
                recentAirports = recentAirports(recent, byIata),
                nextTrip = nextTrip?.let { trip ->
                    daysUntilDeparture(trip.flight, clock.instant())?.let { NextTripUi(trip, it) }
                },
                recentSearches = recent.map { it.toUi(byIata) },
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SearchUiState(origin.value, destination.value, date.value),
        )

    fun onEvent(event: SearchEvent) {
        when (event) {
            is SearchEvent.AirportSelected -> update(
                if (event.field == AirportField.ORIGIN) KEY_ORIGIN else KEY_DESTINATION,
                event.iata,
            )
            is SearchEvent.DateSelected -> update(KEY_DATE, event.date)
            SearchEvent.SwapAirports -> {
                val oldOrigin = origin.value
                savedStateHandle[KEY_ORIGIN] = destination.value
                update(KEY_DESTINATION, oldOrigin)
            }
            SearchEvent.Submit -> submit()
            is SearchEvent.RecentSearchSelected -> {
                savedStateHandle[KEY_ORIGIN] = event.query.origin
                savedStateHandle[KEY_DESTINATION] = event.query.destination
                savedStateHandle[KEY_DATE] = event.query.date
                error.value = null
                submit()
            }
            SearchEvent.NextTripClicked -> uiState.value.nextTrip?.let { send(SearchEffect.OpenTrip(it.trip.tripId)) }
            SearchEvent.SettingsClicked -> send(SearchEffect.OpenSettings)
        }
    }

    private fun update(key: String, value: String) {
        savedStateHandle[key] = value
        error.value = null
    }

    private fun submit() {
        // Form fields are read directly: uiState may lag one emission behind savedStateHandle.
        val problem = validate(origin.value, destination.value, date.value, uiState.value.airports)
        error.value = problem
        if (problem == null) send(SearchEffect.NavigateToResults(SearchQuery(origin.value, destination.value, date.value)))
    }

    private fun validate(origin: String, destination: String, date: String, airports: List<Airport>): String? {
        val originAirport = airports.find { it.iata == origin }
        val destinationAirport = airports.find { it.iata == destination }
        return when {
            origin == destination -> "Выберите разные аэропорты"
            originAirport == null || destinationAirport == null -> "Выберите аэропорт из списка"
            isPast(date, originAirport.timezone) -> "Выберите сегодняшнюю или будущую дату"
            else -> null
        }
    }

    // "Today" is evaluated in the departure airport's time zone.
    private fun isPast(date: String, timezone: String): Boolean =
        runCatching { LocalDate.parse(date) < LocalDate.now(clock.withZone(ZoneId.of(timezone))) }
            .getOrDefault(true)

    private fun send(effect: SearchEffect) {
        viewModelScope.launch { _effects.send(effect) }
    }

    companion object {
        const val DEFAULT_ORIGIN = "CDG"
        const val DEFAULT_DESTINATION = "FRA"
        private const val KEY_ORIGIN = "origin"
        private const val KEY_DESTINATION = "destination"
        private const val KEY_DATE = "date"

        val Factory = viewModelFactory {
            initializer {
                SearchViewModel(
                    airportRepository = appContainer.airportRepository,
                    flightRepository = appContainer.flightRepository,
                    tripRepository = appContainer.tripRepository,
                    savedStateHandle = createSavedStateHandle(),
                )
            }
        }
    }
}

private fun RecentSearch.toUi(byIata: Map<String, Airport>) = RecentSearchUi(
    query = query,
    title = "${byIata[query.origin]?.shortCity ?: query.origin} → ${byIata[query.destination]?.shortCity ?: query.destination}",
    lowestPriceMinor = lowestPriceMinor,
)

private fun recentAirports(recent: List<RecentSearch>, byIata: Map<String, Airport>): List<Airport> =
    recent.flatMap { listOf(it.query.origin, it.query.destination) }
        .distinct()
        .mapNotNull { byIata[it] }
        .take(3)
