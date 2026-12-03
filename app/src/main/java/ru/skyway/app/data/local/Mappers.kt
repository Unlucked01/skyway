package ru.skyway.app.data.local

import ru.skyway.app.model.Airport
import ru.skyway.app.model.CarbonEmissions
import ru.skyway.app.model.DatePrice
import ru.skyway.app.model.Flight
import ru.skyway.app.model.PriceInsights
import ru.skyway.app.model.PricePoint
import ru.skyway.app.model.RecentSearch
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.model.SearchResult
import ru.skyway.app.model.SearchSnapshot

fun AirportEntity.toDomain() = Airport(iata = iata, city = city, timezone = timezone)

fun Airport.toEntity() = AirportEntity(iata = iata, city = city, timezone = timezone)

fun FlightWithAirports.toDomain(): Flight {
    val carbon = CarbonEmissions(
        thisFlightGrams = flight.carbonThisFlightGrams,
        typicalForRouteGrams = flight.carbonTypicalGrams,
        differencePercent = flight.carbonDifferencePercent,
    )
    return Flight(
        flightId = flight.flightId,
        flightNumber = flight.flightNumber,
        airline = flight.airline,
        origin = origin.toDomain(),
        destination = destination.toDomain(),
        departureUtc = flight.departureUtc,
        arrivalUtc = flight.arrivalUtc,
        durationMinutes = flight.durationMinutes,
        priceMinor = flight.priceMinor,
        currency = flight.currency,
        baggage = flight.baggage,
        fetchedAt = flight.fetchedAt,
        providerObservedAt = flight.providerObservedAt,
        source = flight.source,
        airlineLogo = flight.airlineLogo,
        airplane = flight.airplane,
        legroom = flight.legroom,
        travelClass = flight.travelClass,
        // @Relation does not guarantee order.
        amenities = amenities.sortedBy { it.position }.map { it.text },
        carbonEmissions = carbon.takeUnless { it == CarbonEmissions() },
    )
}

fun Flight.toEntity() = FlightEntity(
    flightId = flightId,
    flightNumber = flightNumber,
    airline = airline,
    originIata = origin.iata,
    destinationIata = destination.iata,
    departureUtc = departureUtc,
    arrivalUtc = arrivalUtc,
    durationMinutes = durationMinutes,
    priceMinor = priceMinor,
    currency = currency,
    baggage = baggage,
    fetchedAt = fetchedAt,
    providerObservedAt = providerObservedAt,
    source = source,
    airlineLogo = airlineLogo,
    airplane = airplane,
    legroom = legroom,
    travelClass = travelClass,
    carbonThisFlightGrams = carbonEmissions?.thisFlightGrams,
    carbonTypicalGrams = carbonEmissions?.typicalForRouteGrams,
    carbonDifferencePercent = carbonEmissions?.differencePercent,
)

fun Flight.toAmenityEntities(): List<FlightAmenityEntity> =
    amenities.mapIndexed { index, text -> FlightAmenityEntity(flightId, index, text) }

fun SearchResult.toSearchEntity(query: SearchQuery) = SearchEntity(
    searchKey = query.key,
    originIata = query.origin,
    destinationIata = query.destination,
    date = query.date,
    fetchedAt = fetchedAt,
    rejectedCount = rejectedCount,
    lowestPriceMinor = priceInsights?.lowestPriceMinor,
    priceLevel = priceInsights?.priceLevel,
    typicalLowMinor = priceInsights?.typicalLowMinor,
    typicalHighMinor = priceInsights?.typicalHighMinor,
)

fun SearchResult.toPriceHistoryEntities(): List<PriceHistoryEntity> =
    priceInsights?.history.orEmpty().map { PriceHistoryEntity(searchKey, it.epochSecond, it.priceMinor) }

/** Null when the provider sent no insights for this search. */
fun SearchEntity.toPriceInsights(history: List<PriceHistoryEntity>): PriceInsights? {
    val insights = PriceInsights(
        lowestPriceMinor = lowestPriceMinor,
        priceLevel = priceLevel,
        typicalLowMinor = typicalLowMinor,
        typicalHighMinor = typicalHighMinor,
        history = history.sortedBy { it.epochSecond }.map { PricePoint(it.epochSecond, it.priceMinor) },
    )
    return insights.takeUnless { it == PriceInsights() }
}

fun SearchWithDetails.toDomain(): SearchSnapshot = SearchSnapshot(
    flights = results.sortedBy { it.result.position }.map { it.flight.toDomain() },
    fetchedAt = search.fetchedAt,
    priceInsights = search.toPriceInsights(priceHistory),
)

fun RecentSearchRow.toDomain() =
    RecentSearch(SearchQuery(originIata, destinationIata, date), fetchedAt, lowestPriceMinor)

fun DatePriceRow.toDomain() = DatePrice(date = date, lowestPriceMinor = lowestPriceMinor)

fun TripEntity.toDomain() = SavedTrip(
    tripId = tripId,
    flight = Flight(
        flightId = flightId,
        flightNumber = flightNumber,
        airline = airline,
        origin = Airport(originIata, originCity, originTimezone),
        destination = Airport(destinationIata, destinationCity, destinationTimezone),
        departureUtc = departureUtc,
        arrivalUtc = arrivalUtc,
        durationMinutes = durationMinutes,
        priceMinor = priceMinor,
        currency = currency,
        baggage = baggage,
        fetchedAt = fetchedAt,
        providerObservedAt = providerObservedAt,
        source = source,
        airlineLogo = airlineLogo,
        airplane = airplane,
        legroom = legroom,
        travelClass = travelClass,
    ),
    createdAt = createdAt,
    importSource = importSource,
)

fun SavedTrip.toEntity() = TripEntity(
    tripId = tripId,
    flightId = flight.flightId,
    flightNumber = flight.flightNumber,
    airline = flight.airline,
    originIata = flight.origin.iata,
    originCity = flight.origin.city,
    originTimezone = flight.origin.timezone,
    destinationIata = flight.destination.iata,
    destinationCity = flight.destination.city,
    destinationTimezone = flight.destination.timezone,
    departureUtc = flight.departureUtc,
    arrivalUtc = flight.arrivalUtc,
    durationMinutes = flight.durationMinutes,
    priceMinor = flight.priceMinor,
    currency = flight.currency,
    baggage = flight.baggage,
    fetchedAt = flight.fetchedAt,
    providerObservedAt = flight.providerObservedAt,
    source = flight.source,
    airlineLogo = flight.airlineLogo,
    airplane = flight.airplane,
    legroom = flight.legroom,
    travelClass = flight.travelClass,
    createdAt = createdAt,
    importSource = importSource,
)
