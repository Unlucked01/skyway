package ru.skyway.app.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

object TripCodec {
    private val keys=setOf("type","version","tripId","flightId","flightNumber","airline","origin","destination","departureUtc","arrivalUtc","priceMinor","currency","baggage","providerObservedAt","fetchedAt","createdAt")
    fun flightId(number:String,origin:String,destination:String,departure:String):String {
        val canonical=Wire.json.encodeToString(listOf(number.replace(Regex("\\s+"),"").uppercase(),origin,destination,departure))
        return MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray()).joinToString("") { "%02x".format(it) }
    }
    private fun text(value:String,max:Int) { require(value.isNotEmpty() && value.toByteArray().size<=max && value.none { it.code<32 }) { "Недопустимая длина или символы" } }
    private fun time(value:String):Instant {
        require(Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z").matches(value)) { "Некорректное время" }
        return Instant.parse(value)
    }
    fun validate(trip:SavedTrip) {
        require(UUID.fromString(trip.tripId).toString()==trip.tripId) { "Некорректный ID поездки" }
        val f=trip.flight
        require(f.currency=="RUB" && f.priceMinor in 0..999999999999L) { "Некорректная цена" }
        require(Regex("[A-Z0-9]{2,16}").matches(f.flightNumber)) { "Некорректный номер рейса" }
        text(f.airline,96); f.baggage?.let { text(it,128) }
        for(a in listOf(f.origin,f.destination)) {
            require(Regex("[A-Z]{3}").matches(a.iata)); text(a.city,96); text(a.timezone,64)
            require(a.timezone.all { it.code<128 }); ZoneId.of(a.timezone)
        }
        require(f.origin.iata!=f.destination.iata)
        val seconds=Duration.between(time(f.departureUtc),time(f.arrivalUtc)).seconds
        require(seconds in 60..604800 && seconds%60==0L && f.durationMinutes.toLong()==seconds/60) { "Некорректная длительность рейса" }
        time(f.fetchedAt); f.providerObservedAt?.let(::time); time(trip.createdAt)
        require(f.flightId==flightId(f.flightNumber,f.origin.iata,f.destination.iata,f.departureUtc)) { "ID не соответствует маршруту" }
    }
    fun encode(trip:SavedTrip):ByteArray {
        validate(trip)
        val base=Wire.json.encodeToJsonElement(trip.flight).jsonObject
        val obj=buildJsonObject {
            put("type","skyway-saved-flight"); put("version",1); put("tripId",trip.tripId)
            for((key,value) in base) if(key in keys) put(key,value)
            put("createdAt",trip.createdAt)
        }
        return obj.toString().toByteArray(Charsets.UTF_8).also { require(it.size<=2048) { "Маршрут слишком большой для QR" } }
    }
    fun decode(bytes:ByteArray):SavedTrip {
        require(bytes.size<=2048) { "QR слишком большой" }
        val text=Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        val obj=Wire.json.parseToJsonElement(text).jsonObject
        require(obj.keys==keys) { "Неизвестный формат SkyWay" }
        require(obj["type"]?.jsonPrimitive?.content=="skyway-saved-flight" && obj["version"]?.jsonPrimitive?.int==1) { "Неподдерживаемая версия QR" }
        val flightObj=buildJsonObject {
            obj.filterKeys { it !in setOf("type","version","tripId","createdAt") }.forEach { (k,v)->put(k,v) }
            val duration=Duration.between(time(obj.getValue("departureUtc").jsonPrimitive.content),time(obj.getValue("arrivalUtc").jsonPrimitive.content)).toMinutes()
            require(duration in 1..10080) { "Недопустимая длительность" }; put("durationMinutes",duration)
            put("source","Импорт QR")
        }
        return SavedTrip(obj.getValue("tripId").jsonPrimitive.content,Wire.json.decodeFromJsonElement<Flight>(flightObj),
            obj.getValue("createdAt").jsonPrimitive.content,"QR").also { encode(it) }
    }
}
