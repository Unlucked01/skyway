package ru.skyway.app.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.skyway.app.testing.Fixtures

class TripCodecTest {
    private val trip get() = Fixtures.trip

    @Test
    fun sharedContractAndRoundTrip() {
        assertEquals(1_234_500L, trip.flight.priceMinor)
        assertEquals("2026-11-19T09:00:00Z", trip.flight.departureUtc)
        val encoded = TripCodec.encode(trip)
        assertArrayEquals(encoded, TripCodec.encode(TripCodec.decode(encoded)))
        assertNull(TripCodec.decode(encoded).flight.providerObservedAt)
    }

    @Test
    fun payloadMatchesTripFixtureAndOmitsDisplayExtras() {
        val text = String(TripCodec.encode(trip), Charsets.UTF_8)
        val fixture = Wire.json.parseToJsonElement(Fixtures.read("/trip-valid.json"))
        assertEquals(fixture, Wire.json.parseToJsonElement(text))
        assertFalse("rich provider fields must not change the QR format", text.contains("airplane"))
    }

    @Test
    fun invalidSizeVersionAndPriceRejected() {
        val wrongVersion = String(TripCodec.encode(trip)).replace("\"version\":1", "\"version\":2").toByteArray()
        for (bytes in listOf(ByteArray(2049), "{}".toByteArray(), wrongVersion)) {
            assertTrue(runCatching { TripCodec.decode(bytes) }.isFailure)
        }
        assertTrue(runCatching { TripCodec.encode(trip.copy(flight = trip.flight.copy(priceMinor = -1))) }.isFailure)
        assertTrue(runCatching { TripCodec.encode(trip.copy(flight = trip.flight.copy(airline = "я".repeat(49)))) }.isFailure)
    }

    @Test
    fun tamperedIdentityRejected() {
        val altered = String(TripCodec.encode(trip)).replace(trip.flight.flightId, "0".repeat(64))
        assertTrue(runCatching { TripCodec.decode(altered.toByteArray()) }.isFailure)
    }

    @Test
    fun boundaryUnicodeRoundTrip() {
        val flight = trip.flight.copy(
            airline = "я".repeat(48),
            origin = trip.flight.origin.copy(city = "я".repeat(48)),
            destination = trip.flight.destination.copy(city = "ю".repeat(48)),
            baggage = "я".repeat(64),
        )
        val bytes = TripCodec.encode(trip.copy(flight = flight))
        assertTrue(bytes.size <= 2048)
        assertArrayEquals(bytes, TripCodec.encode(TripCodec.decode(bytes)))
    }

    @Test
    fun durationMustAgreeWithWireTimestamps() {
        assertTrue(runCatching { TripCodec.encode(trip.copy(flight = trip.flight.copy(durationMinutes = 1))) }.isFailure)
    }
}
