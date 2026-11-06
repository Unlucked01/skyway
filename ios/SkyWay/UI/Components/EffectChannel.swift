import Foundation

/// One-shot effects (navigation, toast, share…) from a ViewModel to its view, like a buffered
/// Kotlin `Channel` + `receiveAsFlow()`. Each `.task` gets a fresh stream; effects sent while no
/// view listens are buffered and delivered to the next subscriber instead of being lost.
@MainActor
final class EffectChannel<Effect: Sendable> {
    private var buffer: [Effect] = []
    private var continuation: AsyncStream<Effect>.Continuation?
    private var generation = 0

    func send(_ effect: Effect) {
        if let continuation, case .enqueued = continuation.yield(effect) { return }
        buffer.append(effect)
    }

    func stream() -> AsyncStream<Effect> {
        let (stream, continuation) = AsyncStream<Effect>.makeStream()
        self.continuation?.finish()
        generation += 1
        let current = generation
        self.continuation = continuation
        for effect in buffer { continuation.yield(effect) }
        buffer.removeAll()
        continuation.onTermination = { [weak self] _ in
            Task { @MainActor in
                if self?.generation == current { self?.continuation = nil }
            }
        }
        return stream
    }
}
