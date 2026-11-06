package ru.skyway.app.di

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import ru.skyway.app.BuildConfig
import ru.skyway.app.data.local.SkyWayDatabase
import ru.skyway.app.data.remote.SerpApiNetworkDataSource
import ru.skyway.app.data.remote.SerpApiService
import ru.skyway.app.data.repository.AirportRepository
import ru.skyway.app.data.repository.FlightRepository
import ru.skyway.app.data.repository.OfflineFirstFlightRepository
import ru.skyway.app.data.repository.RoomAirportRepository
import ru.skyway.app.data.repository.RoomTripRepository
import ru.skyway.app.data.repository.TripRepository
import ru.skyway.app.data.settings.DataStoreSettingsRepository
import ru.skyway.app.data.settings.SettingsRepository
import ru.skyway.app.model.Airport
import ru.skyway.app.model.Wire
import ru.skyway.app.notifications.WorkManagerTripReminderScheduler
import ru.skyway.app.scanner.MlKitQrImageReader
import ru.skyway.app.scanner.QrImageReader
import ru.skyway.app.sharing.AndroidTripImageExporter
import ru.skyway.app.sharing.TripImageExporter
import java.util.concurrent.TimeUnit

/** Manual DI: the single place where app-wide dependencies are created. */
interface AppContainer {
    val airportRepository: AirportRepository
    val flightRepository: FlightRepository
    val tripRepository: TripRepository
    val settingsRepository: SettingsRepository
    val tripImageExporter: TripImageExporter
    val qrImageReader: QrImageReader
}

class DefaultAppContainer(context: Context) : AppContainer {
    private val appContext = context.applicationContext

    val database: SkyWayDatabase by lazy { SkyWayDatabase.build(appContext) }

    private val serpApiService: SerpApiService by lazy {
        val client = OkHttpClient.Builder()
            .callTimeout(35, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
        Retrofit.Builder()
            .baseUrl(SerpApiService.BASE_URL)
            .client(client)
            .addConverterFactory(Wire.json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(SerpApiService::class.java)
    }

    override val airportRepository: AirportRepository by lazy {
        RoomAirportRepository(database.airportDao()) {
            val text = appContext.assets.open("airports.json").bufferedReader().use { it.readText() }
            Wire.json.decodeFromString<List<Airport>>(text)
        }
    }

    override val flightRepository: FlightRepository by lazy {
        OfflineFirstFlightRepository(
            flightDao = database.flightDao(),
            favoriteDao = database.favoriteDao(),
            network = SerpApiNetworkDataSource(serpApiService, BuildConfig.SERPAPI_API_KEY),
            airports = airportRepository,
        )
    }

    override val tripRepository: TripRepository by lazy {
        RoomTripRepository(database, reminders = WorkManagerTripReminderScheduler(appContext))
    }

    override val settingsRepository: SettingsRepository by lazy { DataStoreSettingsRepository(appContext) }

    override val tripImageExporter: TripImageExporter by lazy { AndroidTripImageExporter(appContext) }

    override val qrImageReader: QrImageReader by lazy { MlKitQrImageReader(appContext) }
}
