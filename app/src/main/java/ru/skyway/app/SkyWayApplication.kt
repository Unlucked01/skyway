package ru.skyway.app

import android.app.Application
import androidx.room.Room
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import ru.skyway.app.data.local.SkyWayDatabase
import ru.skyway.app.data.remote.FlightApi
import ru.skyway.app.data.repository.*
import ru.skyway.app.data.settings.ThemeRepository
import ru.skyway.app.model.*
import java.util.concurrent.TimeUnit

class SkyWayApplication:Application() {
    val database by lazy { Room.databaseBuilder(this,SkyWayDatabase::class.java,"skyway.db").build() }
    val airports:List<Airport> by lazy { Wire.json.decodeFromString(assets.open("airports.json").bufferedReader().use { it.readText() }) }
    val flights by lazy {
        val http=OkHttpClient.Builder().callTimeout(35,TimeUnit.SECONDS).retryOnConnectionFailure(false).build()
        val api=Retrofit.Builder().baseUrl(BuildConfig.API_BASE_URL).client(http)
            .addConverterFactory(Wire.json.asConverterFactory("application/json".toMediaType())).build().create(FlightApi::class.java)
        FlightRepository(database,api)
    }
    val trips by lazy { TripRepository(database) }
    val themes by lazy { ThemeRepository(this) }
}
