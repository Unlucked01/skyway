import Foundation

let sourceSerpApi = "SerpApi / Google Flights"
let sourceQrImport = "Импорт QR"
let importSourceLocal = "LOCAL"
let importSourceQr = "QR"

struct Airport: Codable, Hashable, Sendable, Identifiable {
    var iata: String
    var city: String
    var timezone: String

    var id: String { iata }
}

struct CarbonEmissions: Codable, Hashable, Sendable {
    var thisFlightGrams: Int64?
    var typicalForRouteGrams: Int64?
    var differencePercent: Int?

    var isEmpty: Bool { thisFlightGrams == nil && typicalForRouteGrams == nil && differencePercent == nil }
}

/** A nonstop offer. Times are UTC ISO-8601 strings ("2026-11-19T09:00:00Z"), prices in kopecks. */
struct Flight: Codable, Hashable, Sendable, Identifiable {
    var flightId: String
    var flightNumber: String
    var airline: String
    var origin: Airport
    var destination: Airport
    var departureUtc: String
    var arrivalUtc: String
    var durationMinutes: Int
    var priceMinor: Int64
    var currency: String = "RUB"
    var baggage: String?
    var fetchedAt: String
    var providerObservedAt: String?
    var source: String = sourceSerpApi
    // Optional provider details for display; never part of the QR payload or flight identity.
    var airlineLogo: String?
    var airplane: String?
    var legroom: String?
    var travelClass: String?
    var amenities: [String] = []
    var carbonEmissions: CarbonEmissions?

    var id: String { flightId }
}

/** Google Flights price insights for one search; prices in kopecks. Stored, deliberately not shown. */
struct PriceInsights: Hashable, Sendable {
    var lowestPriceMinor: Int64?
    var priceLevel: String?
    var typicalLowMinor: Int64?
    var typicalHighMinor: Int64?
    var history: [PricePoint] = []

    var isEmpty: Bool { self == PriceInsights() }
}

struct PricePoint: Hashable, Sendable {
    var epochSecond: Int64
    var priceMinor: Int64
}

/** One-way, one adult, economy, RUB, nonstop: the only search the app supports. */
struct SearchQuery: Hashable, Sendable, Codable {
    var origin: String
    var destination: String
    var date: String

    var key: String { "\(origin)|\(destination)|\(date)|1|ECONOMY|RUB|NONSTOP" }
}

/** A cached search; `lowestPriceMinor` is nil when it returned no flights. */
struct RecentSearch: Hashable, Sendable {
    var query: SearchQuery
    var fetchedAt: String
    var lowestPriceMinor: Int64?
}

/** Cheapest cached offer for a date of the same route; nil price means a cached empty result. */
struct DatePrice: Hashable, Sendable {
    var date: String
    var lowestPriceMinor: Int64?
}

/** Normalized provider answer, ready to be written to SwiftData. */
struct SearchResult: Sendable {
    var searchKey: String
    var fetchedAt: String
    var flights: [Flight]
    var rejectedCount = 0
    var priceInsights: PriceInsights?
}

/** What the store currently holds for a query; `fetchedAt` is nil when it was never fetched. */
struct SearchSnapshot: Hashable, Sendable {
    var flights: [Flight] = []
    var fetchedAt: String?
    var priceInsights: PriceInsights?
}

struct SavedTrip: Codable, Hashable, Sendable, Identifiable {
    var tripId: String
    var flight: Flight
    var createdAt: String
    var importSource: String = importSourceLocal

    var id: String { tripId }
    var isImported: Bool { importSource == importSourceQr }
}

enum RefreshResult: Equatable, Sendable {
    case updated
    case usedCache
    case failed(String)
}

enum SaveResult: Equatable, Sendable {
    /// `isFirstTrip`: the list was empty before, so the UI may ask for notification permission.
    case saved(id: String, isFirstTrip: Bool)
    case existing(id: String)
    case changed(Flight)
    case rejected(String)
}

enum ImportResult: Equatable, Sendable {
    case saved(id: String, isFirstTrip: Bool)
    case duplicate(id: String)
    case conflict(id: String)
    case rejected(String)
}
