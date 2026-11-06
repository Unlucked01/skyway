package ru.skyway.app.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.encodeToString
import ru.skyway.app.model.*

@Entity(tableName="flights") data class FlightRow(@PrimaryKey val id:String,val json:String)
@Entity(tableName="searches") data class SearchRow(@PrimaryKey val key:String,val fetchedAt:String)
@Entity(tableName="results",primaryKeys=["searchKey","flightId"]) data class ResultRow(val searchKey:String,val flightId:String)
@Entity(tableName="favorites") data class FavoriteRow(@PrimaryKey val flightId:String)
@Entity(tableName="trips",indices=[Index(value=["flightId"],unique=true)]) data class TripRow(@PrimaryKey val id:String,val flightId:String,val json:String)

@Dao abstract class SkyWayDao {
    @Query("SELECT f.* FROM flights f INNER JOIN results r ON f.id=r.flightId WHERE r.searchKey=:key") abstract fun searchFlights(key:String):Flow<List<FlightRow>>
    @Query("SELECT * FROM searches WHERE `key`=:key") abstract fun searchMeta(key:String):Flow<SearchRow?>
    @Query("SELECT * FROM searches WHERE `key`=:key") abstract suspend fun getSearch(key:String):SearchRow?
    @Query("SELECT * FROM flights WHERE id=:id") abstract fun observeFlight(id:String):Flow<FlightRow?>
    @Query("SELECT * FROM flights WHERE id=:id") abstract suspend fun getFlight(id:String):FlightRow?
    @Query("SELECT f.* FROM flights f INNER JOIN favorites v ON f.id=v.flightId") abstract fun favorites():Flow<List<FlightRow>>
    @Insert(onConflict=OnConflictStrategy.REPLACE) abstract suspend fun insertFlights(rows:List<FlightRow>)
    @Insert(onConflict=OnConflictStrategy.REPLACE) abstract suspend fun insertSearch(row:SearchRow)
    @Insert(onConflict=OnConflictStrategy.REPLACE) abstract suspend fun insertResults(rows:List<ResultRow>)
    @Query("DELETE FROM results WHERE searchKey=:key") abstract suspend fun clearResults(key:String)
    @Insert(onConflict=OnConflictStrategy.IGNORE) abstract suspend fun addFavorite(row:FavoriteRow)
    @Query("DELETE FROM favorites WHERE flightId=:id") abstract suspend fun removeFavorite(id:String)
    @Query("SELECT * FROM trips") abstract fun trips():Flow<List<TripRow>>
    @Query("SELECT * FROM trips WHERE id=:id") abstract fun observeTrip(id:String):Flow<TripRow?>
    @Query("SELECT * FROM trips WHERE id=:id OR flightId=:flightId LIMIT 1") abstract suspend fun findTrip(id:String,flightId:String):TripRow?
    @Insert abstract suspend fun insertTrip(row:TripRow)
    @Query("DELETE FROM trips WHERE id=:id") abstract suspend fun deleteTrip(id:String)
    @Transaction open suspend fun applySearch(response:SearchResponse) {
        insertFlights(response.flights.map { FlightRow(it.flightId,Wire.json.encodeToString(it)) })
        clearResults(response.searchKey)
        insertResults(response.flights.map { ResultRow(response.searchKey,it.flightId) })
        insertSearch(SearchRow(response.searchKey,response.fetchedAt))
    }
}
@Database(entities=[FlightRow::class,SearchRow::class,ResultRow::class,FavoriteRow::class,TripRow::class],version=1,exportSchema=true)
abstract class SkyWayDatabase:RoomDatabase() { abstract fun dao():SkyWayDao }
