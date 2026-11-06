package ru.skyway.app.model

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.skyway.app.testing.Fixtures
import java.time.Instant
import java.time.LocalDate

class FormattingTest {
    @Test
    fun russianPlurals() {
        assertEquals(listOf("1 рейс", "3 рейса", "6 рейсов", "11 рейсов", "21 рейс"), listOf(1, 3, 6, 11, 21).map(::flightsCountLabel))
        assertEquals(
            listOf("сегодня", "завтра", "через 2 дня", "через 14 дней", "через 21 день", "прошла"),
            listOf(0L, 1L, 2L, 14L, 21L, -3L).map(::daysUntilLabel),
        )
    }

    @Test
    fun compactPricesForTheDateStrip() {
        assertEquals("6,9к", compactRubles(692_000))
        assertEquals("8к", compactRubles(800_000))
        assertEquals("125к", compactRubles(12_500_000))
        assertEquals("950", compactRubles(95_000))
    }

    @Test
    fun shortDatesWithoutLocaleDots() {
        assertEquals("пт, 20 нояб", weekdayDayMonth(LocalDate.of(2026, 11, 20)))
        assertEquals("3 янв", dayMonth(LocalDate.of(2027, 1, 3)))
    }

    @Test
    fun durationsAndDayCount() {
        assertEquals(listOf("45 мин", "2 ч", "1 ч 15 мин"), listOf(45, 120, 75).map(::durationLabel))
        // 23:30 UTC is already the next day in Paris.
        val flight = Fixtures.flight.copy(departureUtc = "2026-11-19T23:30:00Z")
        assertEquals(15L, daysUntilDeparture(flight, Instant.parse("2026-11-05T12:00:00Z")))
    }
}
