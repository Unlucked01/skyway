package ru.skyway.app.model

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val russian: Locale = Locale.forLanguageTag("ru")

// Fixed abbreviations: JDK locale data differs between versions ("нояб." vs "нояб").
private val shortMonths = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "нояб", "дек")
private val shortWeekdays = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")

fun rubles(priceMinor: Long): String = NumberFormat.getIntegerInstance(russian).format(priceMinor / 100) + " ₽"

/** "6,9к" for the date strip; whole rubles below a thousand. */
fun compactRubles(priceMinor: Long): String {
    val rub = priceMinor / 100
    if (rub < 1_000) return rub.toString()
    val tenths = (rub + 50) / 100
    return if (tenths >= 1_000 || tenths % 10 == 0L) "${tenths / 10}к" else "${tenths / 10},${tenths % 10}к"
}

fun Flight.priceLabel(): String = rubles(priceMinor)

fun Flight.durationLabel(): String = durationLabel(durationMinutes)

fun durationLabel(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m мин"
        m == 0 -> "$h ч"
        else -> "$h ч $m мин"
    }
}

fun localTime(utc: String, zone: String, pattern: String = "dd MMM · HH:mm"): String =
    runCatching {
        Instant.parse(utc)
            .atZone(ZoneId.of(zone))
            .format(DateTimeFormatter.ofPattern(pattern, russian))
    }.getOrDefault(utc)

fun deviceLocalTime(utc: String, pattern: String = "dd MMM · HH:mm"): String =
    localTime(utc, ZoneId.systemDefault().id, pattern)

/** "10:05" in the given airport time zone. */
fun clockTime(utc: String, zone: String): String = localTime(utc, zone, "HH:mm")

fun localDate(utc: String, zone: String): LocalDate? =
    runCatching { Instant.parse(utc).atZone(ZoneId.of(zone)).toLocalDate() }.getOrNull()

fun shortMonth(date: LocalDate): String = shortMonths[date.monthValue - 1]

fun shortWeekday(date: LocalDate): String = shortWeekdays[date.dayOfWeek.value - 1]

/** "20 нояб" */
fun dayMonth(date: LocalDate): String = "${date.dayOfMonth} ${shortMonth(date)}"

/** "пт, 20 нояб" */
fun weekdayDayMonth(date: LocalDate): String = "${shortWeekday(date)}, ${dayMonth(date)}"

fun weekdayDayMonth(isoDate: String): String =
    runCatching { weekdayDayMonth(LocalDate.parse(isoDate)) }.getOrDefault(isoDate)

/** Departure date of [flight] in its origin time zone, e.g. "пт, 20 нояб". */
fun Flight.departureDayLabel(): String =
    localDate(departureUtc, origin.timezone)?.let(::weekdayDayMonth) ?: departureUtc

/** "07:10 – 08:25", each time local to its airport. */
fun Flight.timesLabel(): String =
    "${clockTime(departureUtc, origin.timezone)} – ${clockTime(arrivalUtc, destination.timezone)}"

/** "Москва · Шереметьево" → "Москва": the airport part is redundant next to the IATA code. */
fun shortCity(city: String): String = city.substringBefore(" · ")

val Airport.shortCity: String get() = shortCity(city)

fun Flight.routeLabel(): String = "${origin.shortCity} → ${destination.shortCity}"

/** Two-letter airline designator from the flight number, used as a tonal avatar. */
fun Flight.airlineCode(): String = flightNumber.take(2).uppercase()

fun pluralRu(n: Long, one: String, few: String, many: String): String {
    val mod100 = n % 100
    val mod10 = n % 10
    return when {
        mod100 in 11..14 -> many
        mod10 == 1L -> one
        mod10 in 2..4 -> few
        else -> many
    }
}

fun flightsCountLabel(n: Int): String = "$n ${pluralRu(n.toLong(), "рейс", "рейса", "рейсов")}"

/** Calendar days from today to departure, both in the departure airport's time zone. */
fun daysUntilDeparture(flight: Flight, now: Instant): Long? {
    val zone = runCatching { ZoneId.of(flight.origin.timezone) }.getOrNull() ?: return null
    val departure = localDate(flight.departureUtc, flight.origin.timezone) ?: return null
    return ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), departure)
}

/** "через 14 дней", "завтра", "сегодня"; past trips read "прошла". */
fun daysUntilLabel(days: Long): String = when {
    days < 0 -> "прошла"
    days == 0L -> "сегодня"
    days == 1L -> "завтра"
    else -> "через $days ${pluralRu(days, "день", "дня", "дней")}"
}
