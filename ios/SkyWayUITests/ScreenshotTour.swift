import XCTest

/// Verification tour: drives every screen on demo data and saves screenshots for
/// docs/verification/screenshots/ios. Run via the `SkyWayTour` scheme with
/// `TEST_RUNNER_SCREENSHOT_DIR=<dir>` and `TEST_RUNNER_SCREENSHOT_SUFFIX=-dark` for the dark pass.
@MainActor
final class ScreenshotTour: XCTestCase {
    private var directory: String { ProcessInfo.processInfo.environment["SCREENSHOT_DIR"] ?? NSTemporaryDirectory() }
    private var suffix: String { ProcessInfo.processInfo.environment["SCREENSHOT_SUFFIX"] ?? "" }
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")

    override func setUp() {
        continueAfterFailure = true
    }

    private func launch(_ arguments: [String] = [], open link: String? = nil) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-seedDemo"] + arguments + (link.map { ["-open", $0] } ?? [])
        app.launch()
        sleep(2)
        return app
    }

    private func shot(_ name: String, settle: UInt32 = 1) {
        sleep(settle)
        let data = XCUIScreen.main.screenshot().pngRepresentation
        try? data.write(to: URL(fileURLWithPath: directory).appendingPathComponent("\(name)\(suffix).png"))
    }

    private func button(containing text: String, in app: XCUIApplication) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch
    }

    func test01Search() {
        let app = launch()
        shot("search")
        app.buttons["airport-origin"].tap()
        let field = app.searchFields.firstMatch
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        field.typeText("пар")
        shot("airport-picker")
    }

    func test02Results() {
        var app = launch(open: "skyway://debug/results")
        shot("results")
        let row = app.otherElements["flight-row"].exists ? app.otherElements["flight-row"].firstMatch : app.buttons["flight-row"].firstMatch
        if row.waitForExistence(timeout: 5) {
            row.tap()
            shot("flight")
            app.buttons["Сохранить в поездки"].tap()
            shot("flight-save-confirm")
            app.alerts.buttons["Отмена"].tap()
        } else {
            XCTFail("no flight rows")
        }

        app = launch(["-stallNetwork"], open: "skyway://debug/uncached")
        shot("results-loading", settle: 0)
        app = launch(open: "skyway://debug/uncached")
        shot("results-error", settle: 2)
    }

    func test03TripsSwipeAndUndo() {
        let app = launch(open: "skyway://debug/trips")
        shot("trips")
        let row = app.buttons["trip-row"].firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 5))
        row.swipeLeft()
        shot("trips-swipe")
        app.buttons["Удалить"].firstMatch.tap()
        shot("trips-undo", settle: 0)
        app.buttons["Отменить"].firstMatch.tap()
        shot("trips-restored")
    }

    func test04TripDetailsShareAndDeepLink() {
        var app = launch(open: "skyway://trip/48f28d31-2f91-44ad-91cc-c833d87bbdb2")
        shot("trip-imported")
        app = launch(open: "skyway://debug/trip")
        shot("trip")
        app.buttons["Поделиться"].tap()
        sleep(3)
        shot("trip-share-sheet")
    }

    func test05FavoritesAndSettings() {
        var app = launch(open: "skyway://debug/favorites")
        shot("favorites")
        app = launch(open: "skyway://debug/settings")
        shot("settings")
        button(containing: "Акцентный цвет", in: app).tap()
        shot("settings-accent")
    }

    func test06ScannerImportFromPhoto() {
        // The trip card PNG exported by the app is added to Photos with `simctl addmedia` beforehand.
        let app = launch(open: "skyway://debug/scanner")
        shot("scanner")
        app.buttons["Выбрать изображение"].tap()
        sleep(3)
        shot("scanner-photo-picker", settle: 0)
        let image = app.scrollViews.images.firstMatch
        if image.waitForExistence(timeout: 5) {
            // The picker runs out of process: tap the first grid cell (the newest photo) by position,
            // below the "Private Access to Photos" banner.
            app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: 65, dy: 400)).tap()
            sleep(4)
            shot("scanner-found", settle: 3)
            app.buttons["Добавить в поездки"].tap()
            shot("scanner-imported", settle: 2)
        } else {
            XCTFail("photo picker images are not reachable")
        }
    }

    func test07FirstTripAsksForNotifications() {
        let app = launch(["-noTrips"], open: "skyway://debug/flight")
        app.buttons["Сохранить в поездки"].tap()
        app.alerts.buttons["Сохранить"].tap()
        let alert = springboard.alerts.firstMatch
        if alert.waitForExistence(timeout: 5) {
            shot("notification-permission", settle: 0)
            alert.buttons.element(boundBy: 1).tap()
        }
        shot("trip-saved", settle: 2)
    }

    func test08LiveActivityAndQuickAction() {
        _ = launch(["-seedCountdown"])
        sleep(2)
        XCUIDevice.shared.press(.home)
        shot("live-activity-island", settle: 2)
        let icon = springboard.icons["SkyWay"]
        if icon.waitForExistence(timeout: 5) {
            icon.press(forDuration: 1.5)
            shot("quick-actions")
            springboard.buttons["Мои поездки"].firstMatch.tap()
            shot("quick-action-trips", settle: 2)
        }
    }
}
