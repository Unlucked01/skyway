# Матрица лабораторных

Пути исходников относительно `app/src/main/java/ru/skyway/app/`.

| Требование | Где смотреть | Демонстрация |
|---|---|---|
| Material 3, компоненты, тема | MainActivity.kt; ui/search/SearchScreen.kt; ui/components/Components.kt | Светлая/тёмная темы, карточки, date picker, ошибки |
| Навигация | ui/navigation/SkyWayNavHost.kt | Четыре раздела, детали, Back, сохранение стека |
| Room, SSOT | data/local/SkyWayDatabase.kt; data/repository/FlightRepository.kt | Избранное на разных экранах; API → транзакция → Flow |
| Stateful/stateless + ViewModel | ui/search/SearchViewModel.kt; SearchScreen.kt | StateFlow → Route → state/callbacks; Preview без ViewModel |
| Разметка в лямбдах | ui/components/Components.kt | SkyWayScaffold: topBar/bottomBar/content; TripCard: actions |
| remember | ui/navigation/SkyWayNavHost.kt | SnackbarHostState сохраняется между рекомпозициями |
| LaunchedEffect | ui/navigation/SkyWayNavHost.kt | Сообщение по message.id и acknowledge |
| SideEffect | ui/navigation/SkyWayNavHost.kt; components/UiDiagnostics | Публикация раздела/темы; debug-кнопка в настройках |
| DisposableEffect | ui/scanner/ScannerRoute.kt | Observer жизненного цикла + закрытие ScannerSession |
| Activity Result API | ui/scanner/ScannerRoute.kt | RequestPermission(CAMERA), GetContent(image/*) |
| Камера | scanner/ScannerSession.kt | CameraX, ML Kit, закрытие кадров, остановка при уходе |
| Intent / Content Provider | sharing/TripSharing.kt; manifest; res/xml/file_paths.xml | ACTION_SEND, content URI, временное разрешение |
| QR-валидация | model/TripCodec.kt | Формат SkyWay, ограничения, конфликт/дубликат |

Демонстрация live API остаётся зависимой от ключа SerpApi. Без ключа можно проверить экраны, системные действия и QR тестовой поездки, явно назвав её тестовой.
