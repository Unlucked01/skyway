import SwiftUI
import UIKit
import UserNotifications

@main
struct SkyWayApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @State private var container: AppContainer
    @State private var router = Router()
    @State private var toasts = ToastCenter()
    @AppStorage(SettingsKeys.theme) private var theme = ThemeMode.system.rawValue
    @AppStorage(SettingsKeys.accent) private var accent = AccentChoice.blue.rawValue
    @Environment(\.scenePhase) private var scenePhase

    init() {
        let container = AppContainer()
        #if DEBUG
        DemoData.seedIfRequested(container)
        #endif
        _container = State(initialValue: container)
    }

    var body: some Scene {
        WindowGroup {
            let accentChoice = AccentChoice(rawValue: accent) ?? .blue
            RootView(container: container)
                .environment(router)
                .environment(toasts)
                .environment(\.accent, accentChoice)
                .tint(accentChoice.tint)
                .preferredColorScheme(ThemeMode(rawValue: theme)?.colorScheme)
                .onOpenURL(perform: open)
                .onReceive(NotificationCenter.default.publisher(for: QuickActionCenter.didTrigger)) { note in
                    if let type = note.object as? String { router.handleQuickAction(type) }
                }
                .onReceive(NotificationCenter.default.publisher(for: NotificationRouter.didOpen)) { note in
                    if let url = note.object as? URL { router.open(url) }
                }
                .onAppear {
                    if let type = QuickActionCenter.consumeLaunchAction() { router.handleQuickAction(type) }
                    #if DEBUG
                    // `-open <url>`: the same handler as a deep link, without the system "Open in" prompt.
                    let arguments = ProcessInfo.processInfo.arguments
                    if let index = arguments.firstIndex(of: "-open"), index + 1 < arguments.count,
                       let url = URL(string: arguments[index + 1]) {
                        open(url)
                    }
                    #endif
                }
                .onChange(of: scenePhase) { _, phase in
                    if phase == .active { container.syncLiveActivities() }
                }
        }
    }

    private func open(_ url: URL) {
        #if DEBUG
        if DebugLinks.handle(url, container: container, router: router) { return }
        #endif
        router.open(url)
    }
}

/// Holds the scene configuration that lets us receive Home Screen quick actions.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = NotificationRouter.shared
        return true
    }

    func application(
        _ application: UIApplication,
        configurationForConnecting connectingSceneSession: UISceneSession,
        options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        if let item = options.shortcutItem { QuickActionCenter.launchAction = item.type }
        let configuration = UISceneConfiguration(name: nil, sessionRole: connectingSceneSession.role)
        configuration.delegateClass = SceneDelegate.self
        return configuration
    }
}

final class SceneDelegate: NSObject, UIWindowSceneDelegate {
    func windowScene(_ windowScene: UIWindowScene, performActionFor shortcutItem: UIApplicationShortcutItem) async -> Bool {
        NotificationCenter.default.post(name: QuickActionCenter.didTrigger, object: shortcutItem.type)
        return true
    }
}

/// Quick action hand-off from UIKit delegates to the SwiftUI router.
enum QuickActionCenter {
    static let didTrigger = Notification.Name("SkyWayQuickAction")
    @MainActor static var launchAction: String?

    @MainActor
    static func consumeLaunchAction() -> String? {
        defer { launchAction = nil }
        return launchAction
    }
}

/// Shows reminders in the foreground and opens `skyway://trip/{id}` when one is tapped.
final class NotificationRouter: NSObject, UNUserNotificationCenterDelegate, @unchecked Sendable {
    static let shared = NotificationRouter()
    static let didOpen = Notification.Name("SkyWayNotificationOpen")

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner, .sound]
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        guard let link = response.notification.request.content.userInfo["url"] as? String, let url = URL(string: link) else { return }
        await MainActor.run { NotificationCenter.default.post(name: Self.didOpen, object: url) }
    }
}
