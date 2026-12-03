package ru.skyway.app.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/** Airport reference data, seeded from assets/airports.json. */
@Entity(tableName = "airports")
data class AirportEntity(
    @PrimaryKey val iata: String,
    val city: String,
    val timezone: String,
)

/** Latest known offer for a flight; refreshed in place by every search. */
@Entity(
    tableName = "flights",
    foreignKeys = [
        ForeignKey(entity = AirportEntity::class, parentColumns = ["iata"], childColumns = ["originIata"]),
        ForeignKey(entity = AirportEntity::class, parentColumns = ["iata"], childColumns = ["destinationIata"]),
    ],
    indices = [Index("originIata"), Index("destinationIata")],
)
data class FlightEntity(
    @PrimaryKey val flightId: String,
    val flightNumber: String,
    val airline: String,
    val originIata: String,
    val destinationIata: String,
    val departureUtc: String,
    val arrivalUtc: String,
    val durationMinutes: Int,
    val priceMinor: Long,
    val currency: String,
    val baggage: String?,
    val fetchedAt: String,
    val providerObservedAt: String?,
    val source: String,
    val airlineLogo: String?,
    val airplane: String?,
    val legroom: String?,
    val travelClass: String?,
    val carbonThisFlightGrams: Long?,
    val carbonTypicalGrams: Long?,
    val carbonDifferencePercent: Int?,
)

/** Amenity notes of a flight ("Wi-Fi", "Розетка"…), kept in provider order. */
@Entity(
    tableName = "flight_amenities",
    primaryKeys = ["flightId", "position"],
    foreignKeys = [
        ForeignKey(
            entity = FlightEntity::class,
            parentColumns = ["flightId"],
            childColumns = ["flightId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class FlightAmenityEntity(
    val flightId: String,
    val position: Int,
    val text: String,
)

@Entity(
    tableName = "searches",
    foreignKeys = [
        ForeignKey(entity = AirportEntity::class, parentColumns = ["iata"], childColumns = ["originIata"]),
        ForeignKey(entity = AirportEntity::class, parentColumns = ["iata"], childColumns = ["destinationIata"]),
    ],
    indices = [Index("originIata"), Index("destinationIata")],
)
data class SearchEntity(
    @PrimaryKey val searchKey: String,
    val originIata: String,
    val destinationIata: String,
    val date: String,
    val fetchedAt: String,
    val rejectedCount: Int,
    // Price insights of the last fetch; all null when the provider sent none.
    val lowestPriceMinor: Long?,
    val priceLevel: String?,
    val typicalLowMinor: Long?,
    val typicalHighMinor: Long?,
)

@Entity(
    tableName = "price_history",
    primaryKeys = ["searchKey", "epochSecond"],
    foreignKeys = [
        ForeignKey(
            entity = SearchEntity::class,
            parentColumns = ["searchKey"],
            childColumns = ["searchKey"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PriceHistoryEntity(
    val searchKey: String,
    val epochSecond: Long,
    val priceMinor: Long,
)

/** Result of the recent-searches query. */
data class RecentSearchRow(
    val originIata: String,
    val destinationIata: String,
    val date: String,
    val fetchedAt: String,
    val lowestPriceMinor: Long?,
)

/** Result of the neighbouring-dates query. */
data class DatePriceRow(
    val date: String,
    val lowestPriceMinor: Long?,
)

/** Which flights the last fetch of a search returned, in provider order. */
@Entity(
    tableName = "search_results",
    primaryKeys = ["searchKey", "flightId"],
    foreignKeys = [
        ForeignKey(
            entity = SearchEntity::class,
            parentColumns = ["searchKey"],
            childColumns = ["searchKey"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = FlightEntity::class,
            parentColumns = ["flightId"],
            childColumns = ["flightId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("flightId")],
)
data class SearchResultEntity(
    val searchKey: String,
    val flightId: String,
    val position: Int,
)

@Entity(
    tableName = "favorites",
    foreignKeys = [
        ForeignKey(
            entity = FlightEntity::class,
            parentColumns = ["flightId"],
            childColumns = ["flightId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class FavoriteEntity(
    @PrimaryKey val flightId: String,
    val addedAt: String,
)

/**
 * A price snapshot copied from the flight at save time. Deliberately no foreign keys:
 * the trip must survive refreshes of `flights` and may come from a QR with unknown airports.
 */
@Entity(
    tableName = "trips",
    indices = [Index(value = ["flightId"], unique = true), Index("departureUtc")],
)
data class TripEntity(
    @PrimaryKey val tripId: String,
    val flightId: String,
    val flightNumber: String,
    val airline: String,
    val originIata: String,
    val originCity: String,
    val originTimezone: String,
    val destinationIata: String,
    val destinationCity: String,
    val destinationTimezone: String,
    val departureUtc: String,
    val arrivalUtc: String,
    val durationMinutes: Int,
    val priceMinor: Long,
    val currency: String,
    val baggage: String?,
    val fetchedAt: String,
    val providerObservedAt: String?,
    val source: String,
    val airlineLogo: String?,
    val airplane: String?,
    val legroom: String?,
    val travelClass: String?,
    val createdAt: String,
    val importSource: String,
)

/** Flight row joined with its two airports and amenities. */
data class FlightWithAirports(
    @Embedded val flight: FlightEntity,
    @Relation(parentColumn = "originIata", entityColumn = "iata")
    val origin: AirportEntity,
    @Relation(parentColumn = "destinationIata", entityColumn = "iata")
    val destination: AirportEntity,
    @Relation(parentColumn = "flightId", entityColumn = "flightId")
    val amenities: List<FlightAmenityEntity>,
)

/** One search result entry joined with its full flight details. */
data class SearchResultWithFlight(
    @Embedded val result: SearchResultEntity,
    @Relation(entity = FlightEntity::class, parentColumn = "flightId", entityColumn = "flightId")
    val flight: FlightWithAirports,
)

/** Atomic Room snapshot of a search with its ordered flights and price history. */
data class SearchWithDetails(
    @Embedded val search: SearchEntity,
    @Relation(entity = SearchResultEntity::class, parentColumn = "searchKey", entityColumn = "searchKey")
    val results: List<SearchResultWithFlight>,
    @Relation(parentColumn = "searchKey", entityColumn = "searchKey")
    val priceHistory: List<PriceHistoryEntity>,
)
