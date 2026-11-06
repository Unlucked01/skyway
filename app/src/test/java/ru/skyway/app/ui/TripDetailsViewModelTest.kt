package ru.skyway.app.ui

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.skyway.app.model.IMPORT_SOURCE_QR
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.sharing.TripImageExporter
import ru.skyway.app.testing.FakeFlightRepository
import ru.skyway.app.testing.FakeTripRepository
import ru.skyway.app.testing.Fixtures
import ru.skyway.app.testing.MainDispatcherRule
import ru.skyway.app.testing.keepCollecting
import ru.skyway.app.ui.trip.CachedPrice
import ru.skyway.app.ui.trip.TripDetailsEffect
import ru.skyway.app.ui.trip.TripDetailsEvent
import ru.skyway.app.ui.trip.TripDetailsUiState
import ru.skyway.app.ui.trip.TripDetailsViewModel

class TripDetailsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    // Bitmaps need Android; the ViewModel must tolerate a missing QR image.
    private class NoBitmapExporter : TripImageExporter {
        override suspend fun qrImage(trip: SavedTrip): ImageBitmap = error("no bitmap on JVM")
        override suspend fun exportForSharing(trip: SavedTrip): Uri = error("not used")
        override suspend fun saveTo(trip: SavedTrip, target: Uri) = Unit
    }

    private val trips = FakeTripRepository()
    private val flights = FakeFlightRepository()
    private val trip = Fixtures.trip

    private fun viewModel() = TripDetailsViewModel(trip.tripId, trips, flights, NoBitmapExporter())

    private fun TripDetailsViewModel.content() = uiState.value as TripDetailsUiState.Content

    @Test
    fun exposesSnapshotAndCurrentCachedPrice() = runTest {
        trips.trips.value = listOf(trip.copy(importSource = IMPORT_SOURCE_QR))
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        assertNull("flight not cached", viewModel.content().latestPrice)
        assertTrue(viewModel.content().isImported)
        assertEquals(trip.createdAt, viewModel.content().createdAt)
        assertNull(viewModel.content().qr)

        flights.putSearch(Fixtures.query, listOf(trip.flight.copy(priceMinor = 1_179_500, fetchedAt = "2026-11-06T08:00:00Z")))

        assertEquals(CachedPrice(1_179_500, "2026-11-06T08:00:00Z"), viewModel.content().latestPrice)
        assertEquals(-55_000L, viewModel.content().priceChangeMinor)
        assertEquals("snapshot is untouched", 1_234_500L, viewModel.content().trip.flight.priceMinor)
    }

    @Test
    fun deleteNavigatesBackAndSaveAsksForDestination() = runTest {
        trips.trips.value = listOf(trip)
        val viewModel = viewModel()
        keepCollecting(viewModel.uiState)

        viewModel.onEvent(TripDetailsEvent.SaveImage)
        val pick = viewModel.effects.first() as TripDetailsEffect.PickImageDestination
        assertEquals("skyway-CDG-FRA-AF123.png", pick.suggestedName)

        viewModel.onEvent(TripDetailsEvent.DeleteConfirmed)
        assertEquals(TripDetailsEffect.NavigateBack, viewModel.effects.first())
        assertEquals(TripDetailsUiState.NotFound, viewModel.uiState.value)
    }
}
