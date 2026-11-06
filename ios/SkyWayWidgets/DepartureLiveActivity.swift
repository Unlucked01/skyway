import ActivityKit
import SwiftUI
import WidgetKit

/// Lock Screen / Dynamic Island countdown to departure (iOS twin of Android 16 Live Updates).
struct DepartureLiveActivity: Widget {
    private static let tint = Color(red: 0x6F / 255, green: 0xA0 / 255, blue: 0xF0 / 255)

    var body: some WidgetConfiguration {
        ActivityConfiguration(for: DepartureActivityAttributes.self) { context in
            LockScreenView(attributes: context.attributes, state: context.state)
                .activityBackgroundTint(Color.black.opacity(0.55))
                .activitySystemActionForegroundColor(.white)
                .widgetURL(URL(string: "skyway://trip/\(context.attributes.tripId)"))
        } dynamicIsland: { context in
            let attributes = context.attributes
            let state = context.state
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    VStack(alignment: .leading, spacing: 0) {
                        Text(attributes.departureClock).font(.title3.weight(.semibold)).monospacedDigit()
                        Text(attributes.originIata).font(.caption).foregroundStyle(.secondary)
                    }
                }
                DynamicIslandExpandedRegion(.trailing) {
                    VStack(alignment: .trailing, spacing: 0) {
                        Text(attributes.arrivalClock).font(.title3.weight(.semibold)).monospacedDigit()
                        Text(attributes.destinationIata).font(.caption).foregroundStyle(.secondary)
                    }
                }
                DynamicIslandExpandedRegion(.center) {
                    Text("\(attributes.flightNumber) · \(attributes.route)").font(.caption).lineLimit(1)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    HStack {
                        Text("До вылета")
                        Spacer()
                        Text(timerInterval: Date.now...max(state.departure, .now), countsDown: true)
                            .monospacedDigit()
                            .multilineTextAlignment(.trailing)
                    }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Self.tint)
                }
            } compactLeading: {
                Label(attributes.originIata, systemImage: "airplane.departure")
                    .labelStyle(.iconOnly)
                    .foregroundStyle(Self.tint)
            } compactTrailing: {
                Text(timerInterval: Date.now...max(state.departure, .now), countsDown: true)
                    .monospacedDigit()
                    .frame(maxWidth: 52)
                    .foregroundStyle(Self.tint)
            } minimal: {
                Image(systemName: "airplane").foregroundStyle(Self.tint)
            }
            .widgetURL(URL(string: "skyway://trip/\(attributes.tripId)"))
        }
    }
}

private struct LockScreenView: View {
    let attributes: DepartureActivityAttributes
    let state: DepartureActivityAttributes.ContentState

    var body: some View {
        let window = state.departure.addingTimeInterval(-6 * 3600)...max(state.departure, .now)
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Sky").bold() + Text("Way").bold().foregroundStyle(Color(red: 0x6F / 255, green: 0xA0 / 255, blue: 0xF0 / 255))
                Spacer()
                Text("\(attributes.flightNumber) · \(attributes.route)").font(.footnote).lineLimit(1)
            }
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(attributes.departureClock).font(.title2.weight(.semibold)).monospacedDigit()
                    Text(attributes.originIata).font(.caption)
                }
                Spacer()
                VStack(spacing: 0) {
                    Text("До вылета").font(.caption)
                    Text(timerInterval: Date.now...max(state.departure, .now), countsDown: true)
                        .font(.title3.weight(.bold))
                        .monospacedDigit()
                        .multilineTextAlignment(.center)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 0) {
                    Text(attributes.arrivalClock).font(.title2.weight(.semibold)).monospacedDigit()
                    Text(attributes.destinationIata).font(.caption)
                }
            }
            ProgressView(timerInterval: window, countsDown: false) { EmptyView() } currentValueLabel: { EmptyView() }
                .tint(Color(red: 0x6F / 255, green: 0xA0 / 255, blue: 0xF0 / 255))
        }
        .foregroundStyle(.white)
        .padding(16)
    }
}

#Preview("Live Activity", as: .content, using: DepartureActivityAttributes(
    tripId: "trip", flightNumber: "AF1040", originIata: "CDG", destinationIata: "FRA",
    route: "Париж → Франкфурт", departureClock: "10:05", arrivalClock: "11:20"
)) {
    DepartureLiveActivity()
} contentStates: {
    DepartureActivityAttributes.ContentState(departure: .now.addingTimeInterval(3 * 3600), arrival: .now.addingTimeInterval(4 * 3600))
}
