import Foundation
import SwiftData

/// The single source of truth: one SwiftData container, one main context.
/// Every write is one transaction (`write` saves once); every `observe` stream re-runs its
/// fetch after each committed write, which is what Room's invalidation tracker does for `Flow`s.
@MainActor
final class LocalStore {
    let container: ModelContainer
    var context: ModelContext { container.mainContext }

    private var observers: [UUID: @MainActor () -> Void] = [:]

    init(inMemory: Bool = false) throws {
        let configuration = ModelConfiguration(isStoredInMemoryOnly: inMemory)
        container = try ModelContainer(for: Schema(SkyWaySchema.models), configurations: configuration)
        context.autosaveEnabled = false
    }

    /// Runs `block` and saves once; on failure nothing is kept.
    @discardableResult
    func write<T>(_ block: (ModelContext) throws -> T) throws -> T {
        do {
            let value = try block(context)
            if context.hasChanges {
                try context.save()
                notify()
            }
            return value
        } catch {
            context.rollback()
            throw error
        }
    }

    /// Emits `fetch()` now and after every committed write; keeps only the newest value (like StateFlow).
    func observe<T: Sendable>(_ fetch: @escaping @MainActor () -> T) -> AsyncStream<T> {
        let (stream, continuation) = AsyncStream<T>.makeStream(bufferingPolicy: .bufferingNewest(1))
        let id = UUID()
        continuation.yield(fetch())
        observers[id] = { continuation.yield(fetch()) }
        continuation.onTermination = { [weak self] _ in
            Task { @MainActor in self?.observers[id] = nil }
        }
        return stream
    }

    func fetch<T: PersistentModel>(_ descriptor: FetchDescriptor<T>) -> [T] {
        (try? context.fetch(descriptor)) ?? []
    }

    private func notify() {
        for observer in observers.values { observer() }
    }
}
