import Foundation
import SwiftUI

enum ThemeMode: String, CaseIterable, Sendable {
    case system, light, dark

    var title: String {
        switch self {
        case .system: "Система"
        case .light: "Светлая"
        case .dark: "Тёмная"
        }
    }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: nil
        case .light: .light
        case .dark: .dark
        }
    }
}

struct UserSettings: Equatable, Sendable {
    var themeMode: ThemeMode = .system
    var accent: AccentChoice = .blue
}

enum SettingsKeys {
    static let theme = "theme"
    static let accent = "accent"
}

@MainActor
protocol SettingsRepository: AnyObject {
    func observeSettings() -> AsyncStream<UserSettings>
    func setThemeMode(_ mode: ThemeMode)
    func setAccent(_ accent: AccentChoice)
}

/// UserDefaults-backed; the app root reads the same keys through `@AppStorage`.
@MainActor
final class UserDefaultsSettingsRepository: SettingsRepository {
    private let defaults: UserDefaults
    private var observers: [UUID: AsyncStream<UserSettings>.Continuation] = [:]

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    var current: UserSettings {
        UserSettings(
            themeMode: defaults.string(forKey: SettingsKeys.theme).flatMap(ThemeMode.init) ?? .system,
            accent: defaults.string(forKey: SettingsKeys.accent).flatMap(AccentChoice.init) ?? .blue
        )
    }

    func observeSettings() -> AsyncStream<UserSettings> {
        let (stream, continuation) = AsyncStream<UserSettings>.makeStream(bufferingPolicy: .bufferingNewest(1))
        let id = UUID()
        observers[id] = continuation
        continuation.yield(current)
        continuation.onTermination = { [weak self] _ in Task { @MainActor in self?.observers[id] = nil } }
        return stream
    }

    func setThemeMode(_ mode: ThemeMode) {
        defaults.set(mode.rawValue, forKey: SettingsKeys.theme)
        publish()
    }

    func setAccent(_ accent: AccentChoice) {
        defaults.set(accent.rawValue, forKey: SettingsKeys.accent)
        publish()
    }

    private func publish() {
        let value = current
        for continuation in observers.values { continuation.yield(value) }
    }
}
