package ru.skyway.app.data.repository

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.skyway.app.data.local.AirportDao
import ru.skyway.app.data.local.toDomain
import ru.skyway.app.data.local.toEntity
import ru.skyway.app.model.Airport

interface AirportRepository {
    fun observeAirports(): Flow<List<Airport>>

    /** IATA → airport, used to normalize provider answers. */
    suspend fun airportLookup(): Map<String, Airport>
}

class RoomAirportRepository(
    private val dao: AirportDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val loadSeed: () -> List<Airport>,
) : AirportRepository {
    private val seedLock = Mutex()

    @Volatile
    private var seeded = false

    override fun observeAirports(): Flow<List<Airport>> =
        dao.observeAll()
            .onStart { ensureSeeded() }
            .map { rows -> rows.map { it.toDomain() } }

    override suspend fun airportLookup(): Map<String, Airport> {
        ensureSeeded()
        return dao.getAll().associate { it.iata to it.toDomain() }
    }

    // Upsert once per process so the table always matches the bundled reference file.
    private suspend fun ensureSeeded() {
        if (seeded) return
        seedLock.withLock {
            if (seeded) return
            val airports = withContext(ioDispatcher) { loadSeed() }
            dao.upsert(airports.map { it.toEntity() })
            seeded = true
        }
    }
}
