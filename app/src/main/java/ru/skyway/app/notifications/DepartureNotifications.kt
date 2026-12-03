package ru.skyway.app.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import ru.skyway.app.MainActivity
import ru.skyway.app.R
import ru.skyway.app.data.reminders.ReminderPlanner
import ru.skyway.app.model.DeepLinks
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.clockTime
import ru.skyway.app.model.durationLabel
import ru.skyway.app.model.routeLabel
import java.time.Duration
import java.time.Instant

/** Mockable boundary for posting and cancelling departure reminder notifications. */
interface DepartureNotificationDisplayer {
    fun createChannels()
    fun showDayBefore(trip: SavedTrip)
    fun showCountdown(trip: SavedTrip, now: Instant)
    fun cancel(tripId: String)
}

class AndroidDepartureNotificationDisplayer(context: Context) : DepartureNotificationDisplayer {
    private val appContext = context.applicationContext

    override fun createChannels() = DepartureNotifications.createChannels(appContext)
    override fun showDayBefore(trip: SavedTrip) = DepartureNotifications.showDayBefore(appContext, trip)
    override fun showCountdown(trip: SavedTrip, now: Instant) = DepartureNotifications.showCountdown(appContext, trip, now)
    override fun cancel(tripId: String) = DepartureNotifications.cancel(appContext, tripId)
}

/** Channels and notifications for departure reminders. Tapping opens skyway://trip/{id}. */
object DepartureNotifications {
    const val CHANNEL_REMINDERS = "departure_reminders"
    const val CHANNEL_COUNTDOWN = "departure_countdown"

    // One trip may show both notifications: they share the trip id as tag.
    private const val ID_DAY_BEFORE = 1
    private const val ID_COUNTDOWN = 2

    private val AFTER_DEPARTURE_GRACE: Duration = Duration.ofMinutes(30)

    fun createChannels(context: Context) {
        val reminders = NotificationChannelCompat.Builder(CHANNEL_REMINDERS, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName("Напоминания о вылете")
            .setDescription("За день до вылета сохранённой поездки")
            .build()
        val countdown = NotificationChannelCompat.Builder(CHANNEL_COUNTDOWN, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName("Обратный отсчёт до вылета")
            .setDescription("В день вылета: сколько осталось до отправления")
            .build()
        NotificationManagerCompat.from(context).createNotificationChannelsCompat(listOf(reminders, countdown))
    }

    fun showDayBefore(context: Context, trip: SavedTrip) {
        val flight = trip.flight
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_flight)
            .setContentTitle("Завтра вылет: ${flight.routeLabel()}")
            .setContentText(
                "${flight.flightNumber} · ${clockTime(flight.departureUtc, flight.origin.timezone)} · ${flight.origin.iata}. " +
                    "План поездки, билет не куплен.",
            )
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openTripIntent(context, trip.tripId))
            .setAutoCancel(true)
            .build()
        post(context, trip.tripId, ID_DAY_BEFORE, notification)
    }

    /** Ongoing countdown; the chronometer ticks by itself, progress is refreshed by scheduled work. */
    fun showCountdown(context: Context, trip: SavedTrip, now: Instant) {
        val flight = trip.flight
        val departure = Instant.parse(flight.departureUtc)
        val left = Duration.between(now, departure)
        if (left.isNegative) {
            cancel(context, trip.tripId)
            return
        }
        val leftLabel = durationLabel(left.toMinutes().toInt().coerceAtLeast(1))
        val progress = NotificationCompat.ProgressStyle()
            .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(100)))
            .setProgress(ReminderPlanner.countdownProgress(departure, now))
            .setProgressTrackerIcon(IconCompat.createWithResource(context, R.drawable.ic_progress_plane))
        val notification = NotificationCompat.Builder(context, CHANNEL_COUNTDOWN)
            .setSmallIcon(R.drawable.ic_stat_flight)
            .setContentTitle("${flight.routeLabel()}, вылет в ${clockTime(flight.departureUtc, flight.origin.timezone)}")
            .setContentText("${flight.flightNumber} · до вылета $leftLabel")
            .setStyle(progress)
            .setShortCriticalText(leftLabel)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(departure.toEpochMilli())
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setRequestPromotedOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setTimeoutAfter(left.plus(AFTER_DEPARTURE_GRACE).toMillis())
            .setContentIntent(openTripIntent(context, trip.tripId))
            .build()
        post(context, trip.tripId, ID_COUNTDOWN, notification)
    }

    fun cancel(context: Context, tripId: String) {
        val manager = NotificationManagerCompat.from(context)
        manager.cancel(tripId, ID_DAY_BEFORE)
        manager.cancel(tripId, ID_COUNTDOWN)
    }

    private fun post(context: Context, tag: String, id: Int, notification: android.app.Notification) {
        // Denied permission is a normal state: reminders are simply not shown.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        NotificationManagerCompat.from(context).notify(tag, id, notification)
    }

    private fun openTripIntent(context: Context, tripId: String): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, DeepLinks.tripUri(tripId).toUri(), context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return PendingIntent.getActivity(
            context,
            tripId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
