import Foundation
import Observation

enum SettingsState: Equatable, Sendable {
    case loading
    case content(themeMode: ThemeMode, accent: AccentChoice, appVersion: String)
}

enum SettingsEvent: Equatable, Sendable {
    case themeSelected(ThemeMode)
    case accentSelected(AccentChoice)
    case accentTapped
    case clearCacheTapped
    case backTapped
}

enum SettingsEffect: Equatable, Sendable {
    case showMessage(String)
    case openAccentPicker
    case navigateBack
}

@Observable
@MainActor
final class SettingsViewModel {
    private(set) var state: SettingsState = .loading
    @ObservationIgnored private let settingsRepository: SettingsRepository
    @ObservationIgnored private let flightRepository: FlightRepository
    @ObservationIgnored private let appVersion: String
    @ObservationIgnored private let channel = EffectChannel<SettingsEffect>()

    var effects: AsyncStream<SettingsEffect> { channel.stream() }

    init(settingsRepository: SettingsRepository, flightRepository: FlightRepository, appVersion: String) {
        self.settingsRepository = settingsRepository
        self.flightRepository = flightRepository
        self.appVersion = appVersion
    }

    func start() async {
        await collect([
            each(settingsRepository.observeSettings()) { [weak self] settings in
                guard let self else { return }
                state = .content(themeMode: settings.themeMode, accent: settings.accent, appVersion: appVersion)
            },
        ])
    }

    func send(_ event: SettingsEvent) {
        switch event {
        case .themeSelected(let mode):
            settingsRepository.setThemeMode(mode)
        case .accentSelected(let accent):
            settingsRepository.setAccent(accent)
        case .accentTapped:
            channel.send(.openAccentPicker)
        case .clearCacheTapped:
            do {
                try flightRepository.clearSearchCache()
                channel.send(.showMessage("Кэш поиска очищен"))
            } catch {
                channel.send(.showMessage("Не удалось очистить кэш"))
            }
        case .backTapped:
            channel.send(.navigateBack)
        }
    }
}
