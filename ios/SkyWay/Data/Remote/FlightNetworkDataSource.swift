import Foundation

/// Network boundary. Only the flight repository talks to it; UI never does.
protocol FlightNetworkDataSource: Sendable {
    /// Returns the raw provider answer or throws `FlightSourceError`.
    func searchFlights(_ query: SearchQuery, force: Bool) async throws(FlightSourceError) -> SerpApiResponse
}

enum SerpApiParameters {
    static let baseURL = URL(string: "https://serpapi.com/search.json")!

    static func build(_ query: SearchQuery, apiKey: String, force: Bool) -> [URLQueryItem] {
        var items = [
            URLQueryItem(name: "engine", value: "google_flights"),
            URLQueryItem(name: "type", value: "2"), // one way
            URLQueryItem(name: "departure_id", value: query.origin),
            URLQueryItem(name: "arrival_id", value: query.destination),
            URLQueryItem(name: "outbound_date", value: query.date),
            URLQueryItem(name: "adults", value: "1"),
            URLQueryItem(name: "travel_class", value: "1"), // economy
            URLQueryItem(name: "stops", value: "1"), // nonstop only
            URLQueryItem(name: "currency", value: "RUB"),
            URLQueryItem(name: "hl", value: "ru"),
            URLQueryItem(name: "api_key", value: apiKey),
        ]
        if force { items.append(URLQueryItem(name: "no_cache", value: "true")) }
        return items
    }
}

/// Calls SerpApi Google Flights directly from the device.
struct SerpApiNetworkDataSource: FlightNetworkDataSource {
    let apiKey: String
    var session: URLSession = .shared

    func searchFlights(_ query: SearchQuery, force: Bool) async throws(FlightSourceError) -> SerpApiResponse {
        if apiKey.trimmingCharacters(in: .whitespaces).isEmpty { throw .missingKey }
        var components = URLComponents(url: SerpApiParameters.baseURL, resolvingAgainstBaseURL: false)!
        components.queryItems = SerpApiParameters.build(query, apiKey: apiKey, force: force)
        var request = URLRequest(url: components.url!)
        request.timeoutInterval = 30

        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await session.data(for: request)
        } catch let error as URLError where error.code == .timedOut {
            throw .unavailable
        } catch {
            throw .offline
        }
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            throw Self.sourceError(status: http.statusCode, retryAfter: http.value(forHTTPHeaderField: "Retry-After"))
        }
        do {
            return try JSONDecoder().decode(SerpApiResponse.self, from: data)
        } catch {
            throw .invalidResponse
        }
    }

    static func sourceError(status: Int, retryAfter: String?) -> FlightSourceError {
        switch status {
        case 401, 403: .unauthorized
        case 429: .rateLimited(retryAfterSeconds: retryAfter.flatMap { Int($0) })
        default: .unavailable
        }
    }
}
