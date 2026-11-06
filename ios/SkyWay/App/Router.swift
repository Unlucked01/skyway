import Foundation
import Observation
import SwiftUI

enum AppTab: String, Hashable, CaseIterable, Sendable {
    case search, favorites, trips, scanner
}

/// Typed destinations pushed onto a tab's `NavigationStack`.
enum Route: Hashable, Sendable {
    case results(SearchQuery)
    case flight(String)
    case trip(String)
    case settings
    case accentPicker
}

/// Navigation state: the selected tab and one path per tab (each tab keeps its own stack).
@Observable
@MainActor
final class Router {
    var tab: AppTab = .search
    var searchPath: [Route] = []
    var favoritesPath: [Route] = []
    var tripsPath: [Route] = []
    var scannerPath: [Route] = []
    #if DEBUG
    /// Opens the airport picker on Search (debug screenshot links only).
    var debugPicker: AirportField?
    #endif

    func path(_ tab: AppTab) -> Binding<[Route]> {
        switch tab {
        case .search: Binding { self.searchPath } set: { self.searchPath = $0 }
        case .favorites: Binding { self.favoritesPath } set: { self.favoritesPath = $0 }
        case .trips: Binding { self.tripsPath } set: { self.tripsPath = $0 }
        case .scanner: Binding { self.scannerPath } set: { self.scannerPath = $0 }
        }
    }

    func push(_ route: Route, in tab: AppTab) {
        path(tab).wrappedValue.append(route)
    }

    /// Replaces the top screen (a day in the date strip replaces the results, not stacks them).
    func replaceTop(with route: Route, in tab: AppTab) {
        var stack = path(tab).wrappedValue
        if !stack.isEmpty { stack.removeLast() }
        stack.append(route)
        path(tab).wrappedValue = stack
    }

    func pop(in tab: AppTab) {
        var stack = path(tab).wrappedValue
        if !stack.isEmpty { stack.removeLast() }
        path(tab).wrappedValue = stack
    }

    /// Switches tab, keeping that tab's stack (like `navigateToTopLevel` with restoreState).
    func select(_ tab: AppTab) {
        self.tab = tab
    }

    /// `skyway://trip/{id}`, `skyway://trips`, `skyway://scanner`.
    @discardableResult
    func open(_ url: URL) -> Bool {
        guard url.scheme == "skyway" else { return false }
        switch url.host() {
        case "trip":
            let id = url.pathComponents.dropFirst().first ?? ""
            guard !id.isEmpty else { return false }
            tab = .trips
            tripsPath = [.trip(id)]
        case "trips":
            tab = .trips
        case "scanner":
            tab = .scanner
        default:
            return false
        }
        return true
    }

    /// Home Screen quick actions switch tabs; they never stack a deep link onto Search.
    func handleQuickAction(_ type: String) {
        switch type {
        case QuickAction.scan: select(.scanner)
        case QuickAction.trips: select(.trips)
        default: break
        }
    }
}

enum QuickAction {
    static let scan = "ru.skyway.app.scan"
    static let trips = "ru.skyway.app.trips"
}

extension EnvironmentValues {
    /// The tab whose stack the current screen lives in.
    @Entry var currentTab: AppTab = .search
}
