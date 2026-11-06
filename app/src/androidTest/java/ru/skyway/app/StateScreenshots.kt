package ru.skyway.app

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.ui.preview.PreviewData
import ru.skyway.app.ui.results.ResultsScreen
import ru.skyway.app.ui.results.ResultsUiState
import ru.skyway.app.ui.scanner.ScannerScreen
import ru.skyway.app.ui.scanner.ScannerUiState
import ru.skyway.app.ui.theme.SkyWayTheme
import java.io.File

/**
 * Full-screen captures of states the live app cannot reach without a SerpApi key or a camera
 * pointed at a QR (skeleton loading, "Найдена поездка" sheet). Uses the real stateless screens
 * with preview data; files go to the app's external files dir for `adb pull`.
 */
class StateScreenshots {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String, theme: ThemeMode, content: @Composable () -> Unit) {
        compose.setContent { SkyWayTheme(themeMode = theme) { content() } }
        compose.waitForIdle()
        // Lets the sheet finish sliding in; the shimmer keeps running, so no idle wait for it.
        compose.mainClock.advanceTimeBy(1_000)
        Thread.sleep(500)
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        val directory = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "screenshots")
        directory.mkdirs()
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val loading = ResultsUiState(
        query = SearchQuery("SVO", "IST", "2026-12-12"),
        originCity = "Москва",
        destinationCity = "Стамбул",
        isRefreshing = true,
    )

    @Test
    fun resultsSkeletonLight() = capture("results-loading", ThemeMode.LIGHT) { ResultsScreen(loading, onEvent = {}) }

    @Test
    fun resultsSkeletonDark() = capture("results-loading-dark", ThemeMode.DARK) { ResultsScreen(loading, onEvent = {}) }

    @Test
    fun scannerFoundLight() = capture("scanner-found", ThemeMode.LIGHT) { FoundSheet() }

    @Test
    fun scannerFoundDark() = capture("scanner-found-dark", ThemeMode.DARK) { FoundSheet() }

    @Composable
    private fun FoundSheet() {
        ScannerScreen(
            state = ScannerUiState(preview = PreviewData.trip),
            hasCameraPermission = true,
            onEvent = {},
            onScan = {},
            onPickImage = {},
            cameraContent = {},
        )
    }
}
