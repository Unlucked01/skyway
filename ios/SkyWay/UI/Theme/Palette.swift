import SwiftUI
import UIKit

/// Mockup CSS tokens → colors. Custom tokens live in Assets.xcassets (light + dark variants);
/// tokens that equal an iOS system color map to it, so they also adapt to elevated sheets.
enum Palette {
    // --l2, --pur, --pink, --pbg, --gink, --gbg, --rink, --rfill, --sk, --sk2: asset catalog.
    static let label2 = Color("Label2")
    static let purple = Color("Purple")
    static let purpleInk = Color("PurpleInk")
    static let purpleFill = Color("PurpleFill")
    static let greenInk = Color("GreenInk")
    static let greenFill = Color("GreenFill")
    static let redInk = Color("RedInk")
    static let deleteFill = Color("DeleteFill")
    static let skeleton = Color("Skeleton")
    static let skeletonHighlight = Color("SkeletonHighlight")

    // System equivalents: --label, --l3, --sep, --fill, --bg, --cell, --sys, --green.
    static let label = Color(uiColor: .label)
    static let label3 = Color(uiColor: .tertiaryLabel)
    static let separator = Color(uiColor: .separator)
    static let fill = Color(uiColor: .tertiarySystemFill)
    static let background = Color(uiColor: .systemGroupedBackground)
    static let cell = Color(uiColor: .secondarySystemGroupedBackground)
    static let plain = Color(uiColor: .systemBackground)
    static let green = Color(uiColor: .systemGreen)
    static let warning = Color(uiColor: .systemOrange)

    // Info row tiles on the flight screen (fixed in both themes, like iOS Settings icons).
    static let tileAirline = Color(hex: 0x3B6FC2)
    static let tileAircraft = Color(hex: 0x5856D6)
    static let tileBaggage = Color(hex: 0xC93400)
    static let tileCarbon = Color(hex: 0x248A3D)
}

/// Accent colour picked in Settings. Blue is the brand tint from the asset catalog.
enum AccentChoice: String, CaseIterable, Identifiable, Sendable {
    case blue, indigo, teal, orange

    var id: String { rawValue }

    var title: String {
        switch self {
        case .blue: "Синий"
        case .indigo: "Индиго"
        case .teal: "Бирюзовый"
        case .orange: "Оранжевый"
        }
    }

    /// --tint
    var tint: Color {
        switch self {
        case .blue: Color("AccentColor")
        case .indigo: Color(light: 0x5856D6, dark: 0x8E8CFF)
        case .teal: Color(light: 0x0A7E96, dark: 0x5AC8E0)
        case .orange: Color(light: 0xC2570C, dark: 0xFF9F4A)
        }
    }

    /// --tink: text on the tinted fill.
    var ink: Color {
        switch self {
        case .blue: Color("TintInk")
        case .indigo: Color(light: 0x4644B8, dark: 0xADACFF)
        case .teal: Color(light: 0x07677A, dark: 0x86DAEB)
        case .orange: Color(light: 0xA14608, dark: 0xFFB77A)
        }
    }

    /// --tbg
    var fill: Color {
        switch self {
        case .blue: Color("TintFill")
        default: Color(uiColor: UIColor { traits in
            UIColor(tint).resolvedColor(with: traits).withAlphaComponent(traits.userInterfaceStyle == .dark ? 0.18 : 0.12)
        })
        }
    }

    /// --btn: filled buttons keep the light tint in both themes for white-text contrast.
    var button: Color {
        switch self {
        case .blue: Color("ButtonFill")
        case .indigo: Color(hex: 0x5856D6)
        case .teal: Color(hex: 0x0A7E96)
        case .orange: Color(hex: 0xC2570C)
        }
    }
}

extension EnvironmentValues {
    @Entry var accent: AccentChoice = .blue
}

extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(
            .sRGB,
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255,
            opacity: alpha
        )
    }

    init(light: UInt32, dark: UInt32) {
        self.init(uiColor: UIColor { traits in
            UIColor(Color(hex: traits.userInterfaceStyle == .dark ? dark : light))
        })
    }
}
