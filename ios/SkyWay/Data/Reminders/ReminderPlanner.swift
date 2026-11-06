import Foundation

/// When to remind about one trip: a day-before notice and countdown updates on departure day.
struct ReminderPlan: Equatable, Sendable {
    var dayBefore: Date?
    var countdownTicks: [Date]

    var isEmpty: Bool { dayBefore == nil && countdownTicks.isEmpty }
    /// The countdown (a Live Activity on iOS) should be visible right now.
    func showsCountdown(at now: Date) -> Bool { countdownTicks.first == now }
}

/// Pure scheduling rules, ported from Android `ReminderPlanner` and unit-tested.
enum ReminderPlanner {
    /// The countdown lives for this long before departure.
    static let countdownWindow: TimeInterval = 6 * 3600

    // The timer counts down live; these ticks only refresh progress and texts.
    private static let tickOffsets: [TimeInterval] = [6 * 3600, 4 * 3600, 2 * 3600, 3600, 30 * 60, 10 * 60]

    static func plan(departure: Date, now: Date) -> ReminderPlan {
        guard departure > now else { return ReminderPlan(dayBefore: nil, countdownTicks: []) }
        let dayBefore = departure.addingTimeInterval(-86_400)
        let ticks = tickOffsets.map { departure.addingTimeInterval(-$0) }.filter { $0 > now }
        // Saved inside the window: show the countdown right away.
        let immediate = now > departure.addingTimeInterval(-countdownWindow) ? [now] : []
        return ReminderPlan(dayBefore: dayBefore > now ? dayBefore : nil, countdownTicks: immediate + ticks)
    }

    /// Share of the countdown window already passed at `at`, 0...100.
    static func countdownProgress(departure: Date, at: Date) -> Int {
        let start = departure.addingTimeInterval(-countdownWindow)
        let elapsed = min(max(at.timeIntervalSince(start), 0), countdownWindow)
        return Int(elapsed * 100 / countdownWindow)
    }

    /// Notification permission is asked once, when the very first trip is saved or imported.
    static func shouldRequestNotificationPermission(isFirstTrip: Bool, alreadyDetermined: Bool) -> Bool {
        isFirstTrip && !alreadyDetermined
    }
}
