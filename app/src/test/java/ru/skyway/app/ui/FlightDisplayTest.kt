package ru.skyway.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.skyway.app.model.CarbonEmissions
import ru.skyway.app.testing.Fixtures
import ru.skyway.app.ui.flight.AmenityChip
import ru.skyway.app.ui.flight.AmenityKind
import ru.skyway.app.ui.flight.aircraftLabel
import ru.skyway.app.ui.flight.amenityChips
import ru.skyway.app.ui.flight.differenceLabel
import ru.skyway.app.ui.flight.kilogramsLabel

class FlightDisplayTest {
    @Test
    fun providerAmenitiesBecomeRussianChipsWithoutDuplicatedRows() {
        val chips = amenityChips(
            listOf(
                "Average legroom (76 cm)",
                "Wi-Fi for a fee",
                "In-seat USB outlet",
                "Stream media to your device",
                "Carbon emissions estimate: 61 kg",
                "Blanket",
            ),
        )
        assertEquals(
            listOf(
                AmenityChip(AmenityKind.WIFI, "Wi-Fi платно"),
                AmenityChip(AmenityKind.POWER, "Розетка USB"),
                AmenityChip(AmenityKind.VIDEO, "Видео на телефон"),
                AmenityChip(AmenityKind.OTHER, "Blanket"),
            ),
            chips,
        )
    }

    @Test
    fun aircraftAndCarbonLabels() {
        assertEquals("Airbus A320 · 76 см для ног", Fixtures.flight.aircraftLabel())
        assertNull(Fixtures.flight.copy(airplane = null, legroom = null).aircraftLabel())
        val carbon = CarbonEmissions(thisFlightGrams = 61_400, differencePercent = -12)
        assertEquals("61 кг", carbon.kilogramsLabel())
        assertEquals("−12% к обычному", carbon.differenceLabel())
        assertEquals("+5% к обычному", carbon.copy(differencePercent = 5).differenceLabel())
    }
}
