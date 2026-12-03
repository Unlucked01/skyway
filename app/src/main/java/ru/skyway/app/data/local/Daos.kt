package ru.skyway.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AirportDao {
    @Query("SELECT * FROM airports ORDER BY city")
    fun observeAll(): Flow<List<AirportEntity>>

    @Query("SELECT * FROM airports")
    suspend fun getAll(): List<AirportEntity>

    @Upsert
    suspend fun upsert(airports: List<AirportEntity>)
}

@Dao
abstract class FlightDao {
    @Transaction
    @Query(
        """
        SELECT f.* FROM flights f
        INNER JOIN search_results r ON r.flightId = f.flightId
        WHERE r.searchKey = :searchKey
        ORDER BY r.position
        """,
    )
    abstract fun observeSearchResults(searchKey: String): Flow<List<FlightWithAirports>>

    @Transaction
    @Query("SELECT * FROM searches WHERE searchKey = :searchKey")
    abstract fun observeSearchSnapshot(searchKey: String): Flow<SearchWithDetails?>

    @Query("SELECT * FROM searches WHERE searchKey = :searchKey")
    abstract fun observeSearch(searchKey: String): Flow<SearchEntity?>

    @Query("SELECT * FROM searches WHERE searchKey = :searchKey")
    abstract suspend fun getSearch(searchKey: String): SearchEntity?

    @Transaction
    @Query("SELECT * FROM flights WHERE flightId = :flightId")
    abstract fun observeFlight(flightId: String): Flow<FlightWithAirports?>

    @Transaction
    @Query("SELECT * FROM flights WHERE flightId = :flightId")
    abstract suspend fun getFlight(flightId: String): FlightWithAirports?

    @Query("SELECT * FROM price_history WHERE searchKey = :searchKey ORDER BY epochSecond")
    abstract fun observePriceHistory(searchKey: String): Flow<List<PriceHistoryEntity>>

    /** Newest searches with the cheapest offer each returned (null for an empty result). */
    @Query(
        """
        SELECT s.originIata, s.destinationIata, s.date, s.fetchedAt, MIN(f.priceMinor) AS lowestPriceMinor
        FROM searches s
        LEFT JOIN search_results r ON r.searchKey = s.searchKey
        LEFT JOIN flights f ON f.flightId = r.flightId
        GROUP BY s.searchKey
        ORDER BY s.fetchedAt DESC
        LIMIT :limit
        """,
    )
    abstract fun observeRecentSearches(limit: Int): Flow<List<RecentSearchRow>>

    // Searches cascade to search_results and price_history.
    @Query("DELETE FROM searches")
    abstract suspend fun deleteAllSearches()

    // Favourite flights stay: favorites reference flights with CASCADE.
    @Query("DELETE FROM flights WHERE flightId NOT IN (SELECT flightId FROM favorites)")
    abstract suspend fun deleteUnreferencedFlights()

    /** Drops cached searches; favourites (and trips, which are snapshots) survive. */
    @Transaction
    open suspend fun clearSearchCache() {
        deleteAllSearches()
        deleteUnreferencedFlights()
    }

    /** Cached flights of the same route on neighbouring dates (excluding [excludeDate]). */
    @Transaction
    @Query(
        """
        SELECT f.* FROM flights f
        INNER JOIN search_results r ON r.flightId = f.flightId
        INNER JOIN searches s ON s.searchKey = r.searchKey
        WHERE s.originIata = :originIata AND s.destinationIata = :destinationIata
            AND s.date BETWEEN :fromDate AND :toDate
            AND s.date != :excludeDate
        ORDER BY s.date, r.position
        """,
    )
    abstract fun observeNearbyFlights(
        originIata: String,
        destinationIata: String,
        fromDate: String,
        toDate: String,
        excludeDate: String,
    ): Flow<List<FlightWithAirports>>

    /** Cached dates of one route in [fromDate, toDate] with the cheapest offer of each. */
    @Query(
        """
        SELECT s.date AS date, MIN(f.priceMinor) AS lowestPriceMinor
        FROM searches s
        LEFT JOIN search_results r ON r.searchKey = s.searchKey
        LEFT JOIN flights f ON f.flightId = r.flightId
        WHERE s.originIata = :originIata AND s.destinationIata = :destinationIata
            AND s.date BETWEEN :fromDate AND :toDate
        GROUP BY s.searchKey
        ORDER BY s.date
        """,
    )
    abstract fun observeCachedDates(
        originIata: String,
        destinationIata: String,
        fromDate: String,
        toDate: String,
    ): Flow<List<DatePriceRow>>

    // Upsert (not REPLACE): REPLACE deletes the row first and would cascade to favorites.
    @Upsert
    abstract suspend fun upsertFlights(flights: List<FlightEntity>)

    @Query("DELETE FROM flight_amenities WHERE flightId IN (:flightIds)")
    abstract suspend fun clearAmenities(flightIds: List<String>)

    @Insert
    abstract suspend fun insertAmenities(amenities: List<FlightAmenityEntity>)

    @Upsert
    abstract suspend fun upsertSearch(search: SearchEntity)

    @Query("DELETE FROM search_results WHERE searchKey = :searchKey")
    abstract suspend fun clearResults(searchKey: String)

    @Insert
    abstract suspend fun insertResults(results: List<SearchResultEntity>)

    @Query("DELETE FROM price_history WHERE searchKey = :searchKey")
    abstract suspend fun clearPriceHistory(searchKey: String)

    @Insert
    abstract suspend fun insertPriceHistory(points: List<PriceHistoryEntity>)

    /** Atomically replaces everything one search fetch produced. */
    @Transaction
    open suspend fun applySearch(
        search: SearchEntity,
        flights: List<FlightEntity>,
        amenities: List<FlightAmenityEntity> = emptyList(),
        priceHistory: List<PriceHistoryEntity> = emptyList(),
    ) {
        upsertFlights(flights)
        if (flights.isNotEmpty()) clearAmenities(flights.map { it.flightId })
        insertAmenities(amenities)
        upsertSearch(search)
        clearResults(search.searchKey)
        insertResults(
            flights.mapIndexed { index, flight -> SearchResultEntity(search.searchKey, flight.flightId, index) },
        )
        clearPriceHistory(search.searchKey)
        insertPriceHistory(priceHistory)
    }
}

@Dao
interface FavoriteDao {
    @Transaction
    @Query(
        """
        SELECT f.* FROM flights f
        INNER JOIN favorites v ON v.flightId = f.flightId
        ORDER BY v.addedAt DESC
        """,
    )
    fun observeFavoriteFlights(): Flow<List<FlightWithAirports>>

    @Query("SELECT flightId FROM favorites")
    fun observeFavoriteIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE flightId = :flightId")
    suspend fun delete(flightId: String)
}

@Dao
interface TripDao {
    @Query("SELECT * FROM trips ORDER BY departureUtc")
    fun observeAll(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE tripId = :tripId")
    fun observe(tripId: String): Flow<TripEntity?>

    @Query("SELECT * FROM trips WHERE departureUtc >= :nowUtc ORDER BY departureUtc LIMIT 1")
    fun observeNext(nowUtc: String): Flow<TripEntity?>

    @Query("SELECT * FROM trips WHERE tripId = :tripId OR flightId = :flightId LIMIT 1")
    suspend fun findByIdOrFlight(tripId: String, flightId: String): TripEntity?

    @Query("SELECT * FROM trips WHERE tripId = :tripId")
    suspend fun get(tripId: String): TripEntity?

    @Query("SELECT COUNT(*) FROM trips")
    suspend fun count(): Int

    @Insert
    suspend fun insert(trip: TripEntity)

    @Query("DELETE FROM trips WHERE tripId = :tripId")
    suspend fun delete(tripId: String)
}
