import Foundation
import Testing
@testable import SkyWay

@Suite("ReminderPlanner")
struct ReminderPlannerTests {
    let departure = Instant.parse("2026-11-20T09:05:00Z")!

    @Test func farAwayTripGetsDayBeforeAndAllTicks() {
        let plan = ReminderPlanner.plan(departure: departure, now: departure.addingTimeInterval(-14 * 86_400))
        #expect(plan.dayBefore == departure.addingTimeInterval(-86_400))
        #expect(plan.countdownTicks.map { departure.timeIntervalSince($0) } == [21_600, 14_400, 7_200, 3_600, 1_800, 600])
        #expect(!plan.showsCountdown(at: departure.addingTimeInterval(-14 * 86_400)))
    }

    @Test func insideWindowStartsCountdownNow() {
        let now = departure.addingTimeInterval(-3 * 3600)
        let plan = ReminderPlanner.plan(departure: departure, now: now)
        #expect(plan.dayBefore == nil)
        #expect(plan.countdownTicks.first == now)
        #expect(plan.countdownTicks.dropFirst().map { departure.timeIntervalSince($0) } == [7_200, 3_600, 1_800, 600])
        #expect(plan.showsCountdown(at: now))
    }

    @Test func departedTripHasNothing() {
        #expect(ReminderPlanner.plan(departure: departure, now: departure).isEmpty)
        #expect(ReminderPlanner.plan(departure: departure, now: departure.addingTimeInterval(60)).isEmpty)
    }

    @Test func countdownProgressIsClamped() {
        #expect(ReminderPlanner.countdownProgress(departure: departure, at: departure.addingTimeInterval(-7 * 3600)) == 0)
        #expect(ReminderPlanner.countdownProgress(departure: departure, at: departure.addingTimeInterval(-3 * 3600)) == 50)
        #expect(ReminderPlanner.countdownProgress(departure: departure, at: departure.addingTimeInterval(3600)) == 100)
    }

    @Test func notificationPermissionOnlyOnFirstUndeterminedTrip() {
        #expect(ReminderPlanner.shouldRequestNotificationPermission(isFirstTrip: true, alreadyDetermined: false))
        #expect(!ReminderPlanner.shouldRequestNotificationPermission(isFirstTrip: false, alreadyDetermined: false))
        #expect(!ReminderPlanner.shouldRequestNotificationPermission(isFirstTrip: true, alreadyDetermined: true))
    }
}
