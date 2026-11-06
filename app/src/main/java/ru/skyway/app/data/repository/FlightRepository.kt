package ru.skyway.app.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.skyway.app.data.local.FavoriteDao
import ru.skyway.app.data.local.FavoriteEntity
import ru.skyway.app.data.local.FlightDao
import ru.skyway.app.data.local.toAmenityEntities
import ru.skyway.app.data.local.toDomain
import ru.skyway.app.data.local.toEntity
import ru.skyway.app.data.local.toPriceHistoryEntities
import ru.skyway.app.data.local.toPriceInsights
import ru.skyway.app.data.local.toSearchEntity
import ru.skyway.app.data.remote.FlightNetworkDataSource
import ru.skyway.app.data.remote.FlightSourceException
import ru.skyway.app.data.remote.SerpApiMapper
import ru.skyway.app.data.remote.userMessage
import ru.skyway.app.model.DatePrice
import ru.skyway.app.model.Flight
import ru.skyway.app.model.RecentSearch
import ru.skyway.app.model.RefreshResult
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.SearchSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

interface FlightRepository {
    fun observeSearch(query: SearchQuery): Flow<SearchSnapshot>

    /** Most recently fetched searches, newest first. */
    fun observeRecentSearches(limit: Int = 3): Flow<List<RecentSearch>>

    /** Cached dates of the same route within ±[days] of the query date (no network). */
    fun observeCachedDates(query: SearchQuery, days: Long = 3): Flow<List<DatePrice>>

    fun observeFlight(flightId: String): Flow<Flight?>
    fun observeFavorites(): Flow<List<Flight>>
    fun observeFavoriteIds(): Flow<Set<String>>
    suspend fun setFavorite(flightId: String, enabled: Boolean)

    /** Removes cached searches; favourites and trips stay. */
    suspend fun clearSearchCache()

    /** Network → Room. Observers of [observeSearch] see the new data through Room only. */
    suspend fun refresh(query: SearchQuery, force: Boolean): RefreshResult
}

class OfflineFirstFlightRepository(
    private val flightDao: FlightDao,
    private val favoriteDao: FavoriteDao,
    private val network: FlightNetworkDataSource,
    private val airports: AirportRepository,
    private val now: () -> Instant = Instant::now,
    private val monotonicMillis: () -> Long = { System.nanoTime() / 1_000_000 },
) : FlightRepository {
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val lastForcedAt = ConcurrentHashMap<String, Long>()

    override fun observeSearch(query: SearchQuery): Flow<SearchSnapshot> =
        combine(
            flightDao.observeSearchResults(query.key),
            flightDao.observeSearch(query.key),
            flightDao.observePriceHistory(query.key),
        ) { rows, search, history ->
            SearchSnapshot(
                flights = rows.map { it.toDomain() },
                fetchedAt = search?.fetchedAt,
                priceInsights = search?.toPriceInsights(history),
            )
        }

    override fun observeRecentSearches(limit: Int): Flow<List<RecentSearch>> =
        flightDao.observeRecentSearches(limit).map { rows -> rows.map { it.toDomain() } }

    override fun observeCachedDates(query: SearchQuery, days: Long): Flow<List<DatePrice>> {
        val date = runCatching { LocalDate.parse(query.date) }.getOrNull() ?: return flowOf(emptyList())
        return flightDao.observeCachedDates(
            originIata = query.origin,
            destinationIata = query.destination,
            fromDate = date.minusDays(days).toString(),
            toDate = date.plusDays(days).toString(),
        ).map { rows -> rows.map { it.toDomain() } }
    }

    override fun observeFlight(flightId: String): Flow<Flight?> =
        flightDao.observeFlight(flightId).map { it?.toDomain() }

    override fun observeFavorites(): Flow<List<Flight>> =
        favoriteDao.observeFavoriteFlights().map { rows -> rows.map { it.toDomain() } }

    override fun observeFavoriteIds(): Flow<Set<String>> =
        favoriteDao.observeFavoriteIds().map { it.toSet() }

    override suspend fun setFavorite(flightId: String, enabled: Boolean) {
        if (enabled) {
            favoriteDao.insert(FavoriteEntity(flightId, now().truncatedTo(ChronoUnit.SECONDS).toString()))
        } else {
            favoriteDao.delete(flightId)
        }
    }

    override suspend fun clearSearchCache() {
        flightDao.clearSearchCache()
    }

    override suspend fun refresh(query: SearchQuery, force: Boolean): RefreshResult =
        locks.getOrPut(query.key) { Mutex() }.withLock {
            val cached = flightDao.getSearch(query.key)
            val ageSeconds = cached?.let { now().epochSecond - Instant.parse(it.fetchedAt).epochSecond }
            if (!force && ageSeconds != null && ageSeconds in 0 until CACHE_TTL_SECONDS) {
                return@withLock RefreshResult.UsedCache
            }
            if (force) {
                val elapsed = lastForcedAt[query.key]?.let { monotonicMillis() - it }
                if (elapsed != null && elapsed in 0 until FORCE_COOLDOWN_MILLIS) {
                    return@withLock RefreshResult.Failed("Подождите 15 секунд перед обновлением")
                }
                lastForcedAt[query.key] = monotonicMillis()
            }
            try {
                val response = network.searchFlights(query, force)
                val result = SerpApiMapper.toSearchResult(response, query, now(), airports.airportLookup())
                flightDao.applySearch(
                    search = result.toSearchEntity(query),
                    flights = result.flights.map { it.toEntity() },
                    amenities = result.flights.flatMap { it.toAmenityEntities() },
                    priceHistory = result.toPriceHistoryEntities(),
                )
                RefreshResult.Updated
            } catch (e: CancellationException) {
                throw e
            } catch (e: FlightSourceException) {
                RefreshResult.Failed(e.error.userMessage())
            } catch (e: Exception) {
                RefreshResult.Failed("Не удалось обновить. Проверьте подключение; сохранённые данные доступны")
            }
        }

    companion object {
        const val CACHE_TTL_SECONDS = 15 * 60L
        const val FORCE_COOLDOWN_MILLIS = 15_000L
    }
}
