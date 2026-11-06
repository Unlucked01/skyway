import SwiftUI

struct FavoritesRoute: View {
    @State private var viewModel: FavoritesViewModel
    @Environment(Router.self) private var router
    @Environment(ToastCenter.self) private var toasts
    @Environment(\.currentTab) private var tab

    init(container: AppContainer) {
        _viewModel = State(initialValue: container.favoritesViewModel())
    }

    var body: some View {
        FavoritesScreen(state: viewModel.state, send: viewModel.send)
            .task { await viewModel.start() }
            .task {
                for await effect in viewModel.effects {
                    switch effect {
                    case .openFlight(let id): router.push(.flight(id), in: tab)
                    case .showUndo:
                        toasts.show("Убрано из избранного", actionTitle: "Отменить") { [viewModel] in viewModel.send(.undoRemove) }
                    case .showMessage(let text): toasts.show(text)
                    case .openSearch: router.select(.search)
                    }
                }
            }
    }
}

/// Saved flights, available offline; swipe or heart removes with Undo.
struct FavoritesScreen: View {
    let state: FavoritesState
    let send: (FavoritesEvent) -> Void
    @Environment(\.zoomNamespace) private var zoom

    var body: some View {
        Group {
            switch state {
            case .loading:
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            case .empty:
                ContentUnavailableView {
                    Label("Здесь пока пусто", systemImage: "heart")
                } description: {
                    Text("Отмечайте рейсы сердечком в выдаче — они появятся здесь, даже без сети.")
                } actions: {
                    Button("Найти рейсы") { send(.findFlightsTapped) }.buttonStyle(.borderedProminent)
                }
            case .content(let flights):
                List {
                    ForEach(Array(flights.enumerated()), id: \.element.flightId) { index, flight in
                        FlightRow(
                            flight: flight,
                            isFavorite: true,
                            subtitle: "\(flight.routeLabel) · \(flight.departureDayLabel)",
                            onToggleFavorite: { send(.remove(flight.flightId)) }
                        )
                        .onTapGesture { send(.flightTapped(flight.flightId)) }
                        .accessibilityAddTraits(.isButton)
                        .zoomSource(ZoomID.flight(flight.flightId), in: zoom)
                        .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 4))
                        .alignmentGuide(.listRowSeparatorLeading) { _ in 52 }
                        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                            Button(role: .destructive) { send(.remove(flight.flightId)) } label: {
                                Label("Убрать", systemImage: "heart.slash")
                            }
                            .tint(.red)
                        }
                        .staggered(index)
                    }
                }
                .listStyle(.insetGrouped)
                .scrollContentBackground(.hidden)
                .animation(.emphasized(), value: flights.map(\.flightId))
            }
        }
        .background(Palette.background)
        .navigationTitle("Избранное")
        .navigationBarTitleDisplayMode(.large)
    }
}

#if DEBUG
#Preview("Избранное") {
    NavigationStack { FavoritesScreen(state: .content(Array(PreviewData.flights.prefix(3))), send: { _ in }) }
}

#Preview("Избранное — тёмная") {
    NavigationStack { FavoritesScreen(state: .content(Array(PreviewData.flights.prefix(3))), send: { _ in }) }
        .preferredColorScheme(.dark)
}

#Preview("Избранное — пусто") {
    NavigationStack { FavoritesScreen(state: .empty, send: { _ in }) }
}
#endif
