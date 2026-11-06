package ru.skyway.app.data.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

class ReminderPlannerTest {
    private val departure = Instant.parse("2026-11-20T09:05:00Z")

    @Test
    fun farTripGetsDayBeforeAndAllCountdownTicks() {
        val plan = ReminderPlanner.plan(departure, now = Instant.parse("2026-11-06T12:00:00Z"))

        assertEquals(Instant.parse("2026-11-19T09:05:00Z"), plan.dayBefore)
        assertEquals(
            listOf("03:05", "05:05", "07:05", "08:05", "08:35", "08:55").map { Instant.parse("2026-11-20T$it:00Z") },
            plan.countdownTicks,
        )
    }

    @Test
    fun savedLessThanADayBeforeSkipsTheDayBeforeReminder() {
        val now = departure.minus(Duration.ofHours(10))
        val plan = ReminderPlanner.plan(departure, now)

        assertNull(plan.dayBefore)
        assertEquals(6, plan.countdownTicks.size)
        assertTrue(plan.countdownTicks.all { it.isAfter(now) })
    }

    @Test
    fun savedInsideTheCountdownWindowShowsItImmediately() {
        val now = departure.minus(Duration.ofMinutes(90))
        val plan = ReminderPlanner.plan(departure, now)

        assertNull(plan.dayBefore)
        assertEquals(listOf(now, departure.minus(Duration.ofHours(1)), departure.minusSeconds(1_800), departure.minusSeconds(600)), plan.countdownTicks)
    }

    @Test
    fun pastTripPlansNothing() {
        assertTrue(ReminderPlanner.plan(departure, departure).isEmpty)
        assertTrue(ReminderPlanner.plan(departure, departure.plusSeconds(60)).isEmpty)
    }

    @Test
    fun progressCoversTheCountdownWindow() {
        assertEquals(0, ReminderPlanner.countdownProgress(departure, departure.minus(Duration.ofHours(8))))
        assertEquals(50, ReminderPlanner.countdownProgress(departure, departure.minus(Duration.ofHours(3))))
        assertEquals(100, ReminderPlanner.countdownProgress(departure, departure.plusSeconds(60)))
    }

    @Test
    fun notificationPermissionIsAskedOnlyForTheFirstTripOnApi33Plus() {
        assertTrue(shouldRequestNotificationPermission(isFirstTrip = true, alreadyGranted = false, sdkInt = 33))
        assertFalse(shouldRequestNotificationPermission(isFirstTrip = false, alreadyGranted = false, sdkInt = 36))
        assertFalse(shouldRequestNotificationPermission(isFirstTrip = true, alreadyGranted = true, sdkInt = 36))
        assertFalse("no runtime permission before Android 13", shouldRequestNotificationPermission(true, false, sdkInt = 32))
    }
}
