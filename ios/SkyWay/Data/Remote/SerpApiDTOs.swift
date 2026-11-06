import Foundation

/// Top level of a SerpApi response. Each row decodes on its own, so one bad row never fails the answer.
struct SerpApiResponse: Decodable, Sendable {
    var error: String?
    var searchParameters: SerpApiSearchParameters?
    var bestFlights: [SerpApiRow]?
    var otherFlights: [SerpApiRow]?
    /// Decoded leniently: malformed insights must not fail the search.
    var priceInsights: SerpApiPriceInsights?

    enum CodingKeys: String, CodingKey {
        case error
        case searchParameters = "search_parameters"
        case bestFlights = "best_flights"
        case otherFlights = "other_flights"
        case priceInsights = "price_insights"
    }

    init(
        error: String? = nil, searchParameters: SerpApiSearchParameters? = nil,
        bestFlights: [SerpApiRow]? = nil, otherFlights: [SerpApiRow]? = nil,
        priceInsights: SerpApiPriceInsights? = nil
    ) {
        self.error = error
        self.searchParameters = searchParameters
        self.bestFlights = bestFlights
        self.otherFlights = otherFlights
        self.priceInsights = priceInsights
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        error = try container.decodeIfPresent(String.self, forKey: .error)
        searchParameters = try container.decodeIfPresent(SerpApiSearchParameters.self, forKey: .searchParameters)
        bestFlights = try container.decodeIfPresent([SerpApiRow].self, forKey: .bestFlights)
        otherFlights = try container.decodeIfPresent([SerpApiRow].self, forKey: .otherFlights)
        priceInsights = try? container.decodeIfPresent(SerpApiPriceInsights.self, forKey: .priceInsights)
    }
}

struct SerpApiSearchParameters: Decodable, Sendable {
    var currency: String?
}

/// One raw row: the strict option (nil when malformed) plus optional display extras.
struct SerpApiRow: Decodable, Sendable {
    var option: SerpApiFlightOption?
    var optionExtras: SerpApiOptionExtras?
    var segmentExtras: SerpApiSegmentExtras?

    private enum Keys: String, CodingKey { case flights }

    init(option: SerpApiFlightOption?, optionExtras: SerpApiOptionExtras? = nil, segmentExtras: SerpApiSegmentExtras? = nil) {
        self.option = option
        self.optionExtras = optionExtras
        self.segmentExtras = segmentExtras
    }

    init(from decoder: Decoder) throws {
        option = try? SerpApiFlightOption(from: decoder)
        optionExtras = try? SerpApiOptionExtras(from: decoder)
        segmentExtras = try? decoder.container(keyedBy: Keys.self)
            .decode([LenientFirst<SerpApiSegmentExtras>].self, forKey: .flights)
            .first?.value
    }
}

/// Decodes an array element without failing the whole array.
private struct LenientFirst<T: Decodable>: Decodable {
    var value: T?
    init(from decoder: Decoder) throws { value = try? T(from: decoder) }
}

struct SerpApiFlightOption: Decodable, Sendable {
    var price: Int64
    var flights: [SerpApiSegment]
    var totalDuration: Int?

    enum CodingKeys: String, CodingKey {
        case price, flights
        case totalDuration = "total_duration"
    }
}

struct SerpApiSegment: Decodable, Sendable {
    var departureAirport: SerpApiAirportTime
    var arrivalAirport: SerpApiAirportTime
    var flightNumber: String
    var airline: String
    var duration: Int

    enum CodingKeys: String, CodingKey {
        case departureAirport = "departure_airport"
        case arrivalAirport = "arrival_airport"
        case flightNumber = "flight_number"
        case airline, duration
    }
}

struct SerpApiAirportTime: Decodable, Sendable {
    var id: String
    var time: String
}

struct SerpApiOptionExtras: Decodable, Sendable {
    var airlineLogo: String?
    var carbonEmissions: SerpApiCarbonEmissions?

    enum CodingKeys: String, CodingKey {
        case airlineLogo = "airline_logo"
        case carbonEmissions = "carbon_emissions"
    }
}

struct SerpApiCarbonEmissions: Decodable, Sendable {
    var thisFlight: Int64?
    var typicalForThisRoute: Int64?
    var differencePercent: Int?

    enum CodingKeys: String, CodingKey {
        case thisFlight = "this_flight"
        case typicalForThisRoute = "typical_for_this_route"
        case differencePercent = "difference_percent"
    }
}

struct SerpApiSegmentExtras: Decodable, Sendable {
    var airlineLogo: String?
    var airplane: String?
    var legroom: String?
    var travelClass: String?
    var extensions: [String] = []

    enum CodingKeys: String, CodingKey {
        case airlineLogo = "airline_logo"
        case airplane, legroom
        case travelClass = "travel_class"
        case extensions
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        airlineLogo = try container.decodeIfPresent(String.self, forKey: .airlineLogo)
        airplane = try container.decodeIfPresent(String.self, forKey: .airplane)
        legroom = try container.decodeIfPresent(String.self, forKey: .legroom)
        travelClass = try container.decodeIfPresent(String.self, forKey: .travelClass)
        extensions = try container.decodeIfPresent([String].self, forKey: .extensions) ?? []
    }
}

struct SerpApiPriceInsights: Decodable, Sendable {
    var lowestPrice: Int64?
    var priceLevel: String?
    var typicalPriceRange: [Int64] = []
    var priceHistory: [[Int64]] = []

    enum CodingKeys: String, CodingKey {
        case lowestPrice = "lowest_price"
        case priceLevel = "price_level"
        case typicalPriceRange = "typical_price_range"
        case priceHistory = "price_history"
    }

    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        lowestPrice = try container.decodeIfPresent(Int64.self, forKey: .lowestPrice)
        priceLevel = try container.decodeIfPresent(String.self, forKey: .priceLevel)
        typicalPriceRange = try container.decodeIfPresent([Int64].self, forKey: .typicalPriceRange) ?? []
        priceHistory = try container.decodeIfPresent([[Int64]].self, forKey: .priceHistory) ?? []
    }
}
