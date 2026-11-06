import Foundation

typealias Observer = @MainActor @Sendable () async -> Void

/// Collects several repository streams for as long as the calling `.task` lives — the SwiftUI
/// analog of `combine(...).stateIn(WhileSubscribed)`: the view disappears, collection stops.
@MainActor
func collect(_ observers: [Observer]) async {
    await withTaskGroup(of: Void.self) { group in
        for observer in observers {
            group.addTask { await observer() }
        }
    }
}

/// `for await` over a stream, applying each value on the main actor.
@MainActor
func each<T: Sendable>(_ stream: AsyncStream<T>, _ apply: @escaping @MainActor @Sendable (T) -> Void) -> Observer {
    {
        for await value in stream { apply(value) }
    }
}
