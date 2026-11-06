import UIKit

/// Full brightness while a QR is on screen; the previous level is restored on leave/background.
@MainActor
final class ScreenBrightness {
    static let shared = ScreenBrightness()
    private var saved: CGFloat?

    private var screen: UIScreen? {
        UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.screen }.first
    }

    func boost() {
        guard let screen, saved == nil else { return }
        saved = screen.brightness
        screen.brightness = 1.0
    }

    func restore() {
        guard let screen, let saved else { return }
        screen.brightness = saved
        self.saved = nil
    }
}
