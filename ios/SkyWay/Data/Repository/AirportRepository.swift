import Foundation
import SwiftData

@MainActor
protocol AirportRepository: AnyObject {
    func observeAirports() -> AsyncStream<[Airport]>
    /// IATA → airport, used to normalize provider answers and join stored flights.
    func airportLookup() -> [String: Airport]
}

@MainActor
final class SwiftDataAirportRepository: AirportRepository {
    private let store: LocalStore
    private let loadSeed: () -> [Airport]
    private var seeded = false

    init(store: LocalStore, loadSeed: @escaping () -> [Airport] = BundledAirports.load) {
        self.store = store
        self.loadSeed = loadSeed
    }

    func observeAirports() -> AsyncStream<[Airport]> {
        ensureSeeded()
        return store.observe { [store] in
            store.fetch(FetchDescriptor<AirportEntity>(sortBy: [SortDescriptor(\.city)])).map(\.domain)
        }
    }

    func airportLookup() -> [String: Airport] {
        ensureSeeded()
        return Dictionary(store.fetch(FetchDescriptor<AirportEntity>()).map { ($0.iata, $0.domain) }, uniquingKeysWith: { a, _ in a })
    }

    /// Upserts once per process so the table always matches the bundled reference file.
    func ensureSeeded() {
        guard !seeded else { return }
        let seed = loadSeed()
        try? store.write { context in
            let existing = Dictionary(
                ((try? context.fetch(FetchDescriptor<AirportEntity>())) ?? []).map { ($0.iata, $0) },
                uniquingKeysWith: { a, _ in a }
            )
            for airport in seed {
                if let row = existing[airport.iata] {
                    if row.city != airport.city { row.city = airport.city }
                    if row.timezone != airport.timezone { row.timezone = airport.timezone }
                } else {
                    context.insert(AirportEntity(iata: airport.iata, city: airport.city, timezone: airport.timezone))
                }
            }
        }
        seeded = true
    }
}

enum BundledAirports {
    static func load() -> [Airport] {
        guard let url = Bundle.main.url(forResource: "airports", withExtension: "json"),
              let data = try? Data(contentsOf: url)
        else { return [] }
        return (try? JSONDecoder().decode([Airport].self, from: data)) ?? []
    }
}
