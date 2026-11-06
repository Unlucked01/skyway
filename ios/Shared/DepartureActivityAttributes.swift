import ActivityKit
import Foundation

/// Live Activity of a trip departing within hours: the iOS counterpart of Android 16 Live Updates.
/// Shared by the app (starts/ends it) and the widget extension (draws it).
struct DepartureActivityAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var departure: Date
        var arrival: Date
    }

    var tripId: String
    var flightNumber: String
    var originIata: String
    var destinationIata: String
    var route: String
    /// "10:05" and "11:20", local to each airport.
    var departureClock: String
    var arrivalClock: String
}
