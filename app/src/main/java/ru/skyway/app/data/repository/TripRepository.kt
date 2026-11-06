package ru.skyway.app.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import ru.skyway.app.data.local.*
import ru.skyway.app.model.*
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

class TripRepository(private val db:SkyWayDatabase) {
    private val dao=db.dao()
    fun observeTrips()=dao.trips().map { rows->rows.map { Wire.json.decodeFromString<SavedTrip>(it.json) }.sortedBy { it.flight.departureUtc } }
    fun observeTrip(id:String)=dao.observeTrip(id).map { it?.let { Wire.json.decodeFromString<SavedTrip>(it.json) } }
    suspend fun deleteTrip(id:String)=dao.deleteTrip(id)
    suspend fun save(expected:Flight):SaveResult = db.withTransaction {
        val old=dao.findTrip("",expected.flightId)
        if(old!=null) return@withTransaction SaveResult.Existing(old.id)
        val current=dao.getFlight(expected.flightId)?.let { Wire.json.decodeFromString<Flight>(it.json) }
            ?:return@withTransaction SaveResult.Rejected("Рейс больше не доступен в памяти приложения")
        if(current!=expected) return@withTransaction SaveResult.Changed(current)
        val trip=SavedTrip(UUID.randomUUID().toString(),current,Instant.now().truncatedTo(ChronoUnit.SECONDS).toString())
        val validation=runCatching { TripCodec.encode(trip) }
        if(validation.isFailure) return@withTransaction SaveResult.Rejected(validation.exceptionOrNull()?.message?:"Некорректный маршрут")
        dao.insertTrip(TripRow(trip.tripId,current.flightId,Wire.json.encodeToString(trip)))
        SaveResult.Saved(trip.tripId)
    }
    suspend fun importTrip(trip:SavedTrip):ImportResult = db.withTransaction {
        val validation=runCatching { TripCodec.encode(trip) }
        if(validation.isFailure) return@withTransaction ImportResult.Rejected("Неподходящий QR SkyWay")
        val old=dao.findTrip(trip.tripId,trip.flight.flightId)
        if(old!=null) {
            val existing=Wire.json.decodeFromString<SavedTrip>(old.json)
            return@withTransaction if(TripCodec.encode(existing).contentEquals(validation.getOrThrow())) ImportResult.Duplicate(old.id) else ImportResult.Conflict(old.id)
        }
        val imported=trip.copy(importSource="QR")
        dao.insertTrip(TripRow(trip.tripId,trip.flight.flightId,Wire.json.encodeToString(imported)))
        ImportResult.Saved(trip.tripId)
    }
}
