import Observation
import SwiftUI

/// iOS has no snackbar: a short capsule above the tab bar, optionally with "Отменить".
struct Toast: Identifiable {
    let id = UUID()
    var text: String
    var actionTitle: String?
    var action: (@MainActor () -> Void)?
}

@Observable
@MainActor
final class ToastCenter {
    private(set) var current: Toast?
    @ObservationIgnored private var dismissTask: Task<Void, Never>?

    func show(_ text: String, actionTitle: String? = nil, action: (@MainActor () -> Void)? = nil) {
        let toast = Toast(text: text, actionTitle: actionTitle, action: action)
        current = toast
        dismissTask?.cancel()
        dismissTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(actionTitle == nil ? 3 : 5))
            guard !Task.isCancelled, self?.current?.id == toast.id else { return }
            self?.current = nil
        }
    }

    func dismiss() {
        current = nil
    }

    func performAction() {
        current?.action?()
        current = nil
    }
}

struct ToastOverlay: View {
    @Environment(ToastCenter.self) private var toasts
    @Environment(\.accent) private var accent

    var body: some View {
        VStack {
            Spacer()
            if let toast = toasts.current {
                HStack(spacing: 12) {
                    Text(toast.text)
                        .font(.subheadline)
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if let title = toast.actionTitle {
                        Button(title) { toasts.performAction() }
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Color(hex: 0x8DB5F5))
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .background(Color(white: 0.17).opacity(0.96), in: .rect(cornerRadius: 14))
                .shadow(color: .black.opacity(0.15), radius: 12, y: 4)
                .padding(.horizontal, 16)
                .padding(.bottom, 58)
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .id(toast.id)
                .accessibilityAddTraits(.isStaticText)
            }
        }
        .animation(.spring(duration: 0.35), value: toasts.current?.id)
    }
}
