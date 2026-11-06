#if DEBUG
import Foundation
import SwiftData

/// DEBUG ONLY: `skyway://debug/<screen>` links that open demo screens for verification
/// screenshots (`xcrun simctl openurl booted skyway://debug/flight`). Not compiled into Release.
@MainActor
enum DebugLinks {
    static func handle(_ url: URL, container: AppContainer, router: Router) -> Bool {
        guard url.scheme == "skyway", url.host() == "debug" else { return false }
        let screen = url.pathComponents.dropFirst().first ?? ""
        let searches = container.store.fetch(FetchDescriptor<SearchEntity>(sortBy: [SortDescriptor(\.fetchedAt, order: .reverse)]))
        let latest = searches.first.map { SearchQuery(origin: $0.originIata, destination: $0.destinationIata, date: $0.date) }
        let trips = container.store.fetch(FetchDescriptor<TripEntity>(sortBy: [SortDescriptor(\.departureUtc)]))
        let now = Instant.stamp(Date())
        switch screen {
        case "results":
            guard let latest else { return false }
            show(.search, [.results(latest)], router)
        case "flight":
            guard let latest, let best = searches.first?.results.compactMap(\.flight).min(by: { $0.priceMinor < $1.priceMinor }) else { return false }
            show(.search, [.results(latest), .flight(best.flightId)], router)
        case "uncached":
            // A route that is not in the cache: loading (with -stallNetwork) or "Нет сохранённой выдачи".
            let date = LocalDay.adding(days: 30, to: LocalDay.format(Date(), in: .current))!
            show(.search, [.results(SearchQuery(origin: "SVO", destination: "IST", date: date))], router)
        case "settings":
            show(.search, [.settings], router)
        case "airport":
            show(.search, [], router)
            router.debugPicker = .origin
        case "trip":
            guard let next = trips.first(where: { $0.departureUtc >= now }) else { return false }
            router.open(URL(string: "skyway://trip/\(next.tripId)")!)
        case "imported-trip":
            guard let imported = trips.first(where: { $0.importSource == importSourceQr }) else { return false }
            router.open(URL(string: "skyway://trip/\(imported.tripId)")!)
        case "favorites": show(.favorites, [], router)
        case "trips": show(.trips, [], router)
        case "scanner": show(.scanner, [], router)
        case "search": show(.search, [], router)
        default: return false
        }
        return true
    }

    private static func show(_ tab: AppTab, _ path: [Route], _ router: Router) {
        router.tab = tab
        router.path(tab).wrappedValue = path
    }
}

/// Network that never answers, to capture the loading skeletons (`-stallNetwork`).
struct StalledNetworkDataSource: FlightNetworkDataSource {
    func searchFlights(_ query: SearchQuery, force: Bool) async throws(FlightSourceError) -> SerpApiResponse {
        try? await Task.sleep(for: .seconds(3600))
        throw .unavailable
    }
}
#endif
