package ru.skyway.app.data.local

import androidx.room.withTransaction

/** Abstracts database transactions so repositories do not depend on concrete [SkyWayDatabase]. */
interface TransactionRunner {
    suspend fun <T> runInTransaction(block: suspend () -> T): T
}

class RoomTransactionRunner(private val database: SkyWayDatabase) : TransactionRunner {
    override suspend fun <T> runInTransaction(block: suspend () -> T): T =
        database.withTransaction(block)
}
