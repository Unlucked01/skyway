package ru.skyway.app.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import ru.skyway.app.SkyWayApplication
import java.time.Instant

/** Posts one reminder; reads the trip from Room so a deleted trip never notifies. */
class DepartureReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val tripId = inputData.getString(KEY_TRIP_ID) ?: return Result.failure()
        val container = (applicationContext as SkyWayApplication).container
        val trip = container.tripRepository.observeTrip(tripId).first()
        if (trip == null) {
            DepartureNotifications.cancel(applicationContext, tripId)
            return Result.success()
        }
        when (inputData.getString(KEY_KIND)) {
            KIND_DAY_BEFORE -> DepartureNotifications.showDayBefore(applicationContext, trip)
            KIND_COUNTDOWN -> DepartureNotifications.showCountdown(applicationContext, trip, Instant.now())
        }
        return Result.success()
    }

    companion object {
        const val KEY_TRIP_ID = "tripId"
        const val KEY_KIND = "kind"
        const val KIND_DAY_BEFORE = "day_before"
        const val KIND_COUNTDOWN = "countdown"
    }
}
