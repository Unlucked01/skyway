import SwiftUI

/// Quiet results row (mockup "Выдача"): avatar, times, "Авиакомпания · в пути", price, heart.
struct FlightRow: View {
    let flight: Flight
    let isFavorite: Bool
    var isBest = false
    var subtitle: String?
    let onToggleFavorite: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            AirlineAvatar(flight: flight)
            VStack(alignment: .leading, spacing: 0) {
                Text(flight.timesLabel).monospacedDigit()
                Text(subtitle ?? "\(flight.airline) · \(flight.durationLabel)")
                    .font(.subheadline)
                    .foregroundStyle(Palette.label2)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            VStack(alignment: .trailing, spacing: 2) {
                Text(flight.priceLabel)
                    .fontWeight(.semibold)
                    .monospacedDigit()
                    .foregroundStyle(isBest ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.label))
                    .contentTransition(.numericText())
                if isBest { Tag(text: "лучшая", height: 18) }
            }
            HeartButton(isOn: isFavorite, action: onToggleFavorite)
        }
        .frame(minHeight: 72)
        .contentShape(.rect)
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(flight.airline), \(flight.timesLabel), \(flight.priceLabel)\(isBest ? ", лучшая цена" : "")")
        .accessibilityIdentifier("flight-row")
    }
}

/// Placeholder row for the loading state (mockup "Загрузка": avatar, two lines, price, heart).
struct FlightRowSkeleton: View {
    var widths: (CGFloat, CGFloat) = (0.58, 0.82)

    var body: some View {
        HStack(spacing: 12) {
            Circle().fill(Palette.skeleton).frame(width: 40, height: 40)
            GeometryReader { proxy in
                VStack(alignment: .leading, spacing: 8) {
                    RoundedRectangle(cornerRadius: 5).fill(Palette.skeleton).frame(width: proxy.size.width * widths.0, height: 15)
                    RoundedRectangle(cornerRadius: 5).fill(Palette.skeleton).frame(width: proxy.size.width * widths.1, height: 12)
                }
                .frame(maxHeight: .infinity)
            }
            .frame(height: 40)
            RoundedRectangle(cornerRadius: 5).fill(Palette.skeleton).frame(width: 68, height: 16)
            RoundedRectangle(cornerRadius: 10).fill(Palette.skeleton).frame(width: 22, height: 20).padding(.horizontal, 6)
        }
        .frame(minHeight: 72)
        .shimmering()
        .accessibilityHidden(true)
    }
}
