import EventKit
import EventKitUI
import SwiftUI

/// System "New Event" editor prefilled with the flight. Since iOS 17 it runs out of process,
/// so adding one event needs no calendar permission at all (write-only access is never escalated).
struct CalendarEventEditor: UIViewControllerRepresentable {
    let flight: Flight
    let onFinish: (Bool) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onFinish: onFinish) }

    func makeUIViewController(context: Context) -> EKEventEditViewController {
        let store = EKEventStore()
        let controller = EKEventEditViewController()
        controller.eventStore = store
        controller.event = Self.event(for: flight, in: store)
        controller.editViewDelegate = context.coordinator
        return controller
    }

    func updateUIViewController(_ controller: EKEventEditViewController, context: Context) {}

    static func event(for flight: Flight, in store: EKEventStore) -> EKEvent {
        let event = EKEvent(eventStore: store)
        event.title = "Рейс \(flight.flightNumber) \(flight.origin.iata) → \(flight.destination.iata)"
        event.location = "\(flight.origin.city) (\(flight.origin.iata))"
        event.notes = "\(flight.airline). План поездки SkyWay, билет не приобретён."
        event.startDate = Instant.parse(flight.departureUtc)
        event.endDate = Instant.parse(flight.arrivalUtc)
        event.timeZone = TimeZone(identifier: flight.origin.timezone)
        return event
    }

    final class Coordinator: NSObject, EKEventEditViewDelegate {
        let onFinish: (Bool) -> Void

        init(onFinish: @escaping (Bool) -> Void) { self.onFinish = onFinish }

        func eventEditViewController(_ controller: EKEventEditViewController, didCompleteWith action: EKEventEditViewAction) {
            onFinish(action == .saved)
        }
    }
}
