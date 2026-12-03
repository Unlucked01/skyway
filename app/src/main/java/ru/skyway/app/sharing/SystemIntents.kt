package ru.skyway.app.sharing

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.Settings
import ru.skyway.app.model.Flight
import java.time.Instant

/** Mockable boundary for launching external apps (Share, Calendar, System Settings). */
interface ExternalAppLauncher {
    fun shareImage(uri: String): Boolean
    fun addToCalendar(flight: Flight): Boolean
    fun openAppSettings(): Boolean
}

class AndroidExternalAppLauncher(private val context: Context) : ExternalAppLauncher {
    override fun shareImage(uri: String): Boolean = SystemIntents.shareImage(context, Uri.parse(uri))
    override fun addToCalendar(flight: Flight): Boolean = SystemIntents.addToCalendar(context, flight)
    override fun openAppSettings(): Boolean = SystemIntents.openAppSettings(context)
}

/** Intents to other apps. Each returns false when no app can handle it. */
object SystemIntents {

    fun shareImage(context: Context, uri: Uri): Boolean {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "План поездки SkyWay", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return context.startSafely(Intent.createChooser(send, "Поделиться поездкой"))
    }

    fun addToCalendar(context: Context, flight: Flight): Boolean =
        context.startSafely(calendarInsertIntent(flight))

    fun openAppSettings(context: Context): Boolean =
        context.startSafely(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
        )

    fun calendarInsertIntent(flight: Flight): Intent =
        Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, "Рейс ${flight.flightNumber} ${flight.origin.iata} → ${flight.destination.iata}")
            .putExtra(CalendarContract.Events.EVENT_LOCATION, "${flight.origin.city} (${flight.origin.iata})")
            .putExtra(
                CalendarContract.Events.DESCRIPTION,
                "${flight.airline}. План поездки SkyWay, билет не приобретён.",
            )
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, Instant.parse(flight.departureUtc).toEpochMilli())
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, Instant.parse(flight.arrivalUtc).toEpochMilli())
            .putExtra(CalendarContract.Events.EVENT_TIMEZONE, flight.origin.timezone)

    private fun Context.startSafely(intent: Intent): Boolean =
        try {
            if (this !is android.app.Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
}
