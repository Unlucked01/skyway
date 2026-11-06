# Матрица лабораторных

Пути исходников относительно `app/src/main/java/ru/skyway/app/`. Для каждого требования: где смотреть и что показать. Скриншоты — `docs/verification/screenshots/`.

## 1. Material Design

- Тема M3: `ui/theme/Theme.kt` (`SkyWayTheme(themeMode, dynamicColor)`), `ui/theme/Color.kt` (схема из seed #415F91, светлая и тёмная), `ui/theme/Type.kt`, токены движения `ui/theme/Motion.kt` (emphasized easing, 250–600 мс).
- Dynamic color на Android 12+: `dynamicLightColorScheme` / `dynamicDarkColorScheme`, переключатель в настройках (`ui/settings/SettingsScreen.kt`).
- Splash Screen API: `installSplashScreen()` + `setKeepOnScreenCondition` в `MainActivity.kt` держит заставку, пока `MainViewModel` не прочитал тему из DataStore (`MainUiState.Loading → Ready`), поэтому тёмная тема не мигает светлой. Тема заставки `Theme.SkyWay.Starting` в `res/values/themes.xml`.
- Адаптивная иконка с monochrome-слоем (тематическая иконка Android 13+): `res/mipmap-anydpi/ic_launcher.xml`, глиф самолёта `res/drawable/ic_launcher_foreground.xml` на primary-фоне.
- Компоненты по макетам:
  - `TopAppBar` в каждом экране, `LargeTopAppBar` + `exitUntilCollapsedScrollBehavior` на «Поездках» и «Избранном»;
  - `NavigationBar` (выбранная вкладка — заполненная иконка), `FilterChip` (сортировка), `SegmentedButton` (тема), `Switch` с иконкой в бегунке;
  - `ModalBottomSheet` — выбор аэропорта (`ui/search/AirportPickerSheet.kt`) и «Найдена поездка» в сканере;
  - `PullToRefreshBox` на выдаче, `SwipeToDismissBox` (`ui/components/SwipeToDelete.kt`), `Snackbar` с действием «Отменить»;
  - `DatePickerDialog`, `AlertDialog` (подтверждение сохранения/удаления), `FilledIconButton` (смена мест).
- Состояния экранов: загрузка (скелетоны с переливом `ui/common/Shimmer.kt`), контент, пусто (`EmptyState` с иконкой, текстом и действием в `ui/components/Components.kt`), ошибка.
- Сверка с макетами: светлые и тёмные снимки всех экранов в `screenshots/` (Поиск, Выдача, Рейс, Поездки, Поездка + QR, Сканер, Настройки, выбор аэропорта, скелетоны, свайп + «Отменить»).
- Демонстрация: тема «Система/Светлая/Тёмная» и «Цвета из обоев» в настройках; `@Preview` светлый и тёмный у Поиска, Выдачи, Рейса, Поездок, Поездки, Сканера, Настроек.

## 2. Навигация

- Типобезопасные маршруты: `ui/navigation/Routes.kt` (`@Serializable` `Search`, `Results`, `FlightDetails(id)`, `Favorites`, `Trips`, `TripDetails(id)`, `Scanner`, `Settings`); аргументы читаются `toRoute()` в фабриках ViewModel.
- `NavHost` собирается из функций-расширений `NavGraphBuilder` по фичам (`ui/*/XNavigation.kt`) через обёртку `skyWayComposable<T>` (`ui/navigation/SkyWayComposable.kt`), которая отдаёт `AnimatedContentScope` экрана в shared-element модификаторы; сборка в `ui/navigation/SkyWayNavHost.kt`.
- Shared element transitions: `SharedTransitionLayout` вокруг `NavHost`, `LocalSharedTransitionScope` / `LocalNavAnimatedVisibilityScope` и модификаторы `sharedText` / `sharedContainer` (`ui/common/SharedElements.kt`):
  - строка выдачи/избранного → «Рейс»: цена и время вылета/прилёта (`ui/components/FlightRow.kt` → `ui/flight/FlightDetailsScreen.kt`);
  - карточка «Ближайшая» на «Поездках» превращается в карточку QR, маршрут строки — в заголовок (`ui/trips/TripsScreen.kt` → `ui/trip/TripDetailsScreen.kt`).
- Predictive back: `android:enableOnBackInvokedCallback="true"` в `AndroidManifest.xml`; `popExitTransition` NavHost (fade + scale 0.9) прокручивается жестом «назад» вместе с shared elements.
- Нижняя панель с `saveState` / `restoreState`: `ui/navigation/TopLevelDestination.kt`, `ui/SkyWayApp.kt`; на «Рейсе», «Поездке» и «Настройках» панель скрыта, как в макетах.
- Deep link `skyway://trip/{id}`: `ui/trip/TripDetailsNavigation.kt` + intent-filter; его же открывает нажатие на уведомление о вылете.
- App Shortcuts: `res/xml/shortcuts.xml` («Сканировать QR» → `skyway://scanner`, «Мои поездки» → `skyway://trips`). Ярлыки открывают вкладку через `navigateToTopLevel` (`topLevelForDeepLink` в `TopLevelDestination.kt`, обработка в `SkyWayApp.kt`), а не синтетическим стеком deep link: иначе «Поездки» попадали бы в сохранённый стек вкладки «Поиск».
- Демонстрация: `adb shell am start -a android.intent.action.VIEW -d "skyway://trip/<tripId>"`; долгое нажатие на иконку → ярлыки; переключение вкладок сохраняет стек; день в ленте дат заменяет текущую выдачу, а не наслаивает её.

## 3. Локальная БД как SSOT (sync)

- Схема Room (версия 2, экспорт в `app/schemas/`): `data/local/Entities.kt`.
  - `airports` (справочник, заполняется из `assets/airports.json`).
  - `flights` (FK → airports; рейс, цена, самолёт, место для ног, класс, выбросы CO₂).
  - `flight_amenities` (FK → flights, CASCADE; удобства на борту по порядку).
  - `searches` (FK → airports; время получения, сводка цен).
  - `price_history` (FK → searches, CASCADE).
  - `search_results` (связь searches ↔ flights, позиция в выдаче).
  - `favorites` (FK → flights, CASCADE).
  - `trips` (снимок рейса и цены на момент сохранения, без FK — переживает обновление `flights` и импорт по QR).
- DAO: `data/local/Daos.kt` — `@Relation` (`FlightWithAirports`), JOIN выдачи и избранного, агрегат соседних дат (`MIN(priceMinor)` по ±3 дня), последние поиски с минимальной ценой («от 6 920 ₽»), ближайшая поездка; все наблюдаемые запросы возвращают `Flow`.
- Атомарная запись выдачи: `FlightDao.applySearch` (`@Transaction`, `@Upsert` вместо REPLACE, чтобы не удалять избранное каскадом). Очистка кэша `FlightDao.clearSearchCache` удаляет поиски и рейсы, кроме избранных.
- Поток данных: `data/remote/SerpApiService.kt` → `SerpApiMapper.kt` → `data/repository/FlightRepository.kt` (`refresh()` пишет в Room, `observe*()` читают только Room) → ViewModel → UI.
- Свайп + «Отменить» через SSOT: `TripsEvent.Delete` → `TripsViewModel` → `TripRepository.deleteTrip` (Room) → список обновляется подпиской; «Отменить» → `TripsEvent.UndoDelete` → `restoreTrip` возвращает тот же снимок. Так же «Избранное» (`FavoritesEvent.Remove / UndoRemove`).
- Кэш 15 минут и пауза 15 секунд перед принудительным обновлением: `OfflineFirstFlightRepository.refresh`; потянуть выдачу вниз раньше 15 с — snackbar «Подождите 15 секунд перед обновлением».
- Демонстрация: выдача из Room без сети; удалить поездку свайпом и вернуть; «Очистить кэш поиска» в настройках — поездки и избранное остаются.

## 4. Взаимодействие с системными ресурсами

- Камера и разрешение: `ui/scanner/ScannerScreen.kt` — `RequestPermission(CAMERA)`, rationale, переход в настройки после «Больше не спрашивать»; с выданным разрешением камера стартует сама; `scanner/ScannerSession.kt` — CameraX + ML Kit.
- Уведомления (Departure Live Update), `notifications/` и `data/reminders/`:
  - при сохранении **первой** поездки (`SaveResult.Saved.isFirstTrip`, `ImportResult.Saved.isFirstTrip`) ViewModel шлёт эффект, `SkyWayApp` запрашивает `POST_NOTIFICATIONS` через `rememberLauncherForActivityResult(RequestPermission())`; отказ — snackbar, приложение работает без напоминаний;
  - `RoomTripRepository` планирует напоминания при сохранении/импорте/«Отменить» и отменяет при удалении (`TripReminderScheduler`, реализация `WorkManagerTripReminderScheduler`, теги по id поездки);
  - правила — чистая функция `ReminderPlanner.plan` (за сутки до вылета; в день вылета обратный отсчёт за 6 ч с обновлениями за 6/4/2/1 ч, 30 и 10 мин);
  - `DepartureNotifications`: каналы «Напоминания о вылете» и «Обратный отсчёт до вылета»; ongoing-уведомление `NotificationCompat.ProgressStyle` (иконка-самолёт на треке), обратный хронометр до вылета, `setShortCriticalText`, `setRequestPromotedOngoing(true)` и разрешение `POST_PROMOTED_NOTIFICATIONS` для Live Updates Android 16, `setTimeoutAfter` после вылета; нажатие открывает `skyway://trip/{id}`;
  - `DepartureReminderWorker` перечитывает поездку из Room: удалённая поездка не уведомляет.
- Яркость экрана: `DisposableEffect` в `TripDetailsRoute` ставит `window.attributes.screenBrightness = 1f` и возвращает прежнее значение в `onDispose` (проверено: `sbrt=1.0` в `dumpsys window` на экране QR, после выхода сброшено).
- Intent / другие приложения: `sharing/SystemIntents.kt` — `ACTION_SEND` (поделиться PNG), `ACTION_INSERT` в `CalendarContract.Events`, настройки приложения; `ActivityNotFoundException` → сообщение.
- Content Provider: `FileProvider` (`res/xml/file_paths.xml`) отдаёт `content://` для отправки; `ContentResolver.openInputStream` читает выбранное изображение (`scanner/QrImageReader.kt`), `openOutputStream` пишет PNG в выбранный файл (`sharing/TripImageExporter.kt`).
- Размещение данных: экспорт в `cacheDir/exports` (чистится через 7 дней), файл пользователя через SAF (`CreateDocument("image/png")`), БД, DataStore и WorkManager во внутреннем хранилище, бэкап отключён.
- Демонстрация: «Поделиться» на поездке → системный chooser с PNG; этот PNG выбрать в «Сканер → Выбрать изображение» → лист «Найдена поездка» → «Добавить» (снимки `share-chooser.png`, `scanner-found.png`, `trip-imported.png`).

## Дополнительные требования

- Activity Result API:
  - `RequestPermission(CAMERA)` и `PickVisualMedia` в `ui/scanner/ScannerScreen.kt`;
  - `RequestPermission(POST_NOTIFICATIONS)` в `ui/SkyWayApp.kt`;
  - `CreateDocument("image/png")` в `ui/trip/TripDetailsScreen.kt`.
- ViewModel (stateful state / stateless args), по одной на экран, фабрики `viewModelFactory { initializer { … } }` через `APPLICATION_KEY` и `AppContainer`:
  - `ui/search/SearchViewModel.kt` — форма в `SavedStateHandle`, ближайшая поездка с числом дней, последние поиски с ценой и названиями городов (уже в `UiState`);
  - `ui/results/ResultsViewModel.kt` — аргументы маршрута через `toRoute()`, лента дат ±3 дня (`dateStrip`), «лучшая» цена;
  - `ui/flight/FlightDetailsViewModel.kt`, `ui/favorites/FavoritesViewModel.kt`, `ui/trips/TripsViewModel.kt`;
  - `ui/trip/TripDetailsViewModel.kt` — снимок цены, текущая цена этого рейса в кэше, «через N дней»;
  - `ui/scanner/ScannerViewModel.kt`, `ui/settings/SettingsViewModel.kt`, `MainViewModel.kt`.
- Разделение stateful / stateless: каждый экран — `XRoute(viewModel, колбэки навигации)` + `XScreen(state, onEvent)`; в `XScreen` нет репозиториев и `Context`-логики (разрешения, интенты, яркость, лаунчеры — в `XRoute` или `SkyWayApp`); у `XScreen` есть `@Preview` (`ui/preview/PreviewData.kt`).
- Разметка в лямбдах (slot API):
  - `ui/components/Components.kt` — `SkyWayScaffold(bottomBar, content)`, `SkyWayTopBar(title, actions)`, `InfoRow(…, value)`, `EmptyState(…, action)`;
  - `ui/components/SwipeToDelete.kt` — `SwipeToDeleteBox(onDelete) { content }`;
  - `ui/scanner/ScannerScreen.kt` — `cameraContent`.
- `remember {}` / `rememberSaveable`:
  - `remember` — `SnackbarHostState`, `PreviewView`, `Animatable` анимаций, `MutableInteractionSource` кнопок QR;
  - `rememberSaveable` — открытый лист аэропортов и дата, текст поиска аэропорта, счётчик поворотов кнопки «поменять», флаги диалогов, «вход уже проигран» у ступенчатой анимации;
  - `derivedStateOf` — совпадения аэропортов в `ui/search/AirportPickerSheet.kt`.
- Побочные эффекты:
  - `LaunchedEffect` — эффекты ViewModel (`ui/common/ObserveAsEvents.kt`), синхронизация вкладки и ярлык запуска (`ui/SkyWayApp.kt`), автостарт камеры (`ScannerRoute`), анимации входа/линии/QR;
  - `DisposableEffect` — жизненный цикл и закрытие камеры (`ui/scanner/ScannerScreen.kt`), максимальная яркость на QR (`ui/trip/TripDetailsScreen.kt`);
  - `SideEffect` — цвет иконок системных панелей под тему (`ui/theme/Theme.kt`).
- Haptics (`LocalHapticFeedback`): `ToggleOn/ToggleOff` на «сердечке» (`FavoriteButton` в `ui/components/FlightRow.kt`), `Confirm` при найденном QR (эффект `ScannerEffect.CodeFound` → `ScannerRoute`).
- Анимации из макетов (≈250–600 мс, emphasized easing):
  - ступенчатое появление списков — `ui/common/Entrance.kt` (одни часы на экран, читаются в `graphicsLayer`, без рекомпозиции; в превью — сразу финальный кадр); перестановка при сортировке — `Modifier.animateItem()`;
  - поворот «поменять местами» на 180°, «пульс» сердечка, линия маршрута рисуется (горизонтальная `ui/components/TripVisuals.kt`, вертикальная на «Рейсе») и пульсирующая точка прилёта;
  - появление QR (scale 0.92 → 1 + fade), уголки кнопок QR скругляются при нажатии;
  - сканер: бегущая линия и «дыхание» рамки (`rememberInfiniteTransition`), при найденном коде рамка сжимается и зеленеет;
  - скелетоны с переливом, листы M3 и переходы NavHost.
- MVVM + UDF + SSOT: см. следующий раздел.

## Архитектура и рекомпозиция

### Поток данных: MVVM + UDF в стиле MVI

```
          onEvent(XEvent)                      запрос / запись
  XScreen ───────────────▶ XViewModel ───────────────▶ Repository ──▶ SerpApi
     ▲                         │                           │
     │ StateFlow<XUiState>     │ combine + stateIn         ▼
     └─────────────────────────┴────────── Flow ◀──── Room (SSOT)
          Channel<XEffect> ──▶ ObserveAsEvents (навигация, snackbar, share)
```

- Архитектура — MVVM с однонаправленным потоком данных. По форме это MVI: у каждого экрана одно состояние, один вход для намерений и отдельный канал эффектов.
- **State** — одно неизменяемое `XUiState` на экран (`data class` или `sealed interface` Loading / Content / Empty / Error). `XScreen` ничего не хранит сам и рисует только то, что пришло в `state`; даже названия городов и «через N дней» вычислены во ViewModel.
- **Intent** — запечатанный `XEvent` и единственная точка входа `fun onEvent(event: XEvent)` во ViewModel. Примеры: `TripsEvent.Delete | UndoDelete | TripClicked` в `ui/trips/TripsViewModel.kt`, `TripDetailsEvent.Share | SaveImage | AddToCalendar | DeleteConfirmed | BackClicked` в `ui/trip/TripDetailsViewModel.kt`. Нажатия «назад», строк и вкладок-действий тоже идут событиями и возвращаются эффектами навигации.
- **Effect** — одноразовые действия (переход, snackbar с «Отменить», системный share, выбор файла, запрос разрешения на уведомления, тактильный отклик) идут через `Channel<XEffect>` → `receiveAsFlow()`, а не через состояние, иначе повторялись бы после поворота. Собираются в `ui/common/ObserveAsEvents.kt`: `LaunchedEffect` + `repeatOnLifecycle(STARTED)`, `Dispatchers.Main.immediate`, чтобы эффект не потерялся.
- **SSOT** — ViewModel не держит копию данных, она подписана на Flow из Room. Сеть только пишет в Room (`@Transaction applySearch`), UI видит изменения через ту же подписку. Удаление поездки в БД обновляет «Поездки», карточку «Ближайшая поездка» на поиске и снимает напоминания о вылете без ручной синхронизации.
- **Отличие от «чистого» MVI:** состояние не считается редьюсером `(state, intent) → state`, а собирается из нескольких Flow (`combine` + `stateIn(WhileSubscribed(5000))`). Это подход из официальных рекомендаций Android.
- **Сканер:** состояние «камера включена / код найден» временное и живёт в `MutableStateFlow` внутри `ScannerViewModel`. В Room попадает только результат — импортированная поездка.
- **Настройки:** эффекты — snackbar «Кэш поиска очищен» и возврат назад; тема и dynamic color сохраняются в DataStore и приходят обратно потоком.

### Рекомпозиция: что перерисовывается при изменении состояния

- `collectAsStateWithLifecycle()` во всех `XRoute` превращает `StateFlow` в Compose `State` и останавливает сбор, когда экран не виден.
- Compose запоминает, в каких composable-функциях было **прочитано** состояние, и при изменении перезапускает только их (recompose scope), а не всё дерево.
- **Пропуск (skipping).** При перезапуске родителя дочерние функции с неизменёнными параметрами пропускаются. Поэтому `UiState` и модели — неизменяемые `data class`: изменилась цена — перерисуется строка цены, QR-картинка пропустится.
  - Kotlin 2.1.21 включает Strong Skipping Mode по умолчанию, поэтому пропуск работает и для параметров-коллекций: нестабильные параметры сравниваются по ссылке.
- **Анимации без рекомпозиции:** значения анимаций читаются в `graphicsLayer { … }` / `drawBehind` (ступенчатый вход, линия маршрута, «пульс», рамка сканера) — меняется только фаза отрисовки.
- **Ленивые списки с ключами:** `key = { flight.flightId }` в `ui/results/ResultsScreen.kt` и `ui/favorites/FavoritesScreen.kt`, `key = { trip.tripId }` в `ui/trips/TripsScreen.kt`, ключи с IATA-кодом в выборе аэропорта (`ui/search/AirportPickerSheet.kt`). При удалении или вставке одного элемента перерисовывается и анимируется только он (`animateItem()`).
- **`derivedStateOf`** (`ui/search/AirportPickerSheet.kt`) — совпадения пересчитываются от текста поиска, но вызывают рекомпозицию, только если сам результат изменился.
- **Лямбды-события** (`onEvent`) стабильны, поэтому передача их вниз по дереву не ломает пропуск.

### Демонстрация на защите

1. Запустить приложение из Android Studio → **Layout Inspector** → включить **Show Recomposition Counts**.
2. На «Выдаче» нажать «сердечко» у одного рейса: счётчик растёт только у этой строки, у остальных строк и шапки остаётся прежним.
3. Удалить поездку свайпом: перерисовывается и анимируется одна строка списка; «Отменить» возвращает её из Room.
4. Для SSOT: удалить поездку на её экране, вернуться на «Поиск» — карточка «Ближайшая поездка» обновилась сама, хотя экран поиска ничего не перезагружал.

## Демо-данные без ключа SerpApi

- Только debug-сборка: `app/src/debug/java/ru/skyway/app/debug/DemoDataReceiver.kt` (receiver объявлен в `app/src/debug/AndroidManifest.xml`, защищён разрешением `DUMP`, которое есть только у adb shell). В release не попадает.
- Заменяет содержимое Room демо-рейсами; у каждого рейса источник «Демо-данные (debug-сборка)», он виден в подписи на экране рейса.
- Запуск: `adb shell am broadcast -a ru.skyway.app.debug.SEED_DEMO -n ru.skyway.app/.debug.DemoDataReceiver`; с `--ez countdown true` добавляется поездка через ~3 ч для показа уведомления обратного отсчёта.

## Тесты

- JVM (`app/src/test/…`, 86 тестов):
  - `data/remote/SerpApiMapperTest.kt`, `SerpApiNetworkDataSourceTest.kt` — нормализация и ошибки источника;
  - `data/FlightRepositoryTest.kt`, `TripRepositoryTest.kt` — Room (Robolectric): TTL, cooldown, офлайн, снимок поездки, соседние даты, цены последних поисков, очистка кэша без потери избранного и поездок, напоминания при сохранении/удалении/«Отменить», флаг первой поездки;
  - `data/reminders/ReminderPlannerTest.kt` — расписание напоминаний и правило запроса `POST_NOTIFICATIONS` (чистые функции);
  - `ui/*ViewModelTest.kt` — Search, Results (лента дат, «лучшая», эффекты навигации), FlightDetails (запрос уведомлений на первой поездке), TripDetails, Scanner (тактильный эффект, первая поездка из QR), Trips (свайп + «Отменить»), Favorites, Settings (очистка кэша);
  - `model/FormattingTest.kt`, `ui/FlightDisplayTest.kt`, `ui/ShortcutRoutingTest.kt` — склонения, даты, удобства на борту, маршрутизация ярлыков.
- Устройство (`app/src/androidTest/…`, 8 тестов): сохранение из избранного и пересоздание Activity, свайп-удаление и «Отменить», экспорт PNG → ML Kit, сканер без разрешения камеры; `StateScreenshots` снимает состояния, недоступные без ключа и камеры (скелетоны, лист «Найдена поездка» в тёмной теме).

Живой поиск требует ключа SerpApi в `local.properties`. Без ключа экраны показываются на демо-данных debug-сборки, явно подписанных как демо.
