# Проверка SkyWay — 2026-11-06 (редизайн)

Среда: macOS, JDK 23, Gradle 8.14.2, AGP 8.10.1, compileSdk/targetSdk 36; Robolectric API 34; эмулятор Pixel 9 / API 36 (Android 16), 1080×2424. Ключа SerpApi нет: живые запросы не выполнялись, экраны проверены на демо-данных debug-сборки (источник «Демо-данные (debug-сборка)» виден на экране рейса).

## Сборка и тесты

- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` — **BUILD SUCCESSFUL**.
  - JVM: **86 тестов**, 0 failures / 0 errors.
  - Lint: **0 ошибок, 27 предупреждений**: 22 — доступны новые версии зависимостей, `InlinedApi` ×2 (константа `POST_NOTIFICATIONS` на API < 33, используется только при проверке версии), `UnusedAttribute` (`enableOnBackInvokedCallback` игнорируется до API 33), версия AGP, `DataExtractionRules`. Baseline не используется.
- `./gradlew :app:connectedDebugAndroidTest` на чистой установке — **8 из 8 пройдено**:
  - сохранение из избранного → QR → «Поездки» → пересоздание Activity;
  - свайп-удаление поездки → snackbar «Поездка удалена» → «Отменить» возвращает запись в Room;
  - экспорт PNG через FileProvider читается ML Kit с тем же payload;
  - сканер без разрешения камеры показывает «Разрешить камеру» и «Выбрать изображение»;
  - 4 снимка состояний (`StateScreenshots`).
- Тест сканера ожидает невыданное разрешение камеры: на установленном приложении сначала `adb shell pm revoke ru.skyway.app android.permission.CAMERA` или удалить приложение.

APK: `app/build/outputs/apk/debug/app-debug.apk`. Отчёты: `app/build/reports/tests/testDebugUnitTest/index.html`, `app/build/reports/androidTests/connected/debug/index.html`, `app/build/reports/lint-results-debug.html`.

## Проверено вручную на эмуляторе

- Все экраны в светлой и тёмной теме сверены с макетами (Поиск, Выдача, Рейс, Поездки, Поездка + QR, Сканер, Настройки, выбор аэропорта, скелетоны, свайп + «Отменить»).
- Shared element: строка выдачи → «Рейс» (цена и время), карточка «Ближайшая» → карточка QR.
- Выбор аэропорта — `ModalBottomSheet`: «Недавние», «Все аэропорты», при вводе — «Совпадения» с подсветкой.
- Выдача: лента дат ±3 дня с «—» для незакэшированных, подпись «6 рейсов · обновлено в HH:mm», бейдж «лучшая», pull-to-refresh; без ключа и кэша — пустое состояние с текстом ошибки и «Повторить».
- Пустые состояния «Избранного» и «Поездок» с действиями.
- Полный цикл QR без камеры: «Поделиться» (системный chooser с PNG из FileProvider) → PNG в галерею → «Сканер → Выбрать изображение» → лист «Найдена поездка» (рамка зафиксирована, зелёная) → «Добавить» → поездка «из QR».
- Камера: с разрешением превью стартует сразу, «Камера активна», бегущая линия.
- Яркость: на экране QR `dumpsys window` показывает `sbrt=1.0`, после выхода переопределение снято.
- Уведомления: на первой сохранённой поездке появляется системный запрос `POST_NOTIFICATIONS`; «Не разрешать» → snackbar, приложение работает дальше. С разрешением и поездкой через ~3 ч сразу появляется ongoing-уведомление: `ProgressStyle` с самолётом на треке, обратный хронометр, `android.requestPromotedOngoing=true`.
- Ярлыки: долгое нажатие на иконку показывает «Сканировать QR» и «Мои поездки»; оба открывают нужную вкладку, после чего вкладки переключаются нормально.
- Splash: при холодном старте заставка держится до чтения темы, светлого мигания в тёмной теме нет (визуально, без снимка).

## Матрица A01–A26

PASS — проверено указанным способом; PENDING — сценарий подтверждён не полностью, что осталось — указано.

- A01 PENDING — нужен ключ SerpApi и успешный реальный поиск.
- A02 PENDING — клиентская валидация покрыта `SearchViewModelTest`; отдельный UI-прогон ошибок формы не выполнялся.
- A03 PENDING — TTL 899/900, force и cooldown в `FlightRepositoryTest`; сортировка проверена на демо-данных, соответствие реальной выдаче требует ключа.
- A04 PASS — избранное → детали (instrumentation и вручную); снятие сердечка и свайп с «Отменить» в «Избранном».
- A05 PASS — 10 конкурентных сохранений → одна запись (`TripRepositoryTest`); покупки/брони нет.
- A06 PASS — изменённый снимок → `Changed`, повторное подтверждение цены.
- A07 PENDING — ошибка сохраняет Room-кэш (`FlightRepositoryTest`); реальное обновление не выполнено.
- A08 PASS — `SkyWayAcceptanceTest`: выбор изображения доступен без CAMERA.
- A09 PENDING — пустой URI возобновляет сканер (`ScannerViewModelTest`); отмена системного picker вручную не проверялась.
- A10 PASS — предпросмотр «Найдена поездка» и подтверждение «Добавить» на эмуляторе (PNG собственного экспорта).
- A11 PASS — Duplicate/Conflict не создают копий (`TripRepositoryTest`).
- A12 PENDING — неверные версия/размер/ID/цена в `TripCodecTest`; повреждённый PNG вручную не проверялся.
- A13 PASS на одном эмуляторе — PNG → FileProvider → ML Kit (instrumentation) и через photo picker вручную; второй телефон не проверялся.
- A14 PENDING — `CaptureGateTest`; остановка физической камеры в фоне требует устройства.
- A15 PASS частично — пересоздание Activity на «Поездках»; поворот на всех экранах не прогонялся.
- A16 PENDING — Room постоянна; force-stop с выключенной сетью отдельно не проверялся.
- A17 PENDING — все экраны осмотрены в светлой и тёмной теме; шрифт 200% после редизайна не перепроверялся.
- A18 PASS частично — поиск → выдача → рейс → сохранить → поездка → назад, вкладки, deep link и ярлыки; предиктивный жест «назад» пальцем на устройстве не проверялся.
- A19 PASS — все `XScreen` stateless (`state`, `onEvent`, слоты), `@Preview` компилируются без БД.
- A20 PASS — remember / rememberSaveable / derivedStateOf и три вида эффектов перечислены в `labs.md`.
- A21 PENDING — запасных фейковых данных в release нет; демо-данные только в debug и подписаны; первый офлайн-поиск вручную показывает пустое состояние с ошибкой.
- A22 PASS — `SerpApiNetworkDataSourceTest`: 401/403/429/5xx, таймаут, офлайн, битый JSON; кэш сохраняется.
- A23 PASS — пустой успешный ответ очищает выдачу запроса, поездки и избранное не трогаются; «Очистить кэш поиска» тоже их сохраняет (`FlightRepositoryTest`).
- A24 PENDING — данные разделены `searchKey`; тест позднего ответа не выполнен.
- A25 PASS — APK собирается без ключа; ключ только из `local.properties` / `-PSERPAPI_API_KEY`.
- A26 PASS — отсутствие ключа даёт понятную ошибку (`SerpApiNetworkDataSourceTest`, пустое состояние выдачи); демо-данные не входят в release.

## Открытые вопросы

- Live Update не «повышается» до чипа в строке состояния на образе эмулятора API 36: уведомление публикуется с `requestPromotedOngoing=true` и разрешением `POST_PROMOTED_NOTIFICATIONS`, но система не ставит `FLAG_PROMOTED_ONGOING`. Проверить на Pixel с Android 16 QPR (функция включается там).
- Шрифт 200% и TalkBack после редизайна, второй телефон для обмена QR, живые запросы SerpApi.

## Скриншоты (`screenshots/`)

- Поиск: `search.png`, `search-dark.png`; выбор аэропорта: `airport-picker.png`, `airport-picker-dark.png`.
- Выдача: `results.png`, `results-dark.png`, скелетоны `results-loading.png`, `results-loading-dark.png`, без ключа и кэша `results-empty-error.png`.
- Рейс: `flight.png`, `flight-dark.png`.
- Поездки: `trips.png`, `trips-dark.png`, свайп `trips-swipe.png`, «Отменить» `trips-undo.png`, пусто `trips-empty.png`.
- Поездка + QR: `trip.png`, `trip-dark.png`, импортированная `trip-imported.png`, chooser «Поделиться» `share-chooser.png`.
- Избранное: `favorites.png`, `favorites-dark.png`, пусто `favorites-empty.png`.
- Сканер: без разрешения `scanner-no-permission.png`, `scanner-no-permission-dark.png`, камера `scanner-live.png`, найден QR `scanner-found.png` (живой сценарий), `scanner-found-dark.png` (снят тестом `StateScreenshots`).
- Настройки: `settings.png`, `settings-dark.png`.
- Системное: `notification-permission.png`, `notification-denied.png`, `notification-countdown.png`, `launcher-shortcuts.png`.
- Скелетоны и тёмный лист «Найдена поездка» сняты тестом `StateScreenshots` на реальных `ResultsScreen` / `ScannerScreen`: без ключа SerpApi загрузка заканчивается мгновенно. Бесконечные анимации в тестах Compose заморожены, поэтому индикатор pull-to-refresh на этих снимках неподвижен.
