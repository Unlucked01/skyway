package ru.skyway.app.ui.flight

import ru.skyway.app.model.CarbonEmissions
import ru.skyway.app.model.Flight
import ru.skyway.app.model.SOURCE_TRAVELPAYOUTS

/** Presentation of provider fields (SerpApi sends English amenity notes). Pure, unit-tested. */
enum class AmenityKind { WIFI, POWER, VIDEO, OTHER }

data class AmenityChip(val kind: AmenityKind, val label: String)

/** Legroom and CO₂ notes are dropped: they have their own rows on the screen. */
fun amenityChips(amenities: List<String>): List<AmenityChip> = amenities.mapNotNull { raw ->
    val text = raw.lowercase()
    when {
        "legroom" in text || "carbon" in text || "между креслами" in text -> null
        "wi-fi" in text || "wifi" in text -> AmenityChip(
            AmenityKind.WIFI,
            when {
                "free" in text -> "Wi-Fi бесплатно"
                "fee" in text -> "Wi-Fi платно"
                else -> "Wi-Fi"
            },
        )
        "usb" in text && "power" in text -> AmenityChip(AmenityKind.POWER, "Розетка и USB")
        "usb" in text -> AmenityChip(AmenityKind.POWER, "Розетка USB")
        "power" in text || "розетк" in text -> AmenityChip(AmenityKind.POWER, "Розетка")
        "stream" in text -> AmenityChip(AmenityKind.VIDEO, "Видео на телефон")
        "on-demand" in text || "video" in text -> AmenityChip(AmenityKind.VIDEO, "Видео на экране")
        "live tv" in text -> AmenityChip(AmenityKind.VIDEO, "ТВ на борту")
        else -> AmenityChip(AmenityKind.OTHER, raw)
    }
}

/** "76 cm" → "76 см". */
fun legroomLabel(raw: String): String =
    raw.replace(Regex("""\bcm\b"""), "см").replace(Regex("""\bin\b"""), "дюйм.")

/** "Airbus A319 · 74 см для ног"; null when the provider sent neither field. */
fun Flight.aircraftLabel(): String? {
    val legroom = legroom?.let { "${legroomLabel(it)} для ног" }
    return listOfNotNull(airplane, legroom).joinToString(" · ").ifEmpty { null }
}

fun CarbonEmissions.kilogramsLabel(): String? = thisFlightGrams?.let { "${(it + 500) / 1000} кг" }

/** "−12% к обычному"; null without a comparison. */
fun CarbonEmissions.differenceLabel(): String? = differencePercent?.let { percent ->
    when {
        percent < 0 -> "−${-percent}% к обычному"
        percent > 0 -> "+$percent% к обычному"
        else -> "как обычно"
    }
}

fun Flight.sourceCaption(): String {
    val origin = if (source == SOURCE_TRAVELPAYOUTS) "Данные Aviasales / Travelpayouts." else "Источник: $source."
    return "$origin Сохраняется план поездки, билет не покупается."
}
