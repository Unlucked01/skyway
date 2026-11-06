package ru.skyway.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import ru.skyway.app.data.local.FavoriteRow
import ru.skyway.app.model.*
import ru.skyway.app.scanner.readQrImage
import ru.skyway.app.sharing.exportTrip

class SkyWayAcceptanceTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private fun fixture():SearchResponse = Wire.json.decodeFromString(InstrumentationRegistry.getInstrumentation().context.assets.open("search-valid.json").bufferedReader().use{it.readText()})
    @Test fun navigationSaveAndDuplicate() {
        val app=compose.activity.application as SkyWayApplication
        val flight=fixture().flights.first()
        runBlocking {app.database.dao().applySearch(fixture());app.database.dao().addFavorite(FavoriteRow(flight.flightId))}
        compose.onNodeWithText("Избранное").performClick()
        compose.waitUntil(10000){compose.onAllNodesWithText("Air France").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Air France").performClick()
        compose.onNodeWithText("Сохранить рейс").performScrollTo().performClick()
        compose.onNodeWithText("Сохранить",substring=false).performClick()
        try {compose.waitUntil(10000){compose.onAllNodesWithContentDescription("QR плана поездки SkyWay").fetchSemanticsNodes().isNotEmpty()}}
        catch(e:Exception) {compose.onRoot().printToLog("SkyTree");throw e}
        compose.onNodeWithText("План поездки. Билет не приобретён").assertExists()
        compose.onNodeWithText("Мои поездки").performClick()
        compose.onNodeWithText("Air France").assertExists()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10000){compose.onAllNodesWithText("Air France").fetchSemanticsNodes().isNotEmpty()}
    }
    @Test fun exportedImageIsReadableByMlKit() = runBlocking {
        val app=compose.activity.application as SkyWayApplication
        val trip=SavedTrip("12345678-1234-1234-1234-123456789abc",fixture().flights.first(),"2026-11-05T00:00:00Z")
        val uri=exportTrip(app,trip)
        val restored=TripCodec.decode(readQrImage(app,uri))
        assertArrayEquals(TripCodec.encode(trip),TripCodec.encode(restored))
        assertEquals("content",uri.scheme)
    }
    @Test fun scannerWorksWithoutCameraPermission() {
        compose.onNodeWithText("Сканер").performClick()
        compose.onNodeWithText("Выбрать изображение").assertExists()
        compose.onNodeWithText("Разрешить камеру").assertExists()
    }
}
