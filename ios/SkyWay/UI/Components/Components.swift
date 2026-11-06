import SwiftUI

// MARK: - Motion (mockup keyframes: fadeUp .4s cubic-bezier(.2,.8,.2,1), 40–60 ms stagger)

extension Animation {
    /// cubic-bezier(.2, .8, .2, 1) — the mockups' emphasized curve.
    static func emphasized(_ duration: Double = 0.4) -> Animation { .timingCurve(0.2, 0.8, 0.2, 1, duration: duration) }
}

/// Fade-up entrance with a per-item delay; plays once per appearance, static in previews.
struct StaggeredAppear: ViewModifier {
    let index: Int
    var step: Double = 0.05
    var offset: CGFloat = 10
    @State private var visible = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content
            .opacity(visible || reduceMotion ? 1 : 0)
            .offset(y: visible || reduceMotion ? 0 : offset)
            .onAppear {
                guard !visible else { return }
                withAnimation(.emphasized().delay(Double(index) * step)) { visible = true }
            }
    }
}

extension View {
    func staggered(_ index: Int, step: Double = 0.05) -> some View {
        modifier(StaggeredAppear(index: index, step: step))
    }
}

/// Moving highlight over redacted placeholders (mockup "Загрузка": shimmer 1.4 s linear).
struct Shimmer: ViewModifier {
    @State private var phase: CGFloat = -1

    func body(content: Content) -> some View {
        content
            .overlay {
                GeometryReader { proxy in
                    LinearGradient(
                        colors: [.clear, Palette.skeletonHighlight.opacity(0.9), .clear],
                        startPoint: .leading, endPoint: .trailing
                    )
                    .frame(width: proxy.size.width * 0.6)
                    .offset(x: phase * proxy.size.width * 1.4)
                }
                .mask(content)
                .allowsHitTesting(false)
            }
            .onAppear {
                withAnimation(.linear(duration: 1.4).repeatForever(autoreverses: false)) { phase = 1 }
            }
    }
}

extension View {
    func shimmering() -> some View { modifier(Shimmer()) }
}

// MARK: - Buttons

/// 50 pt filled button (--btn, white text, radius 14).
struct FilledButtonStyle: ButtonStyle {
    @Environment(\.accent) private var accent
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body.weight(.semibold))
            .foregroundStyle(.white)
            .frame(maxWidth: .infinity, minHeight: 50)
            .background(accent.button.opacity(isEnabled ? 1 : 0.5), in: .rect(cornerRadius: 14))
            .scaleEffect(configuration.isPressed ? 0.98 : 1)
            .opacity(configuration.isPressed ? 0.85 : 1)
            .animation(.emphasized(0.2), value: configuration.isPressed)
    }
}

/// 50 pt tinted button (--tbg fill, --tink text).
struct TonalButtonStyle: ButtonStyle {
    @Environment(\.accent) private var accent

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body.weight(.semibold))
            .foregroundStyle(accent.ink)
            .frame(maxWidth: .infinity, minHeight: 50)
            .background(accent.fill, in: .rect(cornerRadius: 14))
            .scaleEffect(configuration.isPressed ? 0.98 : 1)
            .animation(.emphasized(0.2), value: configuration.isPressed)
    }
}

extension ButtonStyle where Self == FilledButtonStyle {
    static var filled: FilledButtonStyle { FilledButtonStyle() }
}

extension ButtonStyle where Self == TonalButtonStyle {
    static var tonal: TonalButtonStyle { TonalButtonStyle() }
}

// MARK: - Small pieces

enum TagStyle {
    case purple, green, red, tint
}

/// Rounded caption chip (.cap): "через 14 дней", "лучшая", "−12% к обычному", "из QR".
struct Tag: View {
    let text: String
    var style: TagStyle = .purple
    var systemImage: String?
    var height: CGFloat = 20
    var fontSize: CGFloat = 12
    @Environment(\.accent) private var accent

    var body: some View {
        HStack(spacing: 4) {
            if let systemImage { Image(systemName: systemImage).font(.system(size: fontSize - 1, weight: .bold)) }
            Text(text)
        }
        .font(.system(size: fontSize, weight: .semibold))
        .monospacedDigit()
        .lineLimit(1)
        .foregroundStyle(colors.ink)
        .padding(.horizontal, height < 20 ? 7 : 8)
        .frame(height: height)
        .background(colors.fill, in: .capsule)
        .fixedSize()
    }

    private var colors: (ink: Color, fill: Color) {
        switch style {
        case .purple: (Palette.purpleInk, Palette.purpleFill)
        case .green: (Palette.greenInk, Palette.greenFill)
        case .red: (Palette.redInk, Palette.redInk.opacity(0.14))
        case .tint: (accent.ink, accent.fill)
        }
    }
}

/// 40×46 date tile (.dt): "20 / нояб".
struct DateTile: View {
    enum Tone { case purple, tint, muted }

    let day: String
    let month: String
    var tone: Tone = .purple
    @Environment(\.accent) private var accent

    var body: some View {
        VStack(spacing: 0) {
            Text(day).font(.system(size: 17, weight: .semibold)).monospacedDigit()
            Text(month).font(.system(size: 11, weight: .semibold))
        }
        .foregroundStyle(colors.ink)
        .frame(width: 40, height: 46)
        .background(colors.fill, in: .rect(cornerRadius: 9))
        .accessibilityElement(children: .combine)
    }

    private var colors: (ink: Color, fill: Color) {
        switch tone {
        case .purple: (Palette.purpleInk, Palette.purpleFill)
        case .tint: (accent.ink, accent.fill)
        case .muted: (Palette.label2, Palette.fill)
        }
    }
}

extension DateTile {
    init(flight: Flight, tone: Tone) {
        let parts = flight.departureParts
        self.init(
            day: parts.map { "\($0.day!)" } ?? "",
            month: parts.map { Format.shortMonths[$0.month! - 1] } ?? "",
            tone: tone
        )
    }
}

/// Two-letter airline avatar, tint or purple like Android's `AirlineAvatar` (by airline hash parity).
struct AirlineAvatar: View {
    let flight: Flight
    @Environment(\.accent) private var accent

    var body: some View {
        let purple = Self.isPurple(flight.airline)
        Text(flight.airlineCode)
            .font(.system(size: 15, weight: .semibold))
            .foregroundStyle(purple ? Palette.purpleInk : accent.ink)
            .frame(width: 40, height: 40)
            .background(purple ? Palette.purpleFill : accent.fill, in: .circle)
            .accessibilityHidden(true)
    }

    /// Java `String.hashCode()` parity, so both platforms colour an airline the same way.
    nonisolated static func isPurple(_ airline: String) -> Bool {
        var hash: Int32 = 0
        for unit in airline.utf16 { hash = hash &* 31 &+ Int32(unit) }
        return ((Int(hash) % 2) + 2) % 2 == 1
    }
}

/// Departure dot → gradient line → arrival dot (horizontal, mockup "Поездки" / "Сканер").
struct RouteLine: View {
    var animated = true
    @State private var progress: CGFloat = 0
    @Environment(\.accent) private var accent

    var body: some View {
        HStack(spacing: 0) {
            Circle().strokeBorder(accent.tint, lineWidth: 2).frame(width: 8, height: 8)
            Capsule()
                .fill(LinearGradient(colors: [accent.tint, Palette.purple], startPoint: .leading, endPoint: .trailing))
                .frame(height: 2)
                .scaleEffect(x: progress, anchor: .leading)
            Circle().fill(Palette.purple).frame(width: 8, height: 8)
        }
        .frame(height: 10)
        .onAppear {
            guard animated else { progress = 1; return }
            withAnimation(.emphasized(0.6).delay(0.25)) { progress = 1 }
        }
        .accessibilityHidden(true)
    }
}

/// "10:05 / CDG · Париж — 1 ч 15 мин — 11:20 / FRA · Франкфурт".
struct RouteTimes: View {
    let flight: Flight
    var timeSize: CGFloat = 28
    var subFont: Font = .system(size: 15)
    var animated = true

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 0) {
                Text(flight.departureClock).font(.system(size: timeSize, weight: .semibold)).monospacedDigit()
                Text("\(flight.origin.iata) · \(flight.origin.shortCity)").font(subFont).foregroundStyle(Palette.label2).lineLimit(1)
            }
            .fixedSize()
            VStack(spacing: 4) {
                Text(flight.durationLabel).font(.system(size: 12)).foregroundStyle(Palette.label2)
                RouteLine(animated: animated)
            }
            .padding(.bottom, 20)
            .frame(maxWidth: .infinity)
            VStack(alignment: .trailing, spacing: 0) {
                Text(flight.arrivalClock).font(.system(size: timeSize, weight: .semibold)).monospacedDigit()
                Text("\(flight.destination.iata) · \(flight.destination.shortCity)").font(subFont).foregroundStyle(Palette.label2).lineLimit(1)
            }
            .fixedSize()
        }
        .accessibilityElement(children: .combine)
    }
}

/// Heart toggle with the mockup's "pop" and a light haptic.
struct HeartButton: View {
    let isOn: Bool
    let action: () -> Void
    @State private var pop = false

    var body: some View {
        Button {
            action()
            withAnimation(.emphasized(0.18)) { pop = true } completion: {
                withAnimation(.emphasized(0.27)) { pop = false }
            }
        } label: {
            Image(systemName: isOn ? "heart.fill" : "heart")
                .font(.system(size: 20))
                .foregroundStyle(isOn ? AnyShapeStyle(.tint) : AnyShapeStyle(Palette.label2))
                .scaleEffect(pop ? 1.25 : 1)
                .contentTransition(.symbolEffect(.replace))
                .frame(width: 44, height: 44)
                .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .sensoryFeedback(.impact(weight: .light), trigger: isOn)
        .accessibilityLabel(isOn ? "Убрать из избранного" : "В избранное")
    }
}

/// Inset grouped section look for custom layouts (.grp: cell background, radius 10).
struct CellGroup<Content: View>: View {
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(spacing: 0, content: content)
            .background(Palette.cell, in: .rect(cornerRadius: 10))
            .padding(.horizontal, 16)
    }
}

/// Hairline separator inset from the leading edge (.c.s::before).
struct InsetDivider: View {
    var leading: CGFloat = 16

    var body: some View {
        Rectangle().fill(Palette.separator).frame(height: 0.5).padding(.leading, leading)
    }
}

/// Section caption (.sh): 13 pt secondary, not uppercased.
struct SectionCaption: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.footnote)
            .foregroundStyle(Palette.label2)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(EdgeInsets(top: 22, leading: 32, bottom: 6, trailing: 32))
            .accessibilityAddTraits(.isHeader)
    }
}

/// The "SkyWay" wordmark with "Way" tinted.
struct Wordmark: View {
    var size: CGFloat = 34
    var weight: Font.Weight = .bold

    var body: some View {
        (Text("Sky") + Text("Way").foregroundStyle(.tint))
            .font(.system(size: size, weight: weight))
            .accessibilityLabel("SkyWay")
    }
}
