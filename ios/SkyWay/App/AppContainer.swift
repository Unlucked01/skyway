import Foundation
import SwiftUI
@preconcurrency import UserNotifications

/// Manual DI: builds the store, repositories and system services once; screens get factories.
@MainActor
final class AppContainer {
    let store: LocalStore
    let airportRepository: AirportRepository
    let flightRepository: FlightRepository
    let tripRepository: TripRepository
    let settingsRepository: UserDefaultsSettingsRepository
    let liveActivities: LiveActivityController
    let qrReader: QrImageReading
    let appVersion: String

    init(inMemory: Bool = false, apiKey: String = AppContainer.bundledApiKey) {
        // A broken store must not brick the app: fall back to memory and keep working.
        let store = (try? LocalStore(inMemory: inMemory)) ?? (try! LocalStore(inMemory: true))
        self.store = store
        let airports = SwiftDataAirportRepository(store: store)
        airportRepository = airports
        liveActivities = LiveActivityController()
        let reminders: TripReminderScheduler = inMemory ? NoReminders() : SystemReminderScheduler(liveActivities: liveActivities)
        flightRepository = OfflineFirstFlightRepository(
            store: store,
            network: Self.network(apiKey: apiKey),
            airports: airports
        )
        tripRepository = SwiftDataTripRepository(store: store, airports: airports, reminders: reminders)
        settingsRepository = UserDefaultsSettingsRepository()
        qrReader = VisionQrImageReader()
        appVersion = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0"
    }

    /// `SERPAPI_API_KEY` from Config/Secrets.xcconfig → Info.plist.
    nonisolated static var bundledApiKey: String {
        let value = Bundle.main.object(forInfoDictionaryKey: "SerpApiApiKey") as? String ?? ""
        return value.hasPrefix("$(") ? "" : value
    }

    private static func network(apiKey: String) -> FlightNetworkDataSource {
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("-stallNetwork") { return StalledNetworkDataSource() }
        #endif
        return SerpApiNetworkDataSource(apiKey: apiKey)
    }

    // MARK: - ViewModel factories

    func searchViewModel() -> SearchViewModel {
        SearchViewModel(airportRepository: airportRepository, flightRepository: flightRepository, tripRepository: tripRepository)
    }

    func resultsViewModel(_ query: SearchQuery) -> ResultsViewModel {
        ResultsViewModel(query: query, flightRepository: flightRepository, airportRepository: airportRepository)
    }

    func flightViewModel(_ id: String) -> FlightDetailsViewModel {
        FlightDetailsViewModel(flightId: id, flightRepository: flightRepository, tripRepository: tripRepository)
    }

    func tripsViewModel() -> TripsViewModel { TripsViewModel(tripRepository: tripRepository) }

    func tripViewModel(_ id: String) -> TripDetailsViewModel {
        TripDetailsViewModel(tripId: id, tripRepository: tripRepository, flightRepository: flightRepository)
    }

    func favoritesViewModel() -> FavoritesViewModel { FavoritesViewModel(flightRepository: flightRepository) }

    func scannerViewModel() -> ScannerViewModel { ScannerViewModel(tripRepository: tripRepository, qrReader: qrReader) }

    func settingsViewModel() -> SettingsViewModel {
        SettingsViewModel(settingsRepository: settingsRepository, flightRepository: flightRepository, appVersion: appVersion)
    }

    // MARK: - System

    /// Asked only after the first trip is saved or imported.
    func requestNotificationPermission() async -> Bool {
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        guard ReminderPlanner.shouldRequestNotificationPermission(isFirstTrip: true, alreadyDetermined: settings.authorizationStatus != .notDetermined) else {
            return settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
        }
        let granted = (try? await center.requestAuthorization(options: [.alert, .sound, .badge])) ?? false
        if granted { tripRepository.rescheduleReminders() }
        return granted
    }

    /// Countdowns for trips that entered the 6-hour window while the app was closed.
    func syncLiveActivities() {
        let trips = store.fetch(.init(sortBy: [SortDescriptor(\TripEntity.departureUtc)])).map(\.domain)
        liveActivities.sync(trips: trips)
    }
}

extension EnvironmentValues {
    @Entry var container: AppContainer? = nil
}
