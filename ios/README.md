# SkyWay iOS (SwiftUI, Cupertino)

iOS-версия Android-приложения из `app/`: те же функции, те же правила работы с данными, тот же формат QR. SwiftUI, iOS 18, Swift 6 со строгой проверкой конкурентности, MVVM + UDF в форме MVI, SwiftData как единственный источник правды.

## Требования

- Xcode 16.3 (iOS 18 SDK) и симулятор iOS 18 (проверено на iPhone 16 Pro).
- [XcodeGen](https://github.com/yonaskolb/XcodeGen) нужен только для пересборки проекта после добавления файлов: `brew install xcodegen`, затем `xcodegen generate` в `ios/`. Сгенерированный `SkyWay.xcodeproj` лежит в репозитории, для сборки хватает Xcode.

## Ключ SerpApi

1. `cp Config/Secrets.example.xcconfig Config/Secrets.xcconfig` (копия в `.gitignore`).
2. Вписать ключ: `SERPAPI_API_KEY = …`.
3. Пересобрать. Значение идёт по цепочке `Secrets.xcconfig → Info.plist (SerpApiApiKey) → Bundle`.

Без ключа приложение работает на сохранённых данных, а поиск показывает «Ключ SerpApi не задан…» и не ходит в сеть. Кэш живёт 15 минут, принудительное обновление (потянуть вниз, ↻) — не чаще раза в 15 секунд, как на Android.

## Сборка, запуск, тесты

```sh
cd ios
xcodebuild -scheme SkyWay -destination 'platform=iOS Simulator,name=iPhone 16 Pro' build
xcodebuild -scheme SkyWay -destination 'platform=iOS Simulator,name=iPhone 16 Pro' test
```

- Схема `SkyWay`: приложение, расширение Live Activity и 71 модульный тест (Swift Testing).
- Схема `SkyWayTour`: UI-экскурсия на XCUITest. Проходит все экраны на демо-данных и снимает скриншоты: свайпает, открывает системные шторки, выбирает фото и отвечает на запросы разрешений — средствами `simctl` этого не сделать.

```sh
TEST_RUNNER_SCREENSHOT_DIR=$PWD/../docs/verification/screenshots/ios \
xcodebuild -scheme SkyWayTour -destination 'platform=iOS Simulator,name=iPhone 16 Pro' test
# тёмная тема: xcrun simctl ui booted appearance dark и TEST_RUNNER_SCREENSHOT_SUFFIX=-dark
```

Перед экскурсией добавьте в «Фото» карточку поездки, экспортированную приложением: её пишет модульный тест `exportedTripCardDecodesBackToTheTrip`, если задан `TEST_RUNNER_SKYWAY_EXPORT_DIR`. Затем `xcrun simctl addmedia booted skyway-CDG-FRA-AF123.png`.

## Демо-данные (только Debug)

Ключ SerpApi не нужен, чтобы увидеть все экраны. Аргументы запуска компилируются только в Debug (`SkyWay/Debug/`):

- `-seedDemo` — заменяет базу демо-рейсами, избранным и поездками. Источник у всех рейсов — «Демо-данные (debug-сборка)», он виден на экране рейса.
- `-seedCountdown` — добавляет поездку с вылетом примерно через 3 часа, она запускает Live Activity.
- `-noTrips` — рейсы без поездок, чтобы первое сохранение показало запрос разрешения на уведомления.
- `-stallNetwork` — сеть никогда не отвечает, видны скелетоны загрузки.
- `-open <url>` — открывает ссылку при запуске без системного вопроса «Открыть в…»; `skyway://debug/<экран>` ведёт на `results`, `flight`, `uncached`, `trip`, `imported-trip`, `favorites`, `trips`, `scanner`, `settings`, `airport`.
- `-scanFile <путь>` — отдаёт файл картинки в сканер как импорт фото.

```sh
xcrun simctl launch booted ru.skyway.app -seedDemo -open skyway://debug/flight
xcrun simctl openurl booted skyway://trip/48f28d31-2f91-44ad-91cc-c833d87bbdb2   # настоящая ссылка на демо-поездку из QR
```

В Release ничего из этого нет: в бинарнике проверено отсутствие демо-строк.

## Устройство проекта

- `SkyWay/App` — `SkyWayApp` (сцена, тема, ссылки, быстрые действия), `RootView` (TabView и свой `NavigationStack(path:)` на каждой вкладке), `Router`, `AppContainer` (ручное внедрение зависимостей).
- `SkyWay/Model` — модели, `TripCodec` (формат QR v1), работа со временем, форматирование.
- `SkyWay/Data/Remote` — DTO SerpApi, маппер (перенесён с Android), сетевой источник, ошибки.
- `SkyWay/Data/Local` — схема SwiftData по образцу Room, `LocalStore` (одна транзакция на запись, наблюдаемое чтение).
- `SkyWay/Data/Repository` — репозитории аэропортов, рейсов, поездок и настроек (протоколы и реализации).
- `SkyWay/Data/Reminders` — `ReminderPlanner` (чистая функция), уведомления и запуск Live Activity.
- `SkyWay/System` — рисование и чтение QR, PNG поездки, редактор события календаря, сканер камеры, яркость экрана.
- `SkyWay/UI/<Экран>` — `XViewModel` + `XRoute` (контейнер с состоянием) + `XScreen(state:send:)` с превью.
- `Shared` — `DepartureActivityAttributes`, общие для приложения и виджета.
- `SkyWayWidgets` — интерфейс Live Activity (экран блокировки, Dynamic Island).
- `SkyWayTests`, `SkyWayUITests` — модульные тесты и экскурсия со скриншотами.

## QR между платформами

`TripCodec` пишет те же байты, что и Android: тот же порядок ключей, компактный JSON и экранирование как в kotlinx, SHA-256 идентификатор рейса по тому же каноническому массиву. Тесты проверяют:

- побайтовое совпадение с `contracts/fixtures/trip-qr-payload.txt`;
- повторное кодирование QR, сгенерированного Android-приложением (`trip-qr-android.txt`), в те же байты;
- чтение на iOS самой картинки этого QR (`android-trip-qr.png`).

Направление Android → iOS покрыто этими тестами целиком. iOS → Android опирается на одинаковые байты и на реальном Android-устройстве не проверялось. Нюанс: ZXing на Android пишет маркер UTF-8 (ECI), CoreImage — нет, поэтому Android-сканер должен прочитать байты iOS-кода как UTF-8. ML Kit угадывает кодировку правильно для корректного UTF-8 с кириллицей.
