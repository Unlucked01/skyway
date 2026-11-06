package ru.skyway.app.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** QR payload format `skyway-saved-flight` v1. The wire format must stay stable. */
object TripCodec {
    private const val TYPE = "skyway-saved-flight"
    private const val VERSION = 1
    private const val MAX_BYTES = 2048

    private val keys = setOf(
        "type", "version", "tripId", "flightId", "flightNumber", "airline", "origin", "destination",
        "departureUtc", "arrivalUtc", "priceMinor", "currency", "baggage", "providerObservedAt",
        "fetchedAt", "createdAt",
    )
    private val envelopeKeys = setOf("type", "version", "tripId", "createdAt")
    private val timestampPattern = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z""")
    private val flightNumberPattern = Regex("[A-Z0-9]{2,16}")
    private val iataPattern = Regex("[A-Z]{3}")
    private val whitespace = Regex("\\s+")

    fun flightId(number: String, origin: String, destination: String, departureUtc: String): String {
        val normalizedNumber = number.replace(whitespace, "").uppercase()
        val canonical = Wire.json.encodeToString(listOf(normalizedNumber, origin, destination, departureUtc))
        return MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    fun validate(trip: SavedTrip) {
        require(UUID.fromString(trip.tripId).toString() == trip.tripId) { "Некорректный ID поездки" }
        val flight = trip.flight
        require(flight.currency == "RUB" && flight.priceMinor in 0..999_999_999_999L) { "Некорректная цена" }
        require(flightNumberPattern.matches(flight.flightNumber)) { "Некорректный номер рейса" }
        requireText(flight.airline, maxBytes = 96)
        flight.baggage?.let { requireText(it, maxBytes = 128) }
        for (airport in listOf(flight.origin, flight.destination)) {
            require(iataPattern.matches(airport.iata)) { "Некорректный код аэропорта" }
            requireText(airport.city, maxBytes = 96)
            requireText(airport.timezone, maxBytes = 64)
            require(airport.timezone.all { it.code < 128 }) { "Некорректный часовой пояс" }
            ZoneId.of(airport.timezone)
        }
        require(flight.origin.iata != flight.destination.iata) { "Аэропорты совпадают" }
        val seconds = Duration.between(parseTime(flight.departureUtc), parseTime(flight.arrivalUtc)).seconds
        require(
            seconds in 60..604_800 && seconds % 60 == 0L && flight.durationMinutes.toLong() == seconds / 60,
        ) { "Некорректная длительность рейса" }
        parseTime(flight.fetchedAt)
        flight.providerObservedAt?.let(::parseTime)
        parseTime(trip.createdAt)
        val expectedId = flightId(flight.flightNumber, flight.origin.iata, flight.destination.iata, flight.departureUtc)
        require(flight.flightId == expectedId) { "ID не соответствует маршруту" }
    }

    fun encode(trip: SavedTrip): ByteArray {
        validate(trip)
        val flightFields = Wire.json.encodeToJsonElement(trip.flight).jsonObject
        val payload = buildJsonObject {
            put("type", TYPE)
            put("version", VERSION)
            put("tripId", trip.tripId)
            for ((key, value) in flightFields) {
                if (key in keys) put(key, value)
            }
            put("createdAt", trip.createdAt)
        }
        val bytes = payload.toString().toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BYTES) { "Маршрут слишком большой для QR" }
        return bytes
    }

    fun decode(bytes: ByteArray): SavedTrip {
        require(bytes.size <= MAX_BYTES) { "QR слишком большой" }
        val text = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
        val payload = Wire.json.parseToJsonElement(text).jsonObject
        require(payload.keys == keys) { "Неизвестный формат SkyWay" }
        require(
            payload["type"]?.jsonPrimitive?.content == TYPE && payload["version"]?.jsonPrimitive?.int == VERSION,
        ) { "Неподдерживаемая версия QR" }

        val departure = parseTime(payload.getValue("departureUtc").jsonPrimitive.content)
        val arrival = parseTime(payload.getValue("arrivalUtc").jsonPrimitive.content)
        val duration = Duration.between(departure, arrival).toMinutes()
        require(duration in 1..10_080) { "Недопустимая длительность" }

        val flightFields = buildJsonObject {
            payload.filterKeys { it !in envelopeKeys }.forEach { (key, value) -> put(key, value) }
            put("durationMinutes", duration)
            put("source", SOURCE_QR_IMPORT)
        }
        val trip = SavedTrip(
            tripId = payload.getValue("tripId").jsonPrimitive.content,
            flight = Wire.json.decodeFromJsonElement<Flight>(flightFields),
            createdAt = payload.getValue("createdAt").jsonPrimitive.content,
            importSource = IMPORT_SOURCE_QR,
        )
        encode(trip)
        return trip
    }

    private fun requireText(value: String, maxBytes: Int) {
        require(value.isNotEmpty() && value.toByteArray().size <= maxBytes && value.none { it.code < 32 }) {
            "Недопустимая длина или символы"
        }
    }

    private fun parseTime(value: String): Instant {
        require(timestampPattern.matches(value)) { "Некорректное время" }
        return Instant.parse(value)
    }
}
