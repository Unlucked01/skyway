import ActivityKit
import Foundation
import UserNotifications

/// Day-before local notification plus a Live Activity countdown when departure is within the window.
@MainActor
final class SystemReminderScheduler: TripReminderScheduler {
    private let center: UNUserNotificationCenter
    private let liveActivities: LiveActivityController
    private let now: () -> Date

    init(
        center: UNUserNotificationCenter = .current(),
        liveActivities: LiveActivityController,
        now: @escaping () -> Date = Date.init
    ) {
        self.center = center
        self.liveActivities = liveActivities
        self.now = now
    }

    func schedule(_ trip: SavedTrip) {
        guard let departure = Instant.parse(trip.flight.departureUtc) else { return }
        let current = now()
        let plan = ReminderPlanner.plan(departure: departure, now: current)
        center.removePendingNotificationRequests(withIdentifiers: [identifier(trip.tripId)])
        if let dayBefore = plan.dayBefore {
            let content = UNMutableNotificationContent()
            let flight = trip.flight
            content.title = "Завтра вылет: \(flight.routeLabel)"
            content.body = "\(flight.flightNumber) · \(flight.departureClock) · \(flight.origin.iata). План поездки, билет не куплен."
            content.sound = .default
            content.userInfo = ["url": "skyway://trip/\(trip.tripId)"]
            let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(dayBefore.timeIntervalSince(current), 1), repeats: false)
            center.add(UNNotificationRequest(identifier: identifier(trip.tripId), content: content, trigger: trigger))
        }
        if plan.showsCountdown(at: current) {
            liveActivities.start(for: trip)
        }
    }

    func cancel(tripId: String) {
        center.removePendingNotificationRequests(withIdentifiers: [identifier(tripId)])
        center.removeDeliveredNotifications(withIdentifiers: [identifier(tripId)])
        liveActivities.end(tripId: tripId)
    }

    private func identifier(_ tripId: String) -> String { "departure-\(tripId)" }
}

/// Starts and ends departure Live Activities (Lock Screen / Dynamic Island countdown).
@MainActor
final class LiveActivityController {
    var isEnabled: Bool { ActivityAuthorizationInfo().areActivitiesEnabled }

    @discardableResult
    func start(for trip: SavedTrip) -> Bool {
        guard isEnabled,
              let departure = Instant.parse(trip.flight.departureUtc),
              let arrival = Instant.parse(trip.flight.arrivalUtc)
        else { return false }
        if Activity<DepartureActivityAttributes>.activities.contains(where: { $0.attributes.tripId == trip.tripId }) { return true }
        let flight = trip.flight
        let attributes = DepartureActivityAttributes(
            tripId: trip.tripId,
            flightNumber: flight.flightNumber,
            originIata: flight.origin.iata,
            destinationIata: flight.destination.iata,
            route: flight.routeLabel,
            departureClock: flight.departureClock,
            arrivalClock: flight.arrivalClock
        )
        let state = DepartureActivityAttributes.ContentState(departure: departure, arrival: arrival)
        // Stale after departure, like Android's setTimeoutAfter.
        let content = ActivityContent(state: state, staleDate: departure)
        return (try? Activity.request(attributes: attributes, content: content, pushType: nil)) != nil
    }

    func end(tripId: String) {
        for activity in Activity<DepartureActivityAttributes>.activities where activity.attributes.tripId == tripId {
            Task { await activity.end(nil, dismissalPolicy: .immediate) }
        }
    }

    /// Starts countdowns for trips that entered the window while the app was closed.
    func sync(trips: [SavedTrip], now: Date = Date()) {
        for trip in trips {
            guard let departure = Instant.parse(trip.flight.departureUtc) else { continue }
            if ReminderPlanner.plan(departure: departure, now: now).showsCountdown(at: now) { start(for: trip) }
        }
        let live = Set(trips.map(\.tripId))
        for activity in Activity<DepartureActivityAttributes>.activities {
            let departed = activity.content.state.departure < now
            if !live.contains(activity.attributes.tripId) || departed {
                Task { await activity.end(nil, dismissalPolicy: .immediate) }
            }
        }
    }
}
