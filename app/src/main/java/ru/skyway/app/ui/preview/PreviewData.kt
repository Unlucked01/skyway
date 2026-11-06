package ru.skyway.app.ui.preview

import ru.skyway.app.model.Airport
import ru.skyway.app.model.CarbonEmissions
import ru.skyway.app.model.Flight
import ru.skyway.app.model.SavedTrip

/** Fake data for @Preview only; never used by the running app. */
object PreviewData {
    val paris = Airport("CDG", "Париж", "Europe/Paris")
    val frankfurt = Airport("FRA", "Франкфурт", "Europe/Berlin")
    val airports = listOf(paris, frankfurt, Airport("LHR", "Лондон", "Europe/London"))

    val flight = Flight(
        flightId = "078801330867d9c3de5b333b3ceeb6da4c96ae3edc21f1be784310d39ce30805",
        flightNumber = "AF123",
        airline = "Air France",
        origin = paris,
        destination = frankfurt,
        departureUtc = "2026-11-19T09:00:00Z",
        arrivalUtc = "2026-11-19T10:30:00Z",
        durationMinutes = 90,
        priceMinor = 1_234_500,
        fetchedAt = "2026-11-05T00:00:00Z",
        airplane = "Airbus A320",
        legroom = "76 см",
        travelClass = "Эконом",
        amenities = listOf("Среднее расстояние между креслами (76 см)", "Розетка у кресла"),
        carbonEmissions = CarbonEmissions(thisFlightGrams = 61_000, typicalForRouteGrams = 66_000, differencePercent = -8),
    )

    val otherFlight = flight.copy(
        flightId = "preview-2",
        flightNumber = "LH1029",
        airline = "Lufthansa",
        departureUtc = "2026-11-19T15:10:00Z",
        arrivalUtc = "2026-11-19T16:25:00Z",
        durationMinutes = 75,
        priceMinor = 1_589_000,
    )

    val trip = SavedTrip(
        tripId = "12345678-1234-1234-1234-123456789abc",
        flight = flight,
        createdAt = "2026-11-05T00:00:00Z",
    )
}
