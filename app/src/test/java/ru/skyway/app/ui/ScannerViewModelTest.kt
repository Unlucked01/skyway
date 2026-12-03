package ru.skyway.app.ui

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.skyway.app.model.ImportResult
import ru.skyway.app.model.TripCodec
import ru.skyway.app.testing.FakeQrImageReader
import ru.skyway.app.testing.FakeTripRepository
import ru.skyway.app.testing.Fixtures
import ru.skyway.app.testing.MainDispatcherRule
import ru.skyway.app.ui.scanner.ScannerEffect
import ru.skyway.app.ui.scanner.ScannerEvent
import ru.skyway.app.ui.scanner.ScannerViewModel

class ScannerViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val trips = FakeTripRepository()
    private val savedStateHandle = SavedStateHandle()
    private val payload = TripCodec.encode(Fixtures.trip)

    private fun viewModel() = ScannerViewModel(trips, FakeQrImageReader(), savedStateHandle)

    @Test
    fun validCodeShowsPreviewWithoutTouchingRoom() {
        val viewModel = viewModel()
        viewModel.onEvent(ScannerEvent.StartScanning)

        viewModel.onEvent(ScannerEvent.CodeDetected(payload))

        val state = viewModel.uiState.value
        assertEquals(Fixtures.trip.tripId, state.preview?.tripId)
        assertEquals(false, state.isScanning)
        assertTrue(trips.imported.isEmpty())
    }

    @Test
    fun previewSurvivesProcessDeath() {
        viewModel().onEvent(ScannerEvent.CodeDetected(payload))
        assertNotNull(viewModel().uiState.value.preview)
    }

    @Test
    fun foreignCodeIsRejected() {
        val viewModel = viewModel()
        viewModel.onEvent(ScannerEvent.CodeDetected("https://example.com".toByteArray()))
        assertNull(viewModel.uiState.value.preview)
        assertNotNull(viewModel.uiState.value.error)
    }

    @Test
    fun importOpensTripAndClearsPreview() = runTest {
        val viewModel = viewModel()
        viewModel.onEvent(ScannerEvent.CodeDetected(payload))

        viewModel.onEvent(ScannerEvent.ImportClicked)

        // A decoded code first asks for a haptic confirmation, then import opens the trip.
        assertEquals(
            listOf(ScannerEffect.CodeFound, ScannerEffect.OpenTrip(Fixtures.trip.tripId)),
            viewModel.effects.take(2).toList(),
        )
        assertEquals(1, trips.imported.size)
        assertNull(viewModel.uiState.value.preview)
    }

    @Test
    fun duplicateImportExplainsAndOpensExisting() = runTest {
        trips.importResult = { ImportResult.Duplicate("existing") }
        val viewModel = viewModel()
        viewModel.onEvent(ScannerEvent.CodeDetected(payload))

        viewModel.onEvent(ScannerEvent.ImportClicked)

        assertEquals(
            listOf(ScannerEffect.CodeFound, ScannerEffect.ShowMessage("Поездка уже добавлена"), ScannerEffect.OpenTrip("existing")),
            viewModel.effects.take(3).toList(),
        )
    }

    @Test
    fun firstImportedTripAsksForNotifications() = runTest {
        trips.importResult = { ImportResult.Saved(it.tripId, isFirstTrip = true) }
        val viewModel = viewModel()
        viewModel.onEvent(ScannerEvent.CodeDetected(payload))

        viewModel.onEvent(ScannerEvent.ImportClicked)

        assertEquals(
            listOf(
                ScannerEffect.CodeFound,
                ScannerEffect.RequestNotificationPermission,
                ScannerEffect.OpenTrip(Fixtures.trip.tripId),
            ),
            viewModel.effects.take(3).toList(),
        )
    }

    @Test
    fun cancelledPickerResumesCamera() {
        val viewModel = viewModel()
        viewModel.onEvent(ScannerEvent.StartScanning)
        viewModel.onEvent(ScannerEvent.ImagePickerOpened)
        assertEquals(false, viewModel.uiState.value.isScanning)

        viewModel.onEvent(ScannerEvent.ImagePicked(null))

        assertEquals(true, viewModel.uiState.value.isScanning)
    }

    @Test
    fun pickedImageDecodesQrOnPureJvm() = runTest {
        val reader = FakeQrImageReader { payload }
        val viewModel = ScannerViewModel(trips, reader, savedStateHandle)

        viewModel.onEvent(ScannerEvent.ImagePicked("content://media/picker/qr.png"))

        assertEquals(Fixtures.trip.tripId, viewModel.uiState.value.preview?.tripId)
        assertEquals(ScannerEffect.CodeFound, viewModel.effects.first())
    }
}
