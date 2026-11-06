package ru.skyway.app

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.swipeLeft
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import ru.skyway.app.data.local.FavoriteEntity
import ru.skyway.app.data.local.SearchEntity
import ru.skyway.app.data.local.toAmenityEntities
import ru.skyway.app.data.local.toEntity
import ru.skyway.app.di.DefaultAppContainer
import ru.skyway.app.model.Airport
import ru.skyway.app.model.Flight
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.TripCodec
import ru.skyway.app.model.Wire
import ru.skyway.app.scanner.MlKitQrImageReader
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

class SkyWayAcceptanceTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    // Granted up front so the first saved trip does not open the system dialog over the test.
    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS))
        .around(compose)

    private val container get() = (compose.activity.application as SkyWayApplication).container as DefaultAppContainer

    @Before
    fun clearDatabase() = runBlocking {
        val database = container.database
        database.clearAllTables()
        // The airport repository seeds once per process; restore the reference rows ourselves.
        val reference = compose.activity.assets.open("airports.json").bufferedReader().use { it.readText() }
        database.airportDao().upsert(Wire.json.decodeFromString<List<Airport>>(reference).map { it.toEntity() })
    }

    /** The fixture flight moved to a future date so it is an upcoming trip whenever the test runs. */
    private fun fixtureFlight(): Flight {
        val text = InstrumentationRegistry.getInstrumentation().context.assets
            .open("search-valid.json").bufferedReader().use { it.readText() }
        val root = Wire.json.parseToJsonElement(text).jsonObject
        val flight = Wire.json.decodeFromJsonElement<List<Flight>>(root.getValue("flights")).first()
        val departure = Instant.now().plus(Duration.ofDays(10)).truncatedTo(ChronoUnit.HOURS)
        val departureUtc = departure.toString()
        return flight.copy(
            flightId = TripCodec.flightId(flight.flightNumber, flight.origin.iata, flight.destination.iata, departureUtc),
            departureUtc = departureUtc,
            arrivalUtc = departure.plus(Duration.ofMinutes(flight.durationMinutes.toLong())).toString(),
        )
    }

    /** Puts the flight into Room as if a search had fetched it, and marks it favourite. */
    private fun seedFavorite(flight: Flight) = runBlocking {
        val query = SearchQuery(flight.origin.iata, flight.destination.iata, flight.departureUtc.take(10))
        val search = SearchEntity(query.key, query.origin, query.destination, query.date, flight.fetchedAt, 0, null, null, null, null)
        val database = container.database
        database.flightDao().applySearch(search, listOf(flight.toEntity()), flight.toAmenityEntities())
        database.favoriteDao().insert(FavoriteEntity(flight.flightId, flight.fetchedAt))
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun pressBack() {
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun navigationSaveAndDuplicate() {
        seedFavorite(fixtureFlight())
        compose.onNodeWithText("Избранное").performClick()
        waitForText("Air France", substring = true)
        compose.onAllNodesWithText("Air France", substring = true).onFirst().performClick()
        compose.onNodeWithText("Сохранить в поездки").performClick()
        compose.onNodeWithText("Сохранить", substring = false).performClick()
        try {
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription("QR плана поездки SkyWay").fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            compose.onRoot().printToLog("SkyTree")
            throw e
        }
        compose.onNodeWithText("План, билет не куплен").assertIsDisplayed()
        // Details screens hide the bottom bar: back to the favourites tab first.
        pressBack()
        pressBack()
        compose.onNodeWithText("Поездки").performClick()
        waitForText("AF123", substring = true)
        compose.activityRule.scenario.recreate()
        waitForText("AF123", substring = true)
    }

    @Test
    fun swipeDeletesTripAndUndoRestoresIt() {
        val flight = fixtureFlight()
        seedFavorite(flight)
        runBlocking { container.tripRepository.save(container.flightRepository.observeFlight(flight.flightId).first()!!) }
        compose.onNodeWithText("Поездки").performClick()
        waitForText("AF123", substring = true)

        compose.onAllNodesWithText("AF123", substring = true).onFirst().performTouchInput { swipeLeft() }
        waitForText("Поездка удалена")
        compose.waitUntil(5_000) { runBlocking { container.tripRepository.observeTrips().first().isEmpty() } }

        compose.onNodeWithText("Отменить").performClick()
        compose.waitUntil(5_000) { runBlocking { container.tripRepository.observeTrips().first().size == 1 } }
        waitForText("AF123", substring = true)
    }

    @Test
    fun exportedImageIsReadableByMlKit() = runBlocking {
        val trip = SavedTrip("12345678-1234-1234-1234-123456789abc", fixtureFlight(), "2026-11-05T00:00:00Z")
        val uri = container.tripImageExporter.exportForSharing(trip)
        val restored = TripCodec.decode(MlKitQrImageReader(compose.activity).read(uri))
        assertArrayEquals(TripCodec.encode(trip), TripCodec.encode(restored))
        assertEquals("content", uri.scheme)
    }

    /** Expects CAMERA not granted (fresh install or `pm revoke ru.skyway.app android.permission.CAMERA`). */
    @Test
    fun scannerWorksWithoutCameraPermission() {
        compose.onNodeWithText("Сканер").performClick()
        compose.onNodeWithText("Выбрать изображение").assertIsDisplayed()
        compose.onNodeWithText("Разрешить камеру").assertIsDisplayed()
    }
}
