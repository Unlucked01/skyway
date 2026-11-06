# SkyWay · Авиабилеты

Учебное приложение для поиска авиарейсов в двух версиях: **Android** (Kotlin, Jetpack Compose, Material You) и **iOS** (Swift, SwiftUI, Cupertino). Обе ищут реальные рейсы и цены Google Flights через SerpApi, хранят данные локально как единственный источник правды, сохраняют планы поездок и передают их между телефонами по QR-коду, в том числе между Android и iPhone.

Приложение не бронирует и не продаёт билеты: сохранение создаёт план поездки со снимком цены.

<p align="center">
  <img src="docs/verification/screenshots/search.png" width="190" alt="Android: поиск">
  <img src="docs/verification/screenshots/results.png" width="190" alt="Android: выдача">
  <img src="docs/verification/screenshots/flight.png" width="190" alt="Android: рейс">
  <img src="docs/verification/screenshots/trip.png" width="190" alt="Android: поездка с QR">
  <br><sub>Android · Material You</sub>
</p>
<p align="center">
  <img src="docs/verification/screenshots/ios/search.png" width="190" alt="iOS: поиск">
  <img src="docs/verification/screenshots/ios/results.png" width="190" alt="iOS: выдача">
  <img src="docs/verification/screenshots/ios/flight.png" width="190" alt="iOS: рейс">
  <img src="docs/verification/screenshots/ios/trip.png" width="190" alt="iOS: поездка с QR">
  <br><sub>iOS · Cupertino</sub>
</p>

## Возможности

- Поиск прямых рейсов в одну сторону по аэропортам и дате, сортировка по цене, времени в пути и вылету, полоса соседних дат с ценами из кэша.
- Карточка рейса: самолёт, место для ног, багаж, выбросы CO₂ относительно обычного для маршрута, удобства на борту.
- Избранное и «Мои поездки» со снимком цены и сравнением с ценой в последнем поиске.
- QR-код поездки: показ с максимальной яркостью экрана, сканирование камерой или из картинки, экспорт PNG, «Поделиться», сохранение в выбранное место.
- Добавление рейса в календарь, напоминание накануне вылета, отсчёт до вылета: Live Update на Android 16, Live Activity на iOS.
- Работа без сети на сохранённых данных, светлая и тёмная тема, ярлыки на иконке приложения.

## Архитектура

Обе версии устроены одинаково: MVVM с однонаправленным потоком данных в форме MVI и локальной базой как единственным источником правды (SSOT).

```
        событие                          запрос / запись
 Экран ─────────▶ ViewModel ─────────▶ Репозиторий ──▶ SerpApi
   ▲                  │                     │
   │ состояние        │                     ▼
   └──────────────────┴────── поток ◀── локальная БД (SSOT)
        эффекты (переход, сообщение, share) — отдельным каналом
```

- У каждого экрана одно неизменяемое состояние, один вход для событий и отдельный канал одноразовых эффектов.
- Сеть только записывает ответ в базу одной транзакцией. Экраны читают данные исключительно из базы и обновляются сами.
- Android: Room, `StateFlow<UiState>`, `onEvent(Event)`, `Channel<Effect>`. iOS: SwiftData, `@Observable` ViewModel, `send(_:)`, `AsyncStream<Effect>`.

Подробнее, с привязкой к файлам и сценарием демонстрации рекомпозиции: [docs/verification/labs.md](docs/verification/labs.md).

## Структура репозитория

- `app/` — Android-приложение (Kotlin, Compose, Room, WorkManager, CameraX + ML Kit).
- `ios/` — iOS-приложение (SwiftUI, SwiftData, VisionKit, ActivityKit), проект Xcode генерируется XcodeGen.
- `contracts/` — JSON-схема поездки и общие фикстуры: ответ SerpApi, нормализованная выдача, эталонный QR. На них проверяются обе платформы.
- `data/` — справочник аэропортов, подключается как assets.
- `docs/verification/` — карта лабораторных, результаты приёмки, скриншоты Android и iOS.
- `docs/history/` — исходная спецификация и план (до отказа от сервера-посредника).

## Ключ SerpApi

Приложения обращаются к `https://serpapi.com/search.json` напрямую, своего сервера нет. Бесплатного тарифа SerpApi хватает для учебного использования. Без ключа обе версии собираются и работают на сохранённых данных, а поиск показывает «Ключ SerpApi не задан».

- Android: строка `SERPAPI_API_KEY=…` в `local.properties` или разово `./gradlew assembleDebug -PSERPAPI_API_KEY=…`.
- iOS: `cp ios/Config/Secrets.example.xcconfig ios/Config/Secrets.xcconfig` и вписать `SERPAPI_API_KEY = …`.

Оба файла с ключом в `.gitignore`. Ключ, встроенный в приложение, можно извлечь из сборки. Для учебного проекта это допустимо, в продукте запросы шли бы через собственный сервер.

## Android

Требуется JDK 17–23 и Android SDK 36; путь к SDK — `sdk.dir` в `local.properties`. Сборка: Gradle 8.14.2, AGP 8.10.1, Kotlin 2.1.21, minSdk 26.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest   # нужен эмулятор или устройство
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. Для показа без ключа в debug-сборке есть демо-данные:

```sh
adb shell am broadcast -a ru.skyway.app.debug.SEED_DEMO -n ru.skyway.app/.debug.DemoDataReceiver
```

## iOS

Требуется Xcode 16.3 и симулятор iOS 18. Проект `ios/SkyWay.xcodeproj` лежит в репозитории; XcodeGen нужен только при добавлении файлов (`cd ios && xcodegen generate`).

```sh
cd ios
xcodebuild -scheme SkyWay -destination 'platform=iOS Simulator,name=iPhone 16 Pro' test
```

Демо-данные без ключа — аргумент запуска `-seedDemo` (только в Debug). Подробности, включая экскурсию со скриншотами и отладочные аргументы: [ios/README.md](ios/README.md).

## Тесты

- Android: 86 JVM-тестов (маппер SerpApi по общим фикстурам, ошибки сети, Room-репозитории на Robolectric, ViewModel с фейковыми репозиториями, планировщик напоминаний, ярлыки) и 8 инструментальных.
- iOS: 71 модульный тест (Swift Testing) и UI-экскурсия по всем экранам, которая снимает скриншоты.
- Совместимость QR: iOS-тесты сверяют байты кода с эталоном Android и читают QR, сгенерированный Android-приложением.

## Документация

- [Карта лабораторных: требование → файлы → демонстрация](docs/verification/labs.md)
- [Результаты приёмки](docs/verification/acceptance.md)
- [Исходная спецификация и план](docs/history/)

## Лицензия

[MIT](LICENSE). Данные о рейсах принадлежат их источникам (Google Flights через SerpApi) и используются по условиям SerpApi.
