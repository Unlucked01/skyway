import Foundation
import Testing
@testable import SkyWay

/// ViewModels with fake repositories: state in, events in, effects out.
@MainActor
@Suite("ViewModels")
struct ViewModelTests {
    let now = Instant.parse("2026-11-05T10:00:00Z")!

    // MARK: Search

    @Test func searchValidatesAndNavigates() async {
        let trips = FakeTripRepository()
        let viewModel = SearchViewModel(airportRepository: FakeAirportRepository(), flightRepository: FakeFlightRepository(), tripRepository: trips, now: { now })
        let task = Task { await viewModel.start() }
        await settle()
        #expect(viewModel.state.originCity == "Париж")
        #expect(viewModel.state.date == "2026-11-19")

        let effects = await effects(viewModel.effects) {
            viewModel.send(.airportSelected(.destination, iata: "CDG"))
            viewModel.send(.submit)
            #expect(viewModel.state.error == "Выберите разные аэропорты")
            viewModel.send(.swapAirports)
            viewModel.send(.airportSelected(.destination, iata: "FRA"))
            viewModel.send(.dateSelected("2026-11-01"))
            viewModel.send(.submit)
            #expect(viewModel.state.error == "Выберите сегодняшнюю или будущую дату")
            viewModel.send(.dateSelected("2026-11-20"))
            viewModel.send(.submit)
        }
        #expect(viewModel.state.error == nil)
        #expect(effects == [.navigateToResults(SearchQuery(origin: "CDG", destination: "FRA", date: "2026-11-20"))])
        task.cancel()
    }

    @Test func searchShowsNearestTripWithDayCount() async throws {
        let trips = FakeTripRepository()
        trips.trips.value = [Fixtures.trip]
        let viewModel = SearchViewModel(airportRepository: FakeAirportRepository(), flightRepository: FakeFlightRepository(), tripRepository: trips, now: { now })
        let task = Task { await viewModel.start() }
        await settle()
        #expect(viewModel.state.nextTrip?.daysUntil == 14)
        let effects = await effects(viewModel.effects) { viewModel.send(.nextTripTapped) }
        #expect(effects == [.openTrip(Fixtures.trip.tripId)])
        task.cancel()
    }

    // MARK: Results

    @Test func resultsReadStoreSortAndMarkBest() async {
        let flights = FakeFlightRepository()
        let cheap = Fixtures.flight("AF1", departureUtc: "2026-11-19T15:00:00Z", minutes: 90, price: 500_000)
        let fast = Fixtures.flight("AF2", departureUtc: "2026-11-19T08:00:00Z", minutes: 60, price: 900_000)
        flights.snapshot.value = SearchSnapshot(flights: [fast, cheap], fetchedAt: "2026-11-05T09:00:00Z")
        let viewModel = ResultsViewModel(query: Fixtures.query, flightRepository: flights, airportRepository: FakeAirportRepository(), now: { now })
        let task = Task { await viewModel.start() }
        await settle()

        #expect(flights.refreshes == [false], "first open refreshes without force")
        #expect(viewModel.state.flights.map(\.flightNumber) == ["AF1", "AF2"])
        #expect(viewModel.state.bestFlightId == cheap.flightId)
        viewModel.send(.sortChanged(.duration))
        #expect(viewModel.state.flights.map(\.flightNumber) == ["AF2", "AF1"])
        viewModel.send(.sortChanged(.departure))
        #expect(viewModel.state.flights.map(\.flightNumber) == ["AF2", "AF1"])
        #expect(viewModel.state.title == "Париж → Франкфурт")
        task.cancel()
    }

    @Test func resultsEffectsForDatesFavouritesAndRefresh() async {
        let flights = FakeFlightRepository()
        flights.refreshResult = .usedCache
        let viewModel = ResultsViewModel(query: Fixtures.query, flightRepository: flights, airportRepository: FakeAirportRepository(), now: { now })
        let task = Task { await viewModel.start() }
        await settle()
        flights.refreshResult = .failed("Подождите 15 секунд перед обновлением")

        let effects = await effects(viewModel.effects) {
            viewModel.send(.dateSelected(Fixtures.query.date))
            viewModel.send(.dateSelected("2026-11-20"))
            viewModel.send(.toggleFavorite("x", enabled: true))
            await viewModel.refreshAndWait()
        }
        var next = Fixtures.query
        next.date = "2026-11-20"
        #expect(effects == [.openDate(next), .showMessage("Подождите 15 секунд перед обновлением")])
        #expect(viewModel.state.favoriteIds == ["x"])
        #expect(viewModel.state.errorMessage == "Подождите 15 секунд перед обновлением")
        task.cancel()
    }

    @Test func dateStripSkipsPastDaysAndFillsCachedPrices() {
        let strip = ResultsViewModel.dateStrip(
            date: "2026-11-19",
            cached: [DatePrice(date: "2026-11-18", lowestPriceMinor: 720_000), DatePrice(date: "2026-11-20", lowestPriceMinor: nil)],
            today: "2026-11-17"
        )
        #expect(strip.map(\.date) == ["2026-11-17", "2026-11-18", "2026-11-19", "2026-11-20", "2026-11-21", "2026-11-22"])
        #expect(strip[1].lowestPriceMinor == 720_000)
        #expect(strip[3].lowestPriceMinor == nil)
    }

    // MARK: Flight details

    @Test func firstSavedTripAsksForNotifications() async {
        let flights = FakeFlightRepository()
        flights.flight.value = Fixtures.flight
        let trips = FakeTripRepository()
        trips.saveResult = .saved(id: "new", isFirstTrip: true)
        let viewModel = FlightDetailsViewModel(flightId: Fixtures.flight.flightId, flightRepository: flights, tripRepository: trips)
        let task = Task { await viewModel.start() }
        await settle()

        let effects = await effects(viewModel.effects) {
            viewModel.send(.saveTapped)
            guard case .content(_, _, let pending, _) = viewModel.state else { Issue.record("no content"); return }
            #expect(pending == Fixtures.flight)
            viewModel.send(.confirmSave)
        }
        #expect(effects == [.requestNotificationPermission, .openTrip("new")])
        guard case .content(_, _, let pending, let saving) = viewModel.state else { return }
        #expect(pending == nil && !saving)
        task.cancel()
    }

    @Test func changedOfferAsksAgainWithNewPrice() async {
        let flights = FakeFlightRepository()
        flights.flight.value = Fixtures.flight
        var newer = Fixtures.flight
        newer.priceMinor = 999_00
        let trips = FakeTripRepository()
        trips.saveResult = .changed(newer)
        let viewModel = FlightDetailsViewModel(flightId: Fixtures.flight.flightId, flightRepository: flights, tripRepository: trips)
        let task = Task { await viewModel.start() }
        await settle()
        let effects = await effects(viewModel.effects) {
            viewModel.send(.saveTapped)
            viewModel.send(.confirmSave)
        }
        #expect(effects == [.showMessage("Условия изменились. Подтвердите новую цену")])
        guard case .content(_, _, let pending, _) = viewModel.state else { return }
        #expect(pending == newer)
        task.cancel()
    }

    // MARK: Trips

    @Test func tripsSplitDeleteAndUndo() async {
        let trips = FakeTripRepository()
        let future = try! TripCodec.decode(Fixtures.data("trip-qr-android.txt"))
        var past = Fixtures.trip
        past.tripId = "00000000-0000-0000-0000-000000000009"
        trips.trips.value = [future, past]
        let viewModel = TripsViewModel(tripRepository: trips, now: { Instant.parse("2026-11-20T00:00:00Z")! })
        let task = Task { await viewModel.start() }
        await settle()
        #expect(viewModel.state == .content(upcoming: [future], past: [past], nearestDaysUntil: 22))

        let effects = await effects(viewModel.effects) {
            viewModel.send(.delete(future.tripId))
            await settle()
            #expect(viewModel.state == .content(upcoming: [], past: [past], nearestDaysUntil: nil))
            viewModel.send(.undoDelete)
            await settle()
        }
        #expect(effects == [.showUndo])
        #expect(viewModel.state == .content(upcoming: [future], past: [past], nearestDaysUntil: 22))
        trips.trips.value = []
        await settle()
        #expect(viewModel.state == .empty)
        task.cancel()
    }

    // MARK: Scanner

    @Test func scannerPreviewsThenImportsFirstTrip() async {
        let trips = FakeTripRepository()
        let viewModel = ScannerViewModel(tripRepository: trips, qrReader: VisionQrImageReader())
        let payload = Fixtures.data("trip-qr-android.txt")
        let effects = await effects(viewModel.effects) {
            viewModel.send(.startScanning)
            viewModel.send(.codeDetected(payload))
            #expect(viewModel.state.preview?.flight.flightNumber == "TK414")
            #expect(trips.imported.isEmpty, "nothing is stored before confirmation")
            viewModel.send(.codeDetected(payload))
            viewModel.send(.importTapped)
        }
        let id = try! TripCodec.decode(payload).tripId
        #expect(effects == [.codeFound, .requestNotificationPermission, .openTrip(id)])
        #expect(viewModel.state == ScannerState())
    }

    @Test func scannerRejectsForeignQr() {
        let viewModel = ScannerViewModel(tripRepository: FakeTripRepository(), qrReader: VisionQrImageReader())
        viewModel.send(.startScanning)
        viewModel.send(.codeDetected(Data("https://example.com".utf8)))
        #expect(viewModel.state.preview == nil)
        #expect(viewModel.state.error == "Неподходящий QR SkyWay")
        #expect(!viewModel.state.isScanning)
    }

    @Test func scannerDuplicateOpensExistingWithMessage() async {
        let trips = FakeTripRepository()
        trips.importResult = .duplicate(id: "existing")
        let viewModel = ScannerViewModel(tripRepository: trips, qrReader: VisionQrImageReader())
        let effects = await effects(viewModel.effects) {
            viewModel.send(.codeDetected(Fixtures.data("trip-qr-android.txt")))
            viewModel.send(.importTapped)
        }
        #expect(effects == [.codeFound, .showMessage("Поездка уже добавлена"), .openTrip("existing")])
    }

    // MARK: Favorites & Settings

    @Test func favouritesRemoveAndUndo() async {
        let flights = FakeFlightRepository()
        flights.favoriteIds.value = ["a"]
        let viewModel = FavoritesViewModel(flightRepository: flights)
        let effects = await effects(viewModel.effects) {
            viewModel.send(.remove("a"))
            #expect(flights.favoriteIds.value.isEmpty)
            viewModel.send(.undoRemove)
        }
        #expect(effects == [.showUndo])
        #expect(flights.favoriteIds.value == ["a"])
    }

    @Test func settingsPersistThemeAndClearCache() async {
        let defaults = UserDefaults(suiteName: "settings-test-\(UUID().uuidString)")!
        let settings = UserDefaultsSettingsRepository(defaults: defaults)
        let flights = FakeFlightRepository()
        flights.snapshot.value = SearchSnapshot(flights: [Fixtures.flight], fetchedAt: "x")
        let viewModel = SettingsViewModel(settingsRepository: settings, flightRepository: flights, appVersion: "1.0")
        let task = Task { await viewModel.start() }
        await settle()
        let effects = await effects(viewModel.effects) {
            viewModel.send(.themeSelected(.dark))
            viewModel.send(.accentSelected(.teal))
            viewModel.send(.clearCacheTapped)
        }
        await settle()
        #expect(viewModel.state == .content(themeMode: .dark, accent: .teal, appVersion: "1.0"))
        #expect(defaults.string(forKey: SettingsKeys.theme) == "dark")
        #expect(effects == [.showMessage("Кэш поиска очищен")])
        #expect(flights.snapshot.value.flights.isEmpty)
        task.cancel()
    }
}
