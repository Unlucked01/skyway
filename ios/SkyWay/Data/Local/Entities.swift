import Foundation
import SwiftData

// SwiftData schema mirroring the Android Room schema (data/local/Entities.kt).
// Airports are referenced by IATA (as Room's FK columns); parent → child links are
// relationships with cascade delete, so removing a search drops its results and history.

/// Airport reference data, seeded from airports.json.
@Model
final class AirportEntity {
    @Attribute(.unique) var iata: String
    var city: String
    var timezone: String

    init(iata: String, city: String, timezone: String) {
        self.iata = iata
        self.city = city
        self.timezone = timezone
    }
}

/// Latest known offer for a flight; refreshed in place by every search.
@Model
final class FlightEntity {
    @Attribute(.unique) var flightId: String
    var flightNumber: String
    var airline: String
    var originIata: String
    var destinationIata: String
    var departureUtc: String
    var arrivalUtc: String
    var durationMinutes: Int
    var priceMinor: Int64
    var currency: String
    var baggage: String?
    var fetchedAt: String
    var providerObservedAt: String?
    var source: String
    var airlineLogo: String?
    var airplane: String?
    var legroom: String?
    var travelClass: String?
    var carbonThisFlightGrams: Int64?
    var carbonTypicalGrams: Int64?
    var carbonDifferencePercent: Int?

    @Relationship(deleteRule: .cascade, inverse: \FlightAmenityEntity.flight)
    var amenities: [FlightAmenityEntity] = []
    @Relationship(deleteRule: .cascade, inverse: \FavoriteEntity.flight)
    var favorite: FavoriteEntity?
    @Relationship(deleteRule: .cascade, inverse: \SearchResultEntity.flight)
    var searchResults: [SearchResultEntity] = []

    init(flightId: String) {
        self.flightId = flightId
        flightNumber = ""
        airline = ""
        originIata = ""
        destinationIata = ""
        departureUtc = ""
        arrivalUtc = ""
        durationMinutes = 0
        priceMinor = 0
        currency = "RUB"
        fetchedAt = ""
        source = sourceSerpApi
    }
}

/// Amenity notes of a flight ("Wi-Fi", "Розетка"…), kept in provider order.
@Model
final class FlightAmenityEntity {
    var position: Int
    var text: String
    var flight: FlightEntity?

    init(position: Int, text: String, flight: FlightEntity) {
        self.position = position
        self.text = text
        self.flight = flight
    }
}

@Model
final class SearchEntity {
    @Attribute(.unique) var searchKey: String
    var originIata: String
    var destinationIata: String
    var date: String
    var fetchedAt: String
    var rejectedCount: Int
    // Price insights of the last fetch; all nil when the provider sent none.
    var lowestPriceMinor: Int64?
    var priceLevel: String?
    var typicalLowMinor: Int64?
    var typicalHighMinor: Int64?

    @Relationship(deleteRule: .cascade, inverse: \SearchResultEntity.search)
    var results: [SearchResultEntity] = []
    @Relationship(deleteRule: .cascade, inverse: \PriceHistoryEntity.search)
    var priceHistory: [PriceHistoryEntity] = []

    init(query: SearchQuery) {
        searchKey = query.key
        originIata = query.origin
        destinationIata = query.destination
        date = query.date
        fetchedAt = ""
        rejectedCount = 0
    }
}

/// Which flights the last fetch of a search returned, in provider order.
@Model
final class SearchResultEntity {
    var position: Int
    var search: SearchEntity?
    var flight: FlightEntity?

    init(position: Int, search: SearchEntity, flight: FlightEntity) {
        self.position = position
        self.search = search
        self.flight = flight
    }
}

@Model
final class PriceHistoryEntity {
    var epochSecond: Int64
    var priceMinor: Int64
    var search: SearchEntity?

    init(epochSecond: Int64, priceMinor: Int64, search: SearchEntity) {
        self.epochSecond = epochSecond
        self.priceMinor = priceMinor
        self.search = search
    }
}

@Model
final class FavoriteEntity {
    @Attribute(.unique) var flightId: String
    var addedAt: String
    var flight: FlightEntity?

    init(flightId: String, addedAt: String, flight: FlightEntity) {
        self.flightId = flightId
        self.addedAt = addedAt
        self.flight = flight
    }
}

/// A price snapshot copied from the flight at save time. Deliberately no relationships:
/// the trip must survive refreshes of flights and may come from a QR with unknown airports.
@Model
final class TripEntity {
    #Unique<TripEntity>([\.tripId], [\.flightId])
    #Index<TripEntity>([\.departureUtc])

    var tripId: String
    var flightId: String
    var flightNumber: String
    var airline: String
    var originIata: String
    var originCity: String
    var originTimezone: String
    var destinationIata: String
    var destinationCity: String
    var destinationTimezone: String
    var departureUtc: String
    var arrivalUtc: String
    var durationMinutes: Int
    var priceMinor: Int64
    var currency: String
    var baggage: String?
    var fetchedAt: String
    var providerObservedAt: String?
    var source: String
    var airlineLogo: String?
    var airplane: String?
    var legroom: String?
    var travelClass: String?
    var createdAt: String
    var importSource: String

    init(_ trip: SavedTrip) {
        let flight = trip.flight
        tripId = trip.tripId
        flightId = flight.flightId
        flightNumber = flight.flightNumber
        airline = flight.airline
        originIata = flight.origin.iata
        originCity = flight.origin.city
        originTimezone = flight.origin.timezone
        destinationIata = flight.destination.iata
        destinationCity = flight.destination.city
        destinationTimezone = flight.destination.timezone
        departureUtc = flight.departureUtc
        arrivalUtc = flight.arrivalUtc
        durationMinutes = flight.durationMinutes
        priceMinor = flight.priceMinor
        currency = flight.currency
        baggage = flight.baggage
        fetchedAt = flight.fetchedAt
        providerObservedAt = flight.providerObservedAt
        source = flight.source
        airlineLogo = flight.airlineLogo
        airplane = flight.airplane
        legroom = flight.legroom
        travelClass = flight.travelClass
        createdAt = trip.createdAt
        importSource = trip.importSource
    }
}

enum SkyWaySchema {
    static let models: [any PersistentModel.Type] = [
        AirportEntity.self, FlightEntity.self, FlightAmenityEntity.self, SearchEntity.self,
        SearchResultEntity.self, PriceHistoryEntity.self, FavoriteEntity.self, TripEntity.self,
    ]
}
