# SkyWay · Авиабилеты

Android / Kotlin / Jetpack Compose. Реальный поиск через SerpApi, Room как SSOT, избранное, планы поездок, QR камерой и из изображения, экспорт через FileProvider. Сохранение не создаёт бронь и не проводит оплату.

## Сборка Android

Проверяемая конфигурация: Gradle 8.14.2, AGP 8.10.1, Kotlin 2.1.21, compile/target SDK 35, minSdk 26. JDK 17–23; зависимости закреплены в Gradle. Укажите Android SDK в локальном `local.properties` (`sdk.dir=...`, файл исключён из Git).

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. Откройте корень проекта в Android Studio. Instrumentation-тестам нужен эмулятор/устройство. Поисковые фикстуры упаковываются только в тестовый APK, в рабочем приложении fake-источника нет.

## Настоящие рейсы

Сначала запустите [backend](backend/README.md). Ключ `SERPAPI_API_KEY` задаётся только на сервере; он не хранится в Android. Пользователь решил подключить ключ позднее: получение живых предложений пока не проверено.

По умолчанию debug APK использует `http://10.0.2.2:8000/` — адрес backend на компьютере из Android Emulator. Для физического устройства с USB:

```sh
adb reverse tcp:8000 tcp:8000
./gradlew :app:assembleDebug -PskywayApiUrl=http://127.0.0.1:8000/
```

Для размещённого сервера задайте `-PskywayApiUrl=https://your-server.example/` (обязателен завершающий `/`). Release запрещает cleartext. Публичный backend требует HTTPS, ограничений доступа и постоянного хранилища счётчиков квоты; автоматического deployment в проекте нет.

Обычный поиск использует локальный кэш 15 минут. «Обновить» запрашивает обновление у провайдера, минуя его кэш, с cooldown 15 секунд. Без API/интернета приложение показывает ошибку и ранее полученные данные. Доступность перевозчиков и направлений зависит от источника.

## Проверка без API-ключа

```sh
uv venv --python 3.13 backend/.venv
uv pip install --python backend/.venv/bin/python -e './backend[dev]'
backend/.venv/bin/python -m pytest backend/tests -q
```

Тестовый набор моделирует ответы API и ошибки; эти данные не попадают в production-поиск. Android instrumentation-тест отдельно создаёт тестовую поездку в БД, сохраняет её из интерфейса, экспортирует PNG и распознаёт его штатным ML Kit.

## Документация

- [Спецификация](docs/superpowers/specs/2026-11-05-skyway-design.md)
- [План](docs/superpowers/plans/2026-11-05-skyway.md)
- [Ход выполнения](docs/superpowers/plans/skyway-execution-log.md)
- [Матрица лабораторных](docs/verification/labs.md)
- [Результаты проверок](docs/verification/acceptance.md)
