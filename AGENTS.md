# AGENTS.md — SmenaDay

Инструкции для AI-агента в Android Studio.
Читай этот файл перед любой нетривиальной задачей. Не выдумывай архитектуру — следуй существующей.

---

## 1. Язык общения

- Всегда отвечай и общайся **только на русском языке**.
- Отчёты, комментарии в коде, сообщения коммитов — на русском (кроме технических терминов и имён API).
- Если пользователь пишет на русском — не переходи на английский.

---

## 2. Проект

- **Имя:** SmenaDay (`com.smenaday.app`)
- **Стек:** Kotlin, Jetpack Compose, Material3, Room, DataStore, WorkManager, Glance widgets, AlarmManager
- **Модуль:** single-module `:app`
- **minSdk 26 · targetSdk 37 · compileSdk 37**
- **Flavors:** `stable` / `beta` (dimension `channel`)
- **Языки UI:** RU + EN (`values/strings.xml`, `values-en/strings.xml`)
- **Лицензия:** GPLv3, без биллинга и обязательных аккаунтов
- **Версия БД Room:** смотри `AppDatabase` (на момент аудита v7)
- **Версия приложения:** `gradle.properties` → `APP_VERSION_NAME` / `APP_VERSION_CODE`

### Архитектура (не ломать)

```
ui/feature/{calendar,stats,settings,onboarding}/  — Compose + ViewModel
core/database/   — Room entities, DAOs, SeedRepository, migrations
core/domain/     — калькуляторы (objects): ShiftCalculator, StatsCalculator,
                   ForecastCalculator, CurrentShiftResolver, EffectiveDay
core/model/      — domain-модели и enums
core/alarm/      — AlarmScheduler, AlarmReceiver, NotificationHelper, BootReceiver
core/reminder/   — ReminderScheduler, ReminderWorker
core/export/     — PDF, ICS, ProfileTransfer, QR, backup
core/sync/       — Wi-Fi P2P (NanoHTTPD)
core/datastore/  — UiSettings (тема, язык, activeProfileId, …)
widget/          — Glance (ShiftWidget + WidgetDataLoader + WidgetScheduler)
```

**Паттерн данных:**
- Профиль → pattern (цикл) + shift types + day overrides/entries + settings
- `ShiftCalculator.getEffectiveDay(...)` — единственный источник «что за день»
- Статистика только через `StatsCalculator` / `ForecastCalculator`
- Не дублировать расчёт часов/оплаты в UI

**Активный профиль:**
- После внедрения мультипрофиля: ViewModel / виджет / будильник читают
  `activeProfileId` из DataStore, иначе `profileDao().getAll().first()`
- Не хардкодить «первый профиль» в новом коде

---

## 3. Коммиты и пуш (делать самому)

Когда пользователь пишет «коммит», «закоммить», «пуш» или «релиз» — **не спрашивай разрешения**, а сразу:

1. Проверь `git status`.
2. Сформулируй осмысленное сообщение коммита:
    - Формат: `Release vX.Y.Z: краткое описание` или `Fix: …` / `Feat: …` / `Refactor: …`.
3. Выполни:
   ```bash
   git add .
   git commit -m "<сообщение>"
   git push origin main
   ```

Если пользователь написал «релиз» (или «релиз vX.Y.Z»):

1. Подними `APP_VERSION_NAME` и `APP_VERSION_CODE` в `gradle.properties` (код строго +1).
2. Обнови `CHANGELOG.md` (секция `## [X.Y.Z] — YYYY-MM-DD`).
3. Закоммить: `Release vX.Y.Z (versionCode N)`.
4. Создай тег и запушь:
   ```bash
   git tag vX.Y.Z
   git push origin vX.Y.Z
   ```
   CI (`.github/workflows/release.yml`, теги `v*`) соберёт APK и опубликует GitHub Release.
   `versionName` в CI — из тега, `versionCode` — из `APP_VERSION_CODE`.

### Только stable-релизы на GitHub

- Тег и GitHub Release — **только для stable** (без суффикса `-beta`).
- Бета-теги на GitHub **не публикуются** (`release.yml` игнорирует теги с `-`).
- Бета собирается локально:
  ```bash
  ./gradlew assembleBetaRelease
  adb -s <device> install -r app/build/outputs/apk/beta/release/app-beta-release.apk
  ```
- Удалить ошибочный beta-тег/релиз:
  ```bash
  gh release delete <tag> --yes --cleanup-tag
  git push origin :refs/tags/<tag>
  ```

---

## 4. Тесты (обязательно)

Перед каждым коммитом:

```bash
./gradlew testBetaDebugUnitTest
```

- Тесты падают → **не коммить**, сначала исправь.
- Новые фичи → unit-тесты (JUnit4) в `app/src/test/...`.
- Критичное (БД, миграции, расчёты) → instrumented в `app/src/androidTest/...`.
- Покрывай `StatsCalculator`, `ShiftCalculator`, `CurrentShiftResolver`, `DurationFormatter`, экспорт/импорт.
- Изменение Room-сущностей → `Migration` + тест миграции.
- Перед пушем по возможности как в CI:
  ```bash
  ./gradlew testStableDebugUnitTest testBetaDebugUnitTest lintStableDebug lintBetaDebug detekt
  ```
- Если CI падает на 429 Maven Central — `.github/scripts/gradlew-retry.sh` (3 попытки, пауза 25 с).

---

## 5. Размер файлов и декомпозиция

- Не создавай файлы больше ~500–600 строк. Разрастается → выноси логику.
- Один файл = одна ответственность.
- Большие Composable разбивай на приватные функции / отдельные файлы.
- ViewModel целевой лимит ~400–500 строк; логику — в use-case/хелперы.
- Файл уже 800+ строк → предложи рефакторинг и разбей.

---

## 6. Качество кода

- Стиль проекта: Kotlin, Compose, Material 3, Room, KSP.
- Не используй `!!` без проверки; не глотай исключения.
- Строки — только `stringResource` (RU + EN). Никакого хардкода в Compose.
- Не ломай существующие миграции БД и формат экспорта (обратная совместимость).
- **Room schema change:**
    - поднять `version` в `AppDatabase`
    - написать `Migration(from, to)`
    - тест в `MigrationTest.kt`
    - обновить exported schema в `app/schemas/`
- **Экспорт / бэкап / QR:** новые поля в DTO только optional с default; старые файлы должны импортироваться.
- Учитывай detekt (`app/detekt.yml`, baseline `app/detekt-baseline.xml`).
- После изменений: `./gradlew assembleBetaDebug`.
- Не коммить `*.new`, `*.hprof`, `*.apk`, `*.aab`, `/.artifacts/` (см. `.gitignore`).
- Не добавлять Google-only фичи без fallback (ML Kit, Geofencing, Wear).
- Не добавлять биллинг, аккаунты, обязательный интернет.
- Не переписывать календарь/статистику «с нуля» и не менять DI/навигацию без запроса.

---

## 7. Как трогать ключевые зоны

### Календарь и день
- UI: `CalendarScreen`, `DayBottomSheet`, `CalendarComponents`, `MonthLegend`
- Логика: `CalendarViewModel`, `ShiftCalculator`, `EffectiveDay`
- Сейчас **одна** смена на дату (unique index). Multi-slot — только отдельной задачей с миграцией.

### Статистика и деньги
- UI: `StatsScreen`
- Логика: `StatsViewModel`, `StatsCalculator`, `ForecastCalculator`
- Оплата: `FinanceSettingsScreen`, `ShiftTypeEditorDialog`, `ProfileSettingsEntity`

### Типы смен и цикл
- `ShiftTypeEntity` / `ShiftTypesScreen` / `ShiftTypeEditorDialog`
- Пресеты: `SchedulePreset` в `OnboardingViewModel` + `ScheduleSettingsContent`
- Сиды: `SeedRepository`

### Будильники
- `AlarmScheduler` (exact + setAlarmClock), `NotificationHelper`
- Каналы Android неизменяемы после создания → новые настройки звука = новый channel id

### Виджеты
- `ShiftWidget`, `WidgetDataLoader`, `WidgetCache`, `WidgetScheduler`
- Quick actions — Glance ActionCallback + Worker

### Экспорт
- PDF: `MonthPdfExporter`, `YearPdfExporter`, `PdfSharer`
- ICS: `IcsExporter`
- Профиль: `ProfileTransfer`, `ProfileQrCodec`, `SyncManager`

---

## 8. Roadmap (не делать всё сразу)

Одна задача за раз. Сначала план (файлы + шаги), потом код — особенно если ломается схема БД.

| Приоритет | Тема | Суть |
|---|---|---|
| P0 | Мультипрофиль | `activeProfileId`, экран профилей, все потребители |
| P0 | Перерывы | `breakMinutes` в типе и в дне, вычитание в StatsCalculator |
| P0 | Таймер | active_session, start/pause/stop, notification, clock-out reminder |
| P1 | Несколько смен/день | day_entries без unique, DayPlan list, UI слотов |
| P1 | Планирование | пресеты 6/1, 2-2-3, Pitman…; копирование; week view |
| P1 | Деньги | периоды (неделя/1–15), план vs факт, коэффициенты, счётчики дней |
| P2 | Отчёты | CSV, ICS за период, шаринг текстом |
| P2 | Приватность | PIN/биометрия, скрыть суммы, несколько alarm offsets |
| P3 | Опционально | импорт OCR, гео, Wear, облако SAF |

### Шаблон задачи

```text
Следуй AGENTS.md.

Задача: [одна конкретная фича].
Не входит: [что не трогать].
Нужна миграция Room? да/нет.
Сначала список файлов и шаги, потом код.
```

---

## 9. Отчётность

После задачи присылай краткий отчёт:

- Что сделано (список).
- Какие тесты запускал и результат.
- Какие файлы изменены/созданы.
- Если что-то не получилось — скажи прямо, не выдавай желаемое за действительное.

---

## Полезные команды

```bash
./gradlew testBetaDebugUnitTest
./gradlew testStableDebugUnitTest testBetaDebugUnitTest lintStableDebug lintBetaDebug detekt
./gradlew :app:assembleBetaDebug
./gradlew assembleBetaRelease
./gradlew detekt
./gradlew connectedBetaDebugAndroidTest
bash .github/scripts/gradlew-retry.sh <tasks>
```

---

## Глоссарий

| Термин | Смысл |
|---|---|
| Pattern / cycle | Повторяющаяся последовательность категорий (2/2, 5/2, …) |
| Override / entry | Ручная правка конкретного дня |
| EffectiveDay | Итоговый день после cycle + override |
| PART_TIME | Подработка (сейчас источник overtime в статистике) |
| isFullNightShift | Вся смена считается ночной |
| isSalaryDerived | Цена смены = оклад / число основных смен месяца |
| Overlay profile | Второй профиль поверх календаря (не активный для stats/alarm) |
