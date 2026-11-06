# SkyWay iOS (SwiftUI, Cupertino)

iOS twin of the Android app in `app/`: same features, same data rules, same QR format. SwiftUI, iOS 18, Swift 6 language mode with complete strict concurrency, MVVM + UDF in MVI shape, SwiftData as the single source of truth.

## Requirements

- Xcode 16.3 (iOS 18 SDK), an iOS 18 simulator (checked on iPhone 16 Pro).
- [XcodeGen](https://github.com/yonaskolb/XcodeGen) only to regenerate the project after adding files: `brew install xcodegen`, then `xcodegen generate` in `ios/`. The generated `SkyWay.xcodeproj` is checked in, so plain Xcode is enough to build.

## SerpApi key

1. `cp Config/Secrets.example.xcconfig Config/Secrets.xcconfig` (the copy is gitignored).
2. Put the key there: `SERPAPI_API_KEY = …`.
3. Rebuild. The value goes `Secrets.xcconfig → Info.plist (SerpApiApiKey) → Bundle`.

Without a key the app works on cached data; a search shows "Ключ SerpApi не задан…" and makes no network call. Cache TTL is 15 minutes, a forced refresh (pull to refresh, ↻) is allowed once per 15 seconds, as on Android.

## Build, run, test

```sh
cd ios
xcodebuild -scheme SkyWay -destination 'platform=iOS Simulator,name=iPhone 16 Pro' build
xcodebuild -scheme SkyWay -destination 'platform=iOS Simulator,name=iPhone 16 Pro' test
```

- `SkyWay` scheme: the app, the Live Activity widget extension and 71 unit tests (Swift Testing).
- `SkyWayTour` scheme: an XCUITest tour that drives every screen on demo data and writes screenshots. It swipes, opens system sheets, picks a photo and handles permission prompts, which `simctl` alone cannot do:

```sh
TEST_RUNNER_SCREENSHOT_DIR=$PWD/../docs/verification/screenshots/ios \
xcodebuild -scheme SkyWayTour -destination 'platform=iOS Simulator,name=iPhone 16 Pro' test
# dark pass: xcrun simctl ui booted appearance dark and add TEST_RUNNER_SCREENSHOT_SUFFIX=-dark
```

Before the tour, add the trip card exported by the app to Photos (the unit test `exportedTripCardDecodesBackToTheTrip` writes it when `TEST_RUNNER_SKYWAY_EXPORT_DIR` is set): `xcrun simctl addmedia booted skyway-CDG-FRA-AF123.png`.

## Demo data (debug builds only)

No SerpApi key is needed to see every screen. Launch arguments, compiled only into Debug (`SkyWay/Debug/`):

- `-seedDemo` replaces the store with demo flights, favourites and trips. Every flight's source is "Демо-данные (debug-сборка)", shown under the flight details.
- `-seedCountdown` also adds a trip departing in ~3 h, which starts the Live Activity.
- `-noTrips` seeds flights without trips, so the first save shows the notification permission prompt.
- `-stallNetwork` makes the network never answer, to show the loading skeletons.
- `-open <url>` handles a link at launch without the system "Open in" prompt; `skyway://debug/<screen>` opens `results`, `flight`, `uncached`, `trip`, `imported-trip`, `favorites`, `trips`, `scanner`, `settings`, `airport`.
- `-scanFile <path>` feeds an image file through the scanner's photo-import event.

```sh
xcrun simctl launch booted ru.skyway.app -seedDemo -open skyway://debug/flight
xcrun simctl openurl booted skyway://trip/48f28d31-2f91-44ad-91cc-c833d87bbdb2   # real deep link, demo trip from QR
```

A Release build contains none of this (checked: no demo strings in the binary).

## Layout

- `SkyWay/App` — `SkyWayApp` (scene, theme, deep links, quick actions), `RootView` (TabView + one `NavigationStack(path:)` per tab), `Router`, `AppContainer` (manual DI).
- `SkyWay/Model` — domain models, `TripCodec` (QR format v1), `Instant`/`LocalDay` time helpers, formatting.
- `SkyWay/Data/Remote` — SerpApi DTOs, mapper (ported from Android), network data source, errors.
- `SkyWay/Data/Local` — SwiftData schema mirroring Room, `LocalStore` (one transaction per write, observable reads).
- `SkyWay/Data/Repository` — airport, flight, trip, settings repositories (protocols + implementations).
- `SkyWay/Data/Reminders` — `ReminderPlanner` (pure), notifications and Live Activity scheduler.
- `SkyWay/System` — QR rendering/reading, trip PNG, calendar editor, camera scanner, screen brightness.
- `SkyWay/UI/<Screen>` — `XViewModel` + `XRoute` (stateful container) + `XScreen(state:send:)` with previews.
- `Shared` — `DepartureActivityAttributes`, used by the app and the widget.
- `SkyWayWidgets` — Live Activity UI (Lock Screen, Dynamic Island).
- `SkyWayTests`, `SkyWayUITests` — unit tests and the screenshot tour.

## Cross-platform QR

`TripCodec` writes the same bytes as Android: keys in the same order, kotlinx-style compact JSON and escaping, SHA-256 flight id over the same canonical array. Tests check byte equality with `contracts/fixtures/trip-qr-payload.txt`, re-encode a payload decoded from a QR rendered by the Android app (`trip-qr-android.txt`) to identical bytes, and read that Android QR image (`android-trip-qr.png`) on iOS. Android → iOS is covered end to end by those tests. iOS → Android rests on the identical payload bytes; it was not run on an Android device here. One difference to keep in mind: ZXing on Android writes a UTF-8 ECI marker, CoreImage does not, so the Android reader has to treat the iOS QR's bytes as UTF-8 (ML Kit's charset guess does this for valid UTF-8 with Cyrillic text).
