package ru.skyway.app.di

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import ru.skyway.app.BuildConfig
import ru.skyway.app.data.local.RoomTransactionRunner
import ru.skyway.app.data.local.SkyWayDatabase
import ru.skyway.app.data.remote.FlightNetworkDataSource
import ru.skyway.app.data.remote.TravelpayoutsNetworkDataSource
import ru.skyway.app.data.remote.TravelpayoutsService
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
import ru.skyway.app.notifications.AndroidDepartureNotificationDisplayer
import ru.skyway.app.notifications.DepartureNotificationDisplayer
import ru.skyway.app.notifications.WorkManagerTripReminderScheduler
import ru.skyway.app.scanner.MlKitQrImageReader
import ru.skyway.app.scanner.QrImageReader
import ru.skyway.app.sharing.AndroidExternalAppLauncher
import ru.skyway.app.sharing.AndroidTripImageExporter
import ru.skyway.app.sharing.ExternalAppLauncher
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
    val externalAppLauncher: ExternalAppLauncher
    val notificationDisplayer: DepartureNotificationDisplayer
}

class DefaultAppContainer(context: Context) : AppContainer {
    private val appContext = context.applicationContext

    val database: SkyWayDatabase by lazy { SkyWayDatabase.build(appContext) }

    private val travelpayoutsService: TravelpayoutsService by lazy {
        val client = OkHttpClient.Builder()
            .callTimeout(35, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
        Retrofit.Builder()
            .baseUrl(TravelpayoutsService.BASE_URL)
            .client(client)
            .addConverterFactory(Wire.json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(TravelpayoutsService::class.java)
    }

    private val flightNetworkDataSource: FlightNetworkDataSource by lazy {
        TravelpayoutsNetworkDataSource(
            service = travelpayoutsService,
            apiToken = BuildConfig.TRAVELPAYOUTS_API_TOKEN,
        )
    }

    override val airportRepository: AirportRepository by lazy {
        RoomAirportRepository(dao = database.airportDao()) {
            val text = appContext.assets.open("airports.json").bufferedReader().use { it.readText() }
            Wire.json.decodeFromString<List<Airport>>(text)
        }
    }

    override val flightRepository: FlightRepository by lazy {
        OfflineFirstFlightRepository(
            flightDao = database.flightDao(),
            favoriteDao = database.favoriteDao(),
            network = flightNetworkDataSource,
            airports = airportRepository,
        )
    }

    override val notificationDisplayer: DepartureNotificationDisplayer by lazy {
        AndroidDepartureNotificationDisplayer(appContext)
    }

    override val tripRepository: TripRepository by lazy {
        RoomTripRepository(
            tripDao = database.tripDao(),
            flightDao = database.flightDao(),
            transactions = RoomTransactionRunner(database),
            reminders = WorkManagerTripReminderScheduler(appContext, notificationDisplayer),
        )
    }

    override val settingsRepository: SettingsRepository by lazy { DataStoreSettingsRepository(appContext) }

    override val tripImageExporter: TripImageExporter by lazy { AndroidTripImageExporter(appContext) }

    override val qrImageReader: QrImageReader by lazy { MlKitQrImageReader(appContext) }

    override val externalAppLauncher: ExternalAppLauncher by lazy { AndroidExternalAppLauncher(appContext) }
}
