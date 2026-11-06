# SkyWay · Авиабилеты

Android / Kotlin / Jetpack Compose / Material 3. Реальный поиск рейсов через SerpApi (Google Flights) прямо с телефона, Room как единственный источник правды (SSOT), избранное, планы поездок, QR камерой и из изображения, экспорт PNG через FileProvider и в выбранный пользователем файл, добавление рейса в календарь. Сохранение не создаёт бронь и не проводит оплату.

Архитектура: MVVM + однонаправленный поток данных (UDF). Сеть → Room → Flow → ViewModel (`StateFlow<UiState>`) → Compose. UI никогда не обращается к сети напрямую. Зависимости собираются вручную в `di/AppContainer.kt`.

## Сборка

Проверяемая конфигурация: Gradle 8.14.2, AGP 8.10.1, Kotlin 2.1.21, compile/target SDK 35, minSdk 26, JDK 17–23. Укажите Android SDK в `local.properties` (`sdk.dir=...`).

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest   # нужен эмулятор или устройство
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

## Ключ SerpApi

Приложение обращается к `https://serpapi.com/search.json` напрямую, отдельного сервера нет. Ключ задаётся при сборке:

```properties
# local.properties (файл в .gitignore, в Git не попадает)
sdk.dir=/path/to/Android/sdk
SERPAPI_API_KEY=ваш_ключ
```

Либо разово: `./gradlew :app:assembleDebug -PSERPAPI_API_KEY=ваш_ключ`. Ключ попадает в `BuildConfig.SERPAPI_API_KEY`. Без ключа приложение собирается и работает с сохранёнными данными, а поиск показывает понятную ошибку «Ключ SerpApi не задан…».

Ограничение: ключ, встроенный в APK, можно извлечь декомпиляцией. Для учебного проекта это допустимо; в продуктовом приложении запросы шли бы через собственный сервер.

## Поведение поиска

- Обычный поиск берёт локальный кэш, если ему меньше 15 минут; иначе запрашивает SerpApi и записывает ответ в Room.
- «Обновить» обходит кэш (в том числе кэш SerpApi, `no_cache=true`) не чаще раза в 15 секунд на запрос.
- Без сети или при ошибке источника показывается сообщение, а ранее полученные данные остаются на экране.
- Ответ нормализуется в `data/remote/SerpApiMapper.kt`: только прямые рейсы, рубли, локальное время аэропортов → UTC с учётом перехода на зимнее время, дубли сводятся к минимальной цене. Дополнительно сохраняются логотип, самолёт, расстояние между креслами, удобства на борту, выбросы CO₂ и сводка цен (price insights) — если источник их прислал.

## Тесты

JVM-тесты (`app/src/test`) покрывают маппер SerpApi (по фикстурам `contracts/fixtures`), обработку ошибок сети, репозитории на Room (Robolectric) и ViewModel'и с фейковыми репозиториями. Instrumentation-тест сохраняет рейс через интерфейс, экспортирует PNG и распознаёт QR штатным ML Kit.

## Документация

- [Спецификация](docs/superpowers/specs/2026-11-05-skyway-design.md) (исходная, до отказа от сервера-посредника)
- [План](docs/superpowers/plans/2026-11-05-skyway.md)
- [Ход выполнения](docs/superpowers/plans/skyway-execution-log.md)
- [Матрица лабораторных](docs/verification/labs.md)
- [Результаты проверок](docs/verification/acceptance.md)
