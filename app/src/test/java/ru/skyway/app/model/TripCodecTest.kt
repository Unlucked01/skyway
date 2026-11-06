package ru.skyway.app.model

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class TripCodecTest {
    private val response = Wire.json.decodeFromString<SearchResponse>(javaClass.getResource("/search-valid.json")!!.readText())
    private val trip get() = SavedTrip("12345678-1234-1234-1234-123456789abc", response.flights.first(), "2026-11-05T00:00:00Z")
    @Test fun sharedContractAndRoundTrip() {
        assertEquals(1234500L, trip.flight.priceMinor)
        assertEquals("2026-11-19T09:00:00Z", trip.flight.departureUtc)
        val encoded = TripCodec.encode(trip)
        assertArrayEquals(encoded, TripCodec.encode(TripCodec.decode(encoded)))
        assertNull(TripCodec.decode(encoded).flight.providerObservedAt)
    }
    @Test fun invalidSizeVersionAndPriceRejected() {
        for (bytes in listOf(ByteArray(2049), "{}".toByteArray(), String(TripCodec.encode(trip)).replace("\"version\":1", "\"version\":2").toByteArray())) {
            assertTrue(runCatching { TripCodec.decode(bytes) }.isFailure)
        }
        assertTrue(runCatching { TripCodec.encode(trip.copy(flight = trip.flight.copy(priceMinor = -1))) }.isFailure)
        assertTrue(runCatching { TripCodec.encode(trip.copy(flight = trip.flight.copy(airline = "я".repeat(49)))) }.isFailure)
    }
    @Test fun tamperedIdentityRejected() {
        val altered = String(TripCodec.encode(trip)).replace(trip.flight.flightId, "0".repeat(64))
        assertTrue(runCatching { TripCodec.decode(altered.toByteArray()) }.isFailure)
    }
    @Test fun boundaryUnicodeRoundTrip() {
        val f = trip.flight.copy(airline="я".repeat(48), origin=trip.flight.origin.copy(city="я".repeat(48)),
            destination=trip.flight.destination.copy(city="ю".repeat(48)), baggage="я".repeat(64))
        val bytes=TripCodec.encode(trip.copy(flight=f))
        assertTrue(bytes.size<=2048)
        assertArrayEquals(bytes,TripCodec.encode(TripCodec.decode(bytes)))
    }
    @Test fun durationMustAgreeWithWireTimestamps() {
        assertTrue(runCatching { TripCodec.encode(trip.copy(flight=trip.flight.copy(durationMinutes=1))) }.isFailure)
    }
}
