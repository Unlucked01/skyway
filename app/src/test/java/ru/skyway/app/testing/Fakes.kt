package ru.skyway.app.testing

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import ru.skyway.app.data.reminders.TripReminderScheduler
import ru.skyway.app.data.repository.AirportRepository
import ru.skyway.app.data.repository.FlightRepository
import ru.skyway.app.data.repository.TripRepository
import ru.skyway.app.data.settings.SettingsRepository
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.data.settings.UserSettings
import ru.skyway.app.model.Airport
import ru.skyway.app.model.DatePrice
import ru.skyway.app.model.Flight
import ru.skyway.app.model.RecentSearch
import ru.skyway.app.model.ImportResult
import ru.skyway.app.model.RefreshResult
import ru.skyway.app.model.SaveResult
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.SearchSnapshot
import ru.skyway.app.scanner.QrImageReader

class FakeAirportRepository(airports: Collection<Airport> = Fixtures.airports.values) : AirportRepository {
    private val airports = MutableStateFlow(airports.toList())

    override fun observeAirports(): Flow<List<Airport>> = airports

    override suspend fun airportLookup(): Map<String, Airport> = airports.value.associateBy { it.iata }
}

/** In-memory stand-in for Room: refresh() writes into the same flows observers read. */
class FakeFlightRepository : FlightRepository {
    val snapshots = MutableStateFlow<Map<String, SearchSnapshot>>(emptyMap())
    val flights = MutableStateFlow<Map<String, Flight>>(emptyMap())
    val favoriteIds = MutableStateFlow<Set<String>>(emptySet())
    val refreshCalls = mutableListOf<Pair<SearchQuery, Boolean>>()
    var nextRefresh: suspend (SearchQuery) -> RefreshResult = { RefreshResult.Updated }
    var failFavorites = false

    val recentSearches = MutableStateFlow<List<RecentSearch>>(emptyList())
    val cachedDates = MutableStateFlow<List<DatePrice>>(emptyList())

    override fun observeSearch(query: SearchQuery): Flow<SearchSnapshot> =
        snapshots.map { it[query.key] ?: SearchSnapshot() }

    override fun observeRecentSearches(limit: Int): Flow<List<RecentSearch>> = recentSearches.map { it.take(limit) }

    override fun observeCachedDates(query: SearchQuery, days: Long): Flow<List<DatePrice>> = cachedDates

    override fun observeFlight(flightId: String): Flow<Flight?> = flights.map { it[flightId] }

    override fun observeFavorites(): Flow<List<Flight>> =
        combine(flights, favoriteIds) { all, ids -> ids.mapNotNull { all[it] } }

    override fun observeFavoriteIds(): Flow<Set<String>> = favoriteIds

    override suspend fun setFavorite(flightId: String, enabled: Boolean) {
        check(!failFavorites) { "database is closed" }
        favoriteIds.update { if (enabled) it + flightId else it - flightId }
    }

    var cacheCleared = false

    override suspend fun clearSearchCache() {
        cacheCleared = true
        snapshots.value = emptyMap()
    }

    override suspend fun refresh(query: SearchQuery, force: Boolean): RefreshResult {
        refreshCalls += query to force
        return nextRefresh(query)
    }

    fun putSearch(query: SearchQuery, flights: List<Flight>, fetchedAt: String = "2026-11-05T00:00:00Z") {
        this.flights.update { it + flights.associateBy(Flight::flightId) }
        snapshots.update { it + (query.key to SearchSnapshot(flights, fetchedAt)) }
    }
}

class FakeTripRepository : TripRepository {
    val trips = MutableStateFlow<List<SavedTrip>>(emptyList())
    var saveResult: (Flight) -> SaveResult = { SaveResult.Saved("trip-1") }
    var importResult: (SavedTrip) -> ImportResult = { ImportResult.Saved(it.tripId) }
    val saved = mutableListOf<Flight>()
    val imported = mutableListOf<SavedTrip>()

    override fun observeTrips(): Flow<List<SavedTrip>> = trips

    override fun observeTrip(tripId: String): Flow<SavedTrip?> = trips.map { list -> list.find { it.tripId == tripId } }

    override fun observeNextTrip(): Flow<SavedTrip?> = trips.map { list -> list.minByOrNull { it.flight.departureUtc } }

    override suspend fun save(expected: Flight): SaveResult {
        saved += expected
        return saveResult(expected)
    }

    override suspend fun importTrip(trip: SavedTrip): ImportResult {
        imported += trip
        return importResult(trip)
    }

    override suspend fun deleteTrip(tripId: String) {
        trips.update { list -> list.filterNot { it.tripId == tripId } }
    }

    override suspend fun restoreTrip(trip: SavedTrip) {
        trips.update { list -> if (list.any { it.tripId == trip.tripId }) list else list + trip }
    }
}

/** Records scheduler calls made by the repository. */
class RecordingReminderScheduler : TripReminderScheduler {
    val scheduled = mutableListOf<String>()
    val cancelled = mutableListOf<String>()

    override fun schedule(trip: SavedTrip) {
        scheduled += trip.tripId
    }

    override fun cancel(tripId: String) {
        cancelled += tripId
    }
}

class FakeSettingsRepository : SettingsRepository {
    private val state = MutableStateFlow(UserSettings())
    override val settings: Flow<UserSettings> = state

    override suspend fun setThemeMode(mode: ThemeMode) = state.update { it.copy(themeMode = mode) }

    override suspend fun setDynamicColor(enabled: Boolean) = state.update { it.copy(dynamicColor = enabled) }
}

class FakeQrImageReader(var result: () -> ByteArray = { error("QR-код не найден") }) : QrImageReader {
    override suspend fun read(uri: Uri): ByteArray = result()
}
