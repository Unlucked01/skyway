package ru.skyway.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AirportEntity::class,
        FlightEntity::class,
        FlightAmenityEntity::class,
        SearchEntity::class,
        SearchResultEntity::class,
        PriceHistoryEntity::class,
        FavoriteEntity::class,
        TripEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class SkyWayDatabase : RoomDatabase() {
    abstract fun airportDao(): AirportDao
    abstract fun flightDao(): FlightDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun tripDao(): TripDao

    companion object {
        fun build(context: Context): SkyWayDatabase =
            Room.databaseBuilder(context, SkyWayDatabase::class.java, "skyway.db")
                // Lab project without shipped users: v1 stored JSON blobs, so no migration is kept.
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
