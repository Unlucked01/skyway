package ru.skyway.app.data.reminders

import android.os.Build
import java.time.Duration
import java.time.Instant

/** When to remind about one trip: a day-before notice and countdown updates on departure day. */
data class ReminderPlan(val dayBefore: Instant?, val countdownTicks: List<Instant>) {
    val isEmpty: Boolean get() = dayBefore == null && countdownTicks.isEmpty()
}

/** Pure scheduling rules, kept free of Android types so they are unit-tested on the JVM. */
object ReminderPlanner {
    /** The ongoing countdown notification lives for this long before departure. */
    val COUNTDOWN_WINDOW: Duration = Duration.ofHours(6)

    // The chronometer counts down live; these ticks only refresh the progress bar and texts.
    private val tickOffsets: List<Duration> = listOf(
        Duration.ofHours(6),
        Duration.ofHours(4),
        Duration.ofHours(2),
        Duration.ofHours(1),
        Duration.ofMinutes(30),
        Duration.ofMinutes(10),
    )

    fun plan(departure: Instant, now: Instant): ReminderPlan {
        if (!departure.isAfter(now)) return ReminderPlan(dayBefore = null, countdownTicks = emptyList())
        val dayBefore = departure.minus(Duration.ofDays(1)).takeIf { it.isAfter(now) }
        val ticks = tickOffsets.map { departure.minus(it) }.filter { it.isAfter(now) }
        // Saved inside the window: show the countdown right away.
        val immediate = if (now.isAfter(departure.minus(COUNTDOWN_WINDOW))) listOf(now) else emptyList()
        return ReminderPlan(dayBefore, immediate + ticks)
    }

    /** Share of the countdown window already passed at [at], 0..100. */
    fun countdownProgress(departure: Instant, at: Instant): Int {
        val start = departure.minus(COUNTDOWN_WINDOW)
        val elapsed = Duration.between(start, at).toMillis().coerceIn(0, COUNTDOWN_WINDOW.toMillis())
        return (elapsed * 100 / COUNTDOWN_WINDOW.toMillis()).toInt()
    }
}

/** POST_NOTIFICATIONS is asked once, when the very first trip is saved, and only where it exists. */
fun shouldRequestNotificationPermission(
    isFirstTrip: Boolean,
    alreadyGranted: Boolean,
    sdkInt: Int = Build.VERSION.SDK_INT,
): Boolean = isFirstTrip && !alreadyGranted && sdkInt >= Build.VERSION_CODES.TIRAMISU
