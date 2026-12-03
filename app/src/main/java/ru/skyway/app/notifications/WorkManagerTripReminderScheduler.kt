package ru.skyway.app.notifications

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import ru.skyway.app.data.reminders.ReminderPlanner
import ru.skyway.app.data.reminders.TripReminderScheduler
import ru.skyway.app.model.SavedTrip
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

/** One-time works per trip, all tagged with the trip id so deletion cancels them together. */
class WorkManagerTripReminderScheduler(
    context: Context,
    private val notifications: DepartureNotificationDisplayer = AndroidDepartureNotificationDisplayer(context),
    private val now: () -> Instant = Instant::now,
) : TripReminderScheduler {
    private val appContext = context.applicationContext
    private val workManager by lazy { WorkManager.getInstance(appContext) }

    override fun schedule(trip: SavedTrip) {
        val departure = runCatching { Instant.parse(trip.flight.departureUtc) }.getOrNull() ?: return
        val at = now()
        val plan = ReminderPlanner.plan(departure, at)
        plan.dayBefore?.let { enqueue(trip.tripId, "day-before", DepartureReminderWorker.KIND_DAY_BEFORE, it, at) }
        plan.countdownTicks.forEachIndexed { index, tick ->
            enqueue(trip.tripId, "tick-$index", DepartureReminderWorker.KIND_COUNTDOWN, tick, at)
        }
    }

    override fun cancel(tripId: String) {
        workManager.cancelAllWorkByTag(tag(tripId))
        notifications.cancel(tripId)
    }

    private fun enqueue(tripId: String, name: String, kind: String, at: Instant, now: Instant) {
        val request = OneTimeWorkRequestBuilder<DepartureReminderWorker>()
            .setInitialDelay(Duration.between(now, at).toMillis().coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(DepartureReminderWorker.KEY_TRIP_ID to tripId, DepartureReminderWorker.KEY_KIND to kind),
            )
            .addTag(tag(tripId))
            .build()
        workManager.enqueueUniqueWork("${tag(tripId)}-$name", ExistingWorkPolicy.REPLACE, request)
    }

    private fun tag(tripId: String) = "trip-reminder-$tripId"
}
