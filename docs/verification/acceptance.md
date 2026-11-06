# Проверка SkyWay — 2026-11-06

Среда: macOS, JDK 23, Gradle 8.14.2; Robolectric API 34; Android Emulator Pixel 9 / API 36 (Android 16). Backend: Python 3.13. Реальные запросы SerpApi не выполнялись: ключ отложен пользователем.

## Выполнено

- `backend/.venv/bin/python -m pytest backend/tests -q`: **15 passed**. Одно предупреждение Starlette об устаревающем httpx TestClient.
- `./gradlew :app:testDebugUnitTest :app:connectedDebugAndroidTest :app:lintDebug :app:assembleDebug`: **BUILD SUCCESSFUL**.
- JVM: **12 тестов**, 0 failures/errors. Кодек (5), репозиторий/Room (4), QR renderer (1), защита сканера от поздних/повторных результатов (1), сообщения ошибок (1).
- Устройство: **3 теста**, 0 failures/errors. Сохранение из избранного и открытие QR с пересозданием Activity; экспорт через FileProvider и чтение изображения ML Kit; доступность image picker без разрешения CAMERA.
- Lint: **0 ошибок, 21 предупреждение** (обновления зависимостей и рекомендации API). Baseline для скрытия ошибок не используется.
- Светлая и тёмная темы осмотрены на эмуляторе. При 200% шрифте содержимое прокручивается; нижняя панель переключается на иконки с contentDescription.

APK: `app/build/outputs/apk/debug/app-debug.apk`. Отчёты Gradle: `app/build/reports/tests/testDebugUnitTest/index.html`, `app/build/reports/androidTests/connected/debug/index.html`, `app/build/reports/lint-results-debug.html`.

## Матрица A01–A26

PASS означает проверку указанным способом. PENDING означает, что весь сценарий из спецификации ещё не подтверждён; выполненная часть явно указана. Фикстуры не являются доказательством живого API.

| ID | Статус | Доказательство / что осталось |
|---|---|---|
| A01 | PENDING | Нужен ключ и успешный реальный поиск |
| A02 | PENDING | Серверная валидация покрыта test_api; клиентская реализована в SearchViewModel, отдельный UI-прогон не выполнен |
| A03 | PENDING | TTL 899/900, force и cooldown проверены FlightRepositoryTest; сортировка и соответствие реальной выдаче требуют live-прогона |
| A04 | PENDING | Избранное → детали проверено instrumentation; полный сценарий двух экранов и завершения процесса остаётся ручным |
| A05 | PASS | 10 конкурентных сохранений → одна запись, FlightRepositoryTest; в интеграции нет метода покупки/брони |
| A06 | PASS | Изменённый снимок возвращает Changed, FlightRepositoryTest; UI запрашивает повторное подтверждение (review) |
| A07 | PENDING | Ошибка сохраняет Room-кэш, FlightRepositoryTest; реальное обновление ещё не выполнено |
| A08 | PASS | SkyWayAcceptanceTest: image picker доступен без CAMERA; полноценный диалог отказа вручную не проверялся |
| A09 | PENDING | Null URI не создаёт ошибок/записей и возобновляет сканер (review); отмена системного picker вручную не проверена |
| A10 | PENDING | Предпросмотр/подтверждение реализованы; нужен QR настоящего предложения |
| A11 | PASS | Duplicate/Conflict не добавляют копий и не меняют цену, FlightRepositoryTest |
| A12 | PENDING | Неверные версия/размер/ID/цена покрыты TripCodecTest; повреждённый PNG и изображение без QR требуют прогона |
| A13 | PENDING | PNG → FileProvider → ML Kit → равный payload прошёл на одном эмуляторе; второй телефон не проверен |
| A14 | PENDING | CaptureGateTest проверяет повтор/устаревшее поколение; остановка физической камеры при фоне требует устройства |
| A15 | PENDING | Пересоздание Activity на поездках проходит; все состояния поиска/импорта при повороте не прогнаны |
| A16 | PENDING | Постоянная Room реализована; Activity.recreate проверено, force-stop процесса с сетью off отдельно не проверен |
| A17 | PENDING | Главный экран осмотрен в обеих темах и при 200%; весь набор диалогов/экранов при 200% ещё не пройден |
| A18 | PENDING | Избранное → детали → сохранение → поездки проверено; полный граф и Back требуют дополнительного ручного прогона |
| A19 | PASS | SearchScreen/ResultsScreen/ScannerScreen получают state/callbacks; Preview и composable slots компилируются без БД (review + build) |
| A20 | PASS | Применения remember и трёх эффектов указаны в labs.md и проверены по коду |
| A21 | PENDING | Fake fallback отсутствует (review); сообщение первого офлайн-поиска вручную ещё не проверено |
| A22 | PASS | test_api моделирует 429/timeout/auth/invalid JSON; ErrorTextTest различает сообщения, FlightRepositoryTest сохраняет кэш; живые сбои не воспроизводились |
| A23 | PASS | Успешный пустой ответ очищает membership запроса, отдельные таблицы поездок/избранного не удаляются (тест + review транзакции) |
| A24 | PENDING | ViewModel отменяет прежний job и Flow, данные разделены searchKey; отдельный тест позднего ответа не выполнен |
| A25 | PASS | APK собирается без ключа; ключ только из серверного окружения; SQLite-квота и её повторное открытие покрыты test_quota |
| A26 | PASS | Missing key/ошибки/квота покрыты backend tests; рабочий APK не содержит fixtures; автопокупки тарифа нет |

## Перед демонстрацией живых данных

1. Добавить ключ только в серверный `.env`, выполнить provider probe и обновить provider-probe.md.
2. Запустить backend и пройти поиск → избранное → сохранить → QR.
3. На физическом телефоне проверить разрешения, камеру, фон/возврат, импорт изображения и экспорт через системный chooser. Импортировать PNG на втором устройстве.
4. Пройти оставшиеся PENDING строки, включая force-stop офлайн, Back и крупный шрифт во всех диалогах.

## Скриншоты

- [Светлая тема](screenshots/search.png)
- [Тёмная тема](screenshots/search-dark.png)
- [Шрифт 200%](screenshots/search-font200.png)
- [Главное действие при 200%](screenshots/search-font200-action.png)
