package ru.skyway.app.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import ru.skyway.app.data.local.SkyWayDatabase
import ru.skyway.app.data.local.toDomain
import ru.skyway.app.data.local.toEntity
import ru.skyway.app.data.reminders.TripReminderScheduler
import ru.skyway.app.model.Flight
import ru.skyway.app.model.IMPORT_SOURCE_QR
import ru.skyway.app.model.ImportResult
import ru.skyway.app.model.SaveResult
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.TripCodec
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

interface TripRepository {
    fun observeTrips(): Flow<List<SavedTrip>>
    fun observeTrip(tripId: String): Flow<SavedTrip?>

    /** The nearest trip departing now or later. "Now" is fixed when collection starts. */
    fun observeNextTrip(): Flow<SavedTrip?>

    /** Saves a snapshot of [expected] only if Room still holds exactly that offer. */
    suspend fun save(expected: Flight): SaveResult
    suspend fun importTrip(trip: SavedTrip): ImportResult
    suspend fun deleteTrip(tripId: String)

    /** Puts back a trip removed by [deleteTrip] (Undo); a no-op if it is already there. */
    suspend fun restoreTrip(trip: SavedTrip)
}

/** Room is the source of truth; departure reminders follow every insert and delete. */
class RoomTripRepository(
    private val database: SkyWayDatabase,
    private val reminders: TripReminderScheduler = TripReminderScheduler.None,
    private val now: () -> Instant = Instant::now,
) : TripRepository {
    private val tripDao = database.tripDao()
    private val flightDao = database.flightDao()

    override fun observeTrips(): Flow<List<SavedTrip>> =
        tripDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeTrip(tripId: String): Flow<SavedTrip?> =
        tripDao.observe(tripId).map { it?.toDomain() }

    override fun observeNextTrip(): Flow<SavedTrip?> = flow {
        val nowUtc = now().truncatedTo(ChronoUnit.SECONDS).toString()
        emitAll(tripDao.observeNext(nowUtc).map { it?.toDomain() })
    }

    override suspend fun deleteTrip(tripId: String) {
        tripDao.delete(tripId)
        reminders.cancel(tripId)
    }

    override suspend fun restoreTrip(trip: SavedTrip) {
        val inserted = database.withTransaction {
            if (tripDao.findByIdOrFlight(trip.tripId, trip.flight.flightId) != null) return@withTransaction false
            tripDao.insert(trip.toEntity())
            true
        }
        if (inserted) reminders.schedule(trip)
    }

    override suspend fun save(expected: Flight): SaveResult {
        var inserted: SavedTrip? = null
        val result = database.withTransaction {
            tripDao.findByIdOrFlight(tripId = "", flightId = expected.flightId)?.let {
                return@withTransaction SaveResult.Existing(it.tripId)
            }
            val current = flightDao.getFlight(expected.flightId)?.toDomain()
                ?: return@withTransaction SaveResult.Rejected("Рейс больше не доступен в памяти приложения")
            if (current != expected) return@withTransaction SaveResult.Changed(current)

            val trip = SavedTrip(
                tripId = UUID.randomUUID().toString(),
                flight = current,
                createdAt = now().truncatedTo(ChronoUnit.SECONDS).toString(),
            )
            val validation = runCatching { TripCodec.encode(trip) }
            validation.exceptionOrNull()?.let {
                return@withTransaction SaveResult.Rejected(it.message ?: "Некорректный маршрут")
            }
            val isFirst = tripDao.count() == 0
            tripDao.insert(trip.toEntity())
            inserted = trip
            SaveResult.Saved(trip.tripId, isFirstTrip = isFirst)
        }
        inserted?.let(reminders::schedule)
        return result
    }

    override suspend fun importTrip(trip: SavedTrip): ImportResult {
        val toInsert = trip.copy(importSource = IMPORT_SOURCE_QR)
        val result = database.withTransaction {
            val payload = runCatching { TripCodec.encode(trip) }.getOrNull()
                ?: return@withTransaction ImportResult.Rejected("Неподходящий QR SkyWay")
            val existing = tripDao.findByIdOrFlight(trip.tripId, trip.flight.flightId)
            if (existing != null) {
                val existingPayload = TripCodec.encode(existing.toDomain())
                return@withTransaction if (existingPayload.contentEquals(payload)) {
                    ImportResult.Duplicate(existing.tripId)
                } else {
                    ImportResult.Conflict(existing.tripId)
                }
            }
            val isFirst = tripDao.count() == 0
            tripDao.insert(toInsert.toEntity())
            ImportResult.Saved(trip.tripId, isFirstTrip = isFirst)
        }
        if (result is ImportResult.Saved) reminders.schedule(toInsert)
        return result
    }
}
