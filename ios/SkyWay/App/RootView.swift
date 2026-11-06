import SwiftUI

/// Four tabs, each with its own `NavigationStack(path:)` and typed `Route` destinations.
struct RootView: View {
    let container: AppContainer
    @Environment(Router.self) private var router

    var body: some View {
        @Bindable var router = router
        TabView(selection: $router.tab) {
            Tab("Поиск", systemImage: "magnifyingglass", value: AppTab.search) {
                TabStack(tab: .search, container: container) { SearchRoute(container: container) }
            }
            Tab("Избранное", systemImage: "heart", value: AppTab.favorites) {
                TabStack(tab: .favorites, container: container) { FavoritesRoute(container: container) }
            }
            Tab("Поездки", systemImage: "suitcase", value: AppTab.trips) {
                TabStack(tab: .trips, container: container) { TripsRoute(container: container) }
            }
            Tab("Сканер", systemImage: "qrcode.viewfinder", value: AppTab.scanner) {
                TabStack(tab: .scanner, container: container) { ScannerRoute(container: container) }
            }
        }
        .overlay { ToastOverlay() }
    }
}

/// One tab's stack. The namespace links list rows to their zoom transitions.
private struct TabStack<Root: View>: View {
    let tab: AppTab
    let container: AppContainer
    @ViewBuilder let root: () -> Root
    @Environment(Router.self) private var router
    @Namespace private var zoom

    var body: some View {
        NavigationStack(path: router.path(tab)) {
            root()
                .navigationDestination(for: Route.self) { route in
                    destination(route)
                }
        }
        .environment(\.currentTab, tab)
        .environment(\.zoomNamespace, zoom)
    }

    @ViewBuilder
    private func destination(_ route: Route) -> some View {
        switch route {
        case .results(let query):
            ResultsRoute(container: container, query: query)
                .id(query.key)
        case .flight(let id):
            FlightDetailsRoute(container: container, flightId: id)
                .navigationTransition(.zoom(sourceID: ZoomID.flight(id), in: zoom))
        case .trip(let id):
            TripDetailsRoute(container: container, tripId: id)
                .navigationTransition(.zoom(sourceID: ZoomID.trip(id), in: zoom))
        case .settings:
            SettingsRoute(container: container)
        case .accentPicker:
            AccentPickerRoute(container: container)
        }
    }
}

enum ZoomID {
    static func flight(_ id: String) -> String { "flight-\(id)" }
    static func trip(_ id: String) -> String { "trip-\(id)" }
}

extension EnvironmentValues {
    @Entry var zoomNamespace: Namespace.ID? = nil
}

extension View {
    /// Marks a row as the source of the zoom transition to its details screen.
    @ViewBuilder
    func zoomSource(_ id: String, in namespace: Namespace.ID?) -> some View {
        if let namespace {
            matchedTransitionSource(id: id, in: namespace)
        } else {
            self
        }
    }
}
