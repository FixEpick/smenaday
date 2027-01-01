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
- **Версия БД Room:** **v11** (`AppDatabase.version = 11`, 10 миграций: 1→2 … 10→11),
  актуальная экспортированная схема — `app/schemas/com.smenaday.app.core.database.AppDatabase/11.json`
  (файлы схем: `1.json` … `11.json`)
- **Версия приложения:** `gradle.properties` → `APP_VERSION_NAME` / `APP_VERSION_CODE`
  (на момент актуализации: `1.9.4` / `30`)

### Архитектура (не ломать)

```
ui/feature/{calendar,stats,settings,onboarding}/  — Compose + ViewModel
ui/components/, ui/navigation/, ui/theme/, ui/util/
core/database/   — Room entities, DAOs, Converters, DatabaseMappers, SeedRepository
core/domain/     — калькуляторы (objects): ShiftCalculator, StatsCalculator,
                   PlanFactCalculator, ForecastCalculator, CurrentShiftResolver,
                   StatsPeriods, DayCopyHelper, DateTimeConverters.
                   EffectiveDay / DayPlan — модели данных, НЕ калькуляторы
core/model/      — domain-модели и enums (PayMethod, PayMode, ShiftCategory,
                   NightBonusType, HourPrecision, TaxDisplayMode)
core/alarm/      — AlarmScheduler (exact + setAlarmClock), AlarmReceiver,
                   NotificationHelper, BootReceiver
core/reminder/   — ReminderScheduler, ReminderWorker
core/timer/      — TimeTrackRepository, SessionCalculator, SessionNotifier,
                   ClockOutReminder, ClockOutReminderReceiver, SessionActionReceiver
core/backup/     — BackupManager, BackupWorker (локальный полный бэкап БД через MediaStore)
core/export/     — PDF: MonthPdfExporter, YearPdfExporter, PdfSharer;
                   ICS: IcsExporter;
                   профиль: ProfileTransfer, ProfileTransferDto, ProfileQrCodec,
                   ProfileQrMapping, QrCodeGenerator
core/sync/       — Wi-Fi P2P (NanoHTTPD): SyncManager
core/datastore/  — AppDataStore (UiSettings), UiSettingsRepository,
                   ActiveProfileHelper, LocaleReloader
core/updater/    — UpdateChecker, ApkDownloader
core/util/       — DurationFormatter
widget/          — Glance (ShiftWidget + WidgetDataLoader + WidgetCache +
                   WidgetScheduler + Quick actions: SessionQuickActionCallback,
                   WidgetSessionWorker, WidgetUpdateWorker, WidgetAlarmReceiver)
```

**Паттерн данных:**
- Профиль → pattern (цикл) + shift types + day entries (слоты дня) + settings
- План дня — только через `ShiftCalculator.getDayPlan(...)`: даёт `DayPlan` со списком
  слотов `EffectiveDay` (0..N слотов). `getEffectiveDay(...)` оставлен как совместимая
  обёртка над `getDayPlan(...).primary` и вне `ShiftCalculator` не используется.
- Статистика только через `StatsCalculator` / `ForecastCalculator` / `PlanFactCalculator`
  (`StatsCalculator.calculatePlanFact(...)` делегирует в `PlanFactCalculator`).
- Не дублировать расчёт часов/оплаты в UI.

**Активный профиль (мультипрофиль реализован):**
- ViewModel / виджет / будильник / таймер читают активный профиль через
  `activeProfileFlow(profileDao, uiSettingsRepository)`: `activeProfileId` из DataStore,
  иначе `profileDao().getAll().first()`
- Не хардкодить «первый профиль» в новом коде
- Удаление активного профиля: `onProfileDeleted(...)` сбрасывает `activeProfileId`
  на другой профиль (последний профиль удалить нельзя)

### База данных (Room v11)

Таблицы (по `app/schemas/com.smenaday.app.core.database.AppDatabase/11.json`):

| Таблица | Ключевые поля и ограничения |
|---|---|
| `profiles` | `id`, `externalId` (UNIQUE), `name`, `isOwn`, `color`, `createdAt`, `updatedAt`, `deviceId` |
| `profile_settings` | PK `profileId` (FK → `profiles` CASCADE), `currencySymbol`, `taxPercent`, `taxDisplayMode`, `hourPrecision`, `nightIntervalStart`, `nightIntervalEnd`, `payMode`, `monthlySalary`, `salaryShiftTypeIds` |
| `shift_types` | `id`, `profileId` (FK CASCADE), `category`, `displayName`, `color`, `defaultStartTime`, `defaultEndTime`, `payMethod`, `payAmount`, `salaryNormHoursMonth`, `nightBonusType`, `nightBonusValue`, `alarmMinutesBefore`, `isPaid`, `paidFixedPerDay`, `isFullNightShift`, `isSalaryDerived`, `defaultBreakMinutes`; UNIQUE(`profileId`, `category`) |
| `shift_patterns` | `id`, `profileId` (FK CASCADE, UNIQUE), `anchorDateUtc`, `cycleLength`, `sequence`, `startDateUtc` |
| `day_entries` | `id`, `profileId` (FK CASCADE), `dateUtc`, `sortOrder`, `shiftTypeId` (FK CASCADE), `customStartTime`, `customEndTime`, `manualAlarmTime`, `customPayAmount`, `breakMinutes`; индексы `index_day_entries_profileId_dateUtc` (**не уникальный**) и `index_day_entries_shiftTypeId` |
| `notes` | `id`, `profileId` (FK CASCADE), `dateUtc`, `position`, `text`, `isYearlyRecurring`; UNIQUE(`profileId`, `dateUtc`, `position`) |
| `reminders` | `id`, `profileId` (FK CASCADE), `dateUtc`, `timeOfDay`, `message`, `isEnabled`; UNIQUE(`profileId`, `dateUtc`) |
| `active_session` | `id` (PK, singleton `id = 1`), `profileId` (FK CASCADE), `shiftTypeId`, `entryId`, `dateUtc`, `startedAt`, `pausedAt`, `pausedTotalMs`, `plannedEndAt`; индекс `index_active_session_profileId` |
| `session_history` | `id` (autoincrement), `profileId` (FK CASCADE), `dateUtc`, `shiftTypeId`, `entryId`, `startedAt`, `endedAt`, `pausedTotalMs`, `breakMinutes`, `plannedMinutes`, `workedMinutes`; индекс `index_session_history_profileId_dateUtc` |

### Миграции (фактическая последовательность, `AppDatabase.kt`)

| # | Переход | Что делает |
|---|---|---|
| 1 | 1 → 2 | `shift_patterns.startDateUtc` (дата начала графика) |
| 2 | 2 → 3 | `profile_settings`: `payMode`, `monthlySalary`, `salaryShiftTypeIds` |
| 3 | 3 → 4 | `day_overrides.customPayAmount` (своя оплата за день) |
| 4 | 4 → 5 | `notes.isYearlyRecurring`, `shift_types.isFullNightShift`, `shift_types.isSalaryDerived` |
| 5 | 5 → 6 | `UPDATE shift_types SET isFullNightShift = 1 WHERE category = 'NIGHT'` |
| 6 | 6 → 7 | `UPDATE shift_types SET isFullNightShift = 0 WHERE category != 'NIGHT' AND isFullNightShift = 1` |
| 7 | 7 → 8 | перерывы: `shift_types.defaultBreakMinutes`, `day_overrides.breakMinutes` |
| 8 | 8 → 9 | таблица `active_session` + индекс по `profileId` |
| 9 | 9 → 10 | `day_overrides` → `day_entries` с `sortOrder` (перенос данных, `sortOrder = 0`), DROP `day_overrides`, **не уникальные** индексы `index_day_entries_profileId_dateUtc` / `index_day_entries_shiftTypeId`, `active_session.entryId` |
| 10 | 10 → 11 | таблица `session_history` + индекс `index_session_history_profileId_dateUtc` |

Все 10 миграций зарегистрированы в `AppDatabase.getInstance(...)`.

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
- Изменение Room-сущностей → `Migration` + тест миграции + обновление `app/schemas/...`.
- Перед пушем по возможности как в CI:
  ```bash
  ./gradlew testStableDebugUnitTest testBetaDebugUnitTest lintStableDebug lintBetaDebug detekt
  ```
- Если CI падает на 429 Maven Central — `.github/scripts/gradlew-retry.sh` (3 попытки, пауза 25 с).

### Фактическое покрытие (на момент актуализации)

**Unit (`app/src/test/...`):**
- `ShiftCalculatorTest` — категории цикла, override вместо цикла, кастомное время,
  сортировка слотов по `sortOrder`, roundtrip UTC-миллисекунд;
- `CurrentShiftResolverTest` — ночная смена через полночь, промежуток между сменами,
  мультислот дня;
- `DayCopyHelperTest` — копирование нескольких слотов, материализация плана цикла,
  диапазоны дат и лимит;
- `StatsCalculatorTest` — ночные (интервал и `isFullNightShift`), переработка только
  для `PART_TIME`, `HOURLY`/`FIXED_PER_SHIFT`/`SALARY`, `isSalaryDerived`,
  `MONTHLY_FIXED` со снятой сменой, `breakMinutes`, два слота в одном дне;
- `StatsPlanFactTest` — `PlanFactCalculator` через `StatsCalculator.calculatePlanFact`
  (fallback «факт = план», сессии таймера, снимок `plannedMinutes`);
- `StatsPeriodsTest` — все типы периодов (`WEEK`, `HALF_MONTH_1`, `HALF_MONTH_2`,
  `MONTH`, `YEAR`, `CUSTOM`), сдвиг и нормализация диапазонов;
- `ForecastCalculatorTest`, `SessionCalculatorTest` (математика таймера и перерыв),
  `ActiveProfileHelperTest`, `DurationFormatterTest`;
- `IcsExporterTest` — день/ночь/override/два слота (уникальные UID);
- `ProfileQrCodecTest` — компактный payload, `sortOrder`/`breakMinutes`,
  обратная совместимость старых форматов, отказ при слишком большом профиле;
- `FullBackupCodecTest` — формат полного бэкапа: сериализация/разбор `sessionHistory`,
  чтение старого файла без этого поля, отказ на битом JSON, валидация версии (строго 1),
  непустой список профилей, id/externalId без дублей, ссылки истории на профили бэкапа,
  глобальная уникальность `session_history.id`;
- UI/виджет-логика: `MonthCellsKeyTest`, `MonthLegendTest`, `ShiftInfoTextTest`,
  `WeekCalendarTest`, `SchedulePresetTest`, `WidgetHoursTest`, `WidgetFreshnessTest`.

**Instrumented (`app/src/androidTest/...`):**
- `MigrationTest` — пошаговые проверки миграций 1→2 … 10→11 (`runMigrationsAndValidate`);
- `ProfileTransferBackupTest` — полный бэкап БД на in-memory Room: круговая сохранность
  (профиль, settings, pattern, типы смен, слоты, заметки, напоминания, `session_history`),
  один и несколько профилей, несколько сессий в один день, паузы/перерывы, `entryId = null`,
  исторические ссылки на удалённые слот/тип, старый бэкап v1 без `sessionHistory`,
  пустая история, отсутствие `active_session` после импорта;
- `ProfileTransferBackupSafetyTest` — битый JSON (старые данные целы), откат транзакции
  при ошибке вставки (UNIQUE), публичный импорт: активная сессия и её уведомление
  снимаются только при успехе;
- `BackupTestFixtures` — общие фикстуры для тестов полного бэкапа;
- `AppDatabaseTest`, `FlowTest`, `UiSmokeTest`.

**Пробелы покрытия (не считать покрытым):**
- **Профильный экспорт/импорт без тестов**: полный бэкап БД покрыт
  (`FullBackupCodecTest`, `ProfileTransferBackupTest`, `ProfileTransferBackupSafetyTest`),
  а `exportJson`, `importProfile` (режимы `UPDATE` / `ADD_AS_NEW`), `findConflict`
  и QR-экспорт `exportQrPayload` тестами не проверяются;
- `TimeTrackRepository` целиком не покрыт: тестами покрыта только его чистая часть
  `SessionCalculator` (работа с Room, слотами и `session_history` — без тестов);
- экспортёры PDF (`MonthPdfExporter`, `YearPdfExporter`) и `BackupManager` тестами
  не покрыты.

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
- **Финансовая логика:** изменение `StatsCalculator` / `PlanFactCalculator` / `ForecastCalculator`
  или правил `PayMode`/`PayMethod`/`isSalaryDerived` требует тестов на все существующие
  типы периодов `StatsPeriodType`: недельный, половины месяца (1–15 и 16–конец), месячный,
  годовой и произвольный (`CUSTOM`, в том числе полугодовой — отдельного типа периода
  в коде нет, он проверяется через `CUSTOM`).
- Учитывай detekt (`app/detekt.yml`, baseline `app/detekt-baseline.xml`).
- После изменений: `./gradlew assembleBetaDebug`.
- Не коммить `*.new`, `*.hprof`, `*.apk`, `*.aab`, `/.artifacts/` (см. `.gitignore`).
- Не добавлять Google-only фичи без fallback (ML Kit, Geofencing, Wear).
- Не добавлять биллинг, аккаунты, обязательный интернет.
- Не переписывать календарь/статистику «с нуля» и не менять DI/навигацию без запроса.

---

## 7. Как трогать ключевые зоны

### Календарь и день (мультислоты реализованы)
- UI: `CalendarScreen`, `DayBottomSheet`, `DaySlotEditor`, `DayEntryStore`, `DaySelectionBar`,
  `DayCellView`, `CalendarComponents`, `MonthLegend`, `ShiftTimerCard`, `WeekCalendarContent`,
  `CopyDayDialog`
- Логика: `CalendarViewModel`, `ShiftCalculator.getDayPlan`, `CurrentShiftResolver`, `DayCopyHelper`
- В один день может быть **0..N слотов**; каждый слот — отдельная запись `day_entries`
- Порядок слотов задаёт `sortOrder` (при равенстве — `id`); новый слот получает
  `sortOrder = max + 1` (`DayEntryStore`, `TimeTrackRepository`)
- Каждый слот привязан к типу смены (`day_entries.shiftTypeId`, FK CASCADE)
- **Индекс `index_day_entries_profileId_dateUtc` не уникальный**: уникального ограничения на дату нет
- Календарь, статистика, ICS, PDF, виджет и `PlanFactCalculator` обязаны учитывать **все** слоты дня
- Нельзя возвращать уникальное ограничение на дату без отдельного архитектурного решения и миграции
- Любая запись `day_entries` на дату полностью заменяет план из цикла (цикл не добавляется)
- Даты раньше `shift_patterns.startDateUtc` — пустые (OFF)
- Принцип сохраняется: UI не дублирует расчёты рабочих часов и оплаты

### Статистика и деньги
- UI: `StatsScreen` (+ `StatsPlanFactCard`, `StatsPeriodControls`)
- Логика: `StatsViewModel`, `StatsCalculator`, `ForecastCalculator`, `PlanFactCalculator`,
  `StatsPeriods` (периоды: неделя, 1–15, 16–конец, месяц, год, произвольный)
- Оплата: `FinanceSettingsScreen`, `MonthlySalaryEditor`, `ShiftTypeEditorDialog`,
  `FinanceShared`, `ProfileSettingsEntity`

### Типы смен и цикл
- `ShiftTypeEntity` / `ShiftTypesScreen` / `ShiftTypeEditorDialog`
- Пресеты: `SchedulePreset` в `OnboardingViewModel` + `ScheduleSettingsContent`
- Начало графика: `ScheduleStartSection` / `CycleStartPicker` (`startDateUtc`)
- Сиды: `SeedRepository`
- `ShiftTypeEditorDialog` НЕ меняет `payMethod` (редактируются имя, цвет, время, сумма,
  `isSalaryDerived`, `isFullNightShift`, будильник, `defaultBreakMinutes`)

### Будильники
- `AlarmScheduler` (exact + setAlarmClock), `NotificationHelper`
- Каналы Android неизменяемы после создания → новые настройки звука = новый channel id

### Виджеты
- `ShiftWidget`, `WidgetDataLoader`, `WidgetCache`, `WidgetScheduler`
- Quick actions — Glance ActionCallback + Worker
- Таймер из виджета: `SessionQuickActionCallback` → `WidgetSessionWorker` → `TimeTrackRepository`
- Виджет показывает часы дня/недели (`dayPlanHours`/`weekHours`) и считает все слоты

### Экспорт
- PDF: `MonthPdfExporter`, `YearPdfExporter`, `PdfSharer`
- ICS: `IcsExporter` (сейчас — за месяц, по всем рабочим слотам)
- Профиль: `ProfileTransfer`, `ProfileQrCodec`, `ProfileQrMapping`, `SyncManager`
- Профильный экспорт: `overrides` переносятся как слоты с `sortOrder`; заметки и
  напоминания не переносятся; `salaryShiftTypeIds` переносятся как `salaryShiftCategories`

### Резервное копирование (`core/backup/`) — не часть `core/export/`
- `BackupManager` (настройки в DataStore, файл через MediaStore в `Download/SmenaDay/Backups`)
- `BackupWorker` + WorkManager (периодическая задача раз в 7 дней / разовый запуск)
- Полный бэкап БД: `ProfileTransfer.exportFullDatabaseBackup()` /
  `importFullDatabaseBackup()` — `FullBackupDto` версии 1 (профили, settings, pattern,
  shiftTypes, overrides, notes, reminders, `sessionHistory`); `active_session` в бэкап
  не входит — это временное состояние таймера
- Формат и валидация — `FullBackupCodec`, запись в БД — `FullBackupRestore`,
  мапперы entity → DTO — `FullBackupMappers`
- Импорт: `FullBackupCodec.decode` → `FullBackupCodec.validate` **до удаления данных**
  (версия строго 1, непустой список профилей, id/externalId без дублей, ссылки
  `sessionHistory` на профили бэкапа, уникальность `session_history.id`) →
  `delete + insert` с сохранением ID в одной транзакции (`withTransaction`), ошибка
  откатывает всё (старая БД цела)
- После успеха — `syncAfterRestore`: отмена уведомления сессии и clock-out, нормализация
  `activeProfileId`/`overlayProfileId`, будильники, напоминания, виджет (каждый шаг
  изолирован, сбой одного не мешает остальным)
- `sessionHistory` — optional-поле с default: старые файлы без него читаются как пустая
  история; `shift_patterns.id` при восстановлении новый, а `session_history.shiftTypeId`
  и `entryId` — исторические ссылки без FK, восстанавливаются как есть

---

## 8. Таймер смены

Компоненты (реальная реализация):
- `core/timer/TimeTrackRepository` — `start()`, `pause()`, `resume()`, `stop()`, `restore()`,
  `observeActiveSession()`
- `active_session` — одна строка (singleton `id = 1`), поля: `profileId`, `shiftTypeId`,
  `entryId`, `dateUtc`, `startedAt`, `pausedAt`, `pausedTotalMs`, `plannedEndAt`
- `session_history` — история завершённых сессий: `plannedMinutes` (план до перезаписи
  слота), `workedMinutes` (факт с учётом пауз/перерыва), `breakMinutes`, `entryId`, `shiftTypeId`
- `SessionCalculator` — чистая математика (`elapsedMs`, `toMinutes`, `resolveBreakMinutes`)
- Уведомления и напоминания: `SessionNotifier`, `SessionActionReceiver`, `ClockOutReminder`,
  `ClockOutReminderReceiver`; восстановление после перезапуска — `MainActivity` → `restore()`;
  виджет — `SessionQuickActionCallback` → `WidgetSessionWorker`

Поведение:
- `start()` берёт активный профиль (`activeProfileFlow`), строит слоты через `getDayPlan`
  за вчера/сегодня и выбирает: идущий сейчас слот → ближайший будущий сегодня → последний
  рабочий слот сегодня. Сессия сохраняет `profileId`, `shiftTypeId`, `entryId`, `dateUtc`
  и `plannedEndAt`; старт невозможен, если строка `active_session` уже есть или на сегодня
  нет рабочего слота с известным типом
- `pause()`/`resume()` накапливают `pausedTotalMs`, напоминание clock-out снимается/ставится заново
- `stop()`:
  - фиксирует плановую длительность слота (`plannedMinutes` через `getDayPlan` по `entryId`
    либо по типу/первому рабочему слоту) **до** перезаписи;
  - пишет фактические `customStartTime`/`customEndTime` и `breakMinutes` в **один** слот
    `day_entries`: по `entryId`, если он задан, иначе добавляет новый слот в конец дня
    (`sortOrder = max + 1`); остальные слоты дня не трогает;
  - перерыв: фактические паузы (> 0 минут) заменяют перерыв слота; если пауз не было —
    остаётся ранее заданный перерыв, иначе берётся `defaultBreakMinutes` типа смены;
  - вставляет строку в `session_history` (`plannedMinutes` — план, `workedMinutes` — факт);
  - удаляет `active_session`, снимает уведомление/напоминание, пересчитывает будильник,
    напоминания и виджет
- Связь с планом/фактом: `StatsViewModel` читает `sessionHistoryDao().getForPeriod(...)` →
  `CompletedSession` → `StatsCalculator.calculatePlanFact(...)` → `PlanFactCalculator`:
  план — по `getDayPlan` с зафиксированным `plannedMinutes` из сессии, факт — сумма
  `workedMinutes` сессий; для дней без сессий факт равен плану (fallback для старых данных)

### Известные технические ограничения таймера (требуют исправления, не считать решёнными)
1. `active_session` — **одна глобальная запись** (`id = 1`) на всё приложение, а не отдельная
   сессия на профиль/слот.
2. При переключении профиля возможны несогласованные состояния: сессия остаётся за прежним
   `profileId`; `start()` глобально блокируется, пока строка существует; виджет проверяет
   `activeSessionDao().get() != null` без фильтра по профилю; `stop()` запишет результат
   в слот профиля сессии, а не текущего активного.
3. `stop()` изменяет данные существующего слота (`day_entries`): перезаписывает
   `customStartTime`, `customEndTime`, `breakMinutes` — то есть план слота.
4. Повторный запуск в тот же день может использовать прежний `entryId`: после `stop()`
   слот остаётся в `day_entries`, следующий `start()` находит его снова и `stop()` снова
   перезаписывает тот же слот.
5. `session_history` **включена** в полный бэкап (`FullBackupDto.sessionHistory`)
   и восстанавливается в той же транзакции с теми же ID. `active_session` по-прежнему
   **не восстанавливается**: импорт её очищает, а уведомление сессии и напоминание
   clock-out отменяются.
6. Удаление профиля и восстановление данных требуют отдельной проверки уведомлений и
   активных сессий: `deleteProfile()` вызывает `onProfileDeleted` + `profileDao().delete` +
   `refreshSchedulers()`, но не отменяет `SessionNotifier`/`ClockOutReminder`; строка
   `active_session` удаляется только каскадом FK.

---

## 9. Оплата и оклад

Существующие механизмы:
- `PayMethod` (у типа смены): `HOURLY` (часы × `payAmount`), `FIXED_PER_SHIFT` (`payAmount`
  за смену), `SALARY` (`payAmount` начисляется один раз за период), `NONE` (0)
- `PayMode` (в `profile_settings`): `BY_SHIFT` — оплата по ставкам типов смен;
  `MONTHLY_FIXED` — фиксированный месячный оклад (`monthlySalary` > 0)
- `salaryShiftTypeIds` — список ID типов смен (CSV) для оклада; парсится
  `StatsCalculator.salaryTypeIdSet()`
- `isSalaryDerived` (у типа смены) — цена смены = `monthlySalary` / плановое число
  «основных» смен месяца (`mainShiftTypeIds`: типы из оклада, иначе `DAY` + `NIGHT`;
  счёт по паттерну без overrides, кэш по месяцу)
- `nightBonusType` (`NONE` / `PERCENT` / `PER_HOUR`) + `nightBonusValue`: `PERCENT` —
  % от оплаты смены, `PER_HOUR` — ставка × ночные часы; ночные часы — либо все часы при
  `isFullNightShift`, либо пересечение с ночным интервалом (`nightIntervalStart`/
  `nightIntervalEnd`, по умолчанию 22:00–06:00)
- Приоритет оплаты слота: окладной тип (в `MONTHLY_FIXED` и в `salaryShiftTypeIds`) →
  `customPayAmount` слота → `isSalaryDerived` → `PayMethod`
- Нерабочий день с `isPaid = true` добавляет `payAmount` (или `customPayAmount` слота)
- Переработка — только ручные смены `PART_TIME` поверх цикла; в `MONTHLY_FIXED`
  ночные и переработка не начисляются (`overtimePay = 0`)
- НДФЛ: `grossPay * taxPercent / 100` (по умолчанию 13%)

### Известные риски оплаты (текущее поведение, требуют исправления)
1. `PayMethod.SALARY` недоступен из текущего UI: `ShiftTypeEditorDialog` не редактирует
   `payMethod`. Значение может присутствовать в старых данных и импортированных файлах.
2. `MONTHLY_FIXED` зависит от выбранного периода статистики: плановое и фактическое число
   окладных смен считаются в рамках `StatsPeriod`, поэтому на неделе/половине месяца/годе
   цена смены и выплата считаются иначе, чем за месяц (неделя может дать «оклад /
   число смен недели»).
3. `isSalaryDerived` и `MONTHLY_FIXED` могут применяться одновременно: тип вне
   `salaryShiftTypeIds` с `isSalaryDerived` получает оплату по `derivedShiftCostFor(date)`
   дополнительно к окладной части.
4. Возможен двойной учёт зарплаты: при `isSalaryDerived` + `PayMethod.SALARY` тип получает
   и расчётную цену от оклада, и однократный `payAmount` (`salaryAdded`).
5. Пустой `salaryShiftTypeIds` даёт нулевую окладную часть: `countFixedShifts` возвращает 0,
   `fixedShiftCost = 0`, выплата по окладу = 0 (для `isSalaryDerived` есть fallback на `DAY`+`NIGHT`).
6. Годовой экран, гистограмма и PDF могут показывать разные суммы для `PayMethod.SALARY`:
   годовой экран считает `StatsCalculator` за год (один `payAmount`), а гистограмма и
   годовой PDF — 12 месячных расчётов (12 × `payAmount`).

Правило: расчёты не менять без отдельной задачи; любое изменение финансовой логики —
только с тестами на все типы периодов (см. раздел 6).

---

## 10. Roadmap (не делать всё сразу)

Одна задача за раз. Сначала план (файлы + шаги), потом код — особенно если ломается схема БД.

**Уже реализовано (не переделывать без причины, сохранять обратную совместимость):**
мультипрофильность (экран профилей, `activeProfileId`), перерывы (`breakMinutes`),
таймер смены, несколько смен в день (мультислоты), планирование (пресеты, копирование дня,
недельный вид), финансовые периоды (`WEEK`/`HALF_MONTH_1`/`HALF_MONTH_2`/`MONTH`/`YEAR`/`CUSTOM`),
базовый план/факт.

**Открытые задачи (в коде отсутствуют):**

| Приоритет | Тема | Суть |
|---|---|---|
| P0 | Технический долг таймера | исправить ограничения из раздела 8 (сессия на профиль/слот, переключение профиля, `session_history` в бэкапе, удаление профиля) |
| P0 | Технический долг оклада | риски из раздела 9 (`MONTHLY_FIXED` от периода, двойной учёт, `SALARY` в UI, пустой `salaryShiftTypeIds`, расхождения годовых сумм) |
| P1 | Коэффициенты | коэффициенты оплаты/времени — в коде отсутствуют |
| P2 | Отчёты | CSV, ICS за период, шаринг текстом |
| P2 | Приватность | PIN/биометрия, скрыть суммы, несколько alarm offsets (сейчас один `alarmMinutesBefore` + `manualAlarmTime` слота) |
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

## 11. Отчётность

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
| Slot | Один рабочий/нерабочий слот внутри дня; в день может быть 0..N слотов |
| `day_entries` | Таблица слотов дня (`sortOrder`, `shiftTypeId`, кастомное время, перерыв, своя оплата); не имеет уникального индекса `profileId + dateUtc` |
| `sortOrder` | Порядок слота внутри дня; при равенстве сортировка по `id`, новый слот = `max + 1` |
| Override / entry | Ручная запись слота в `day_entries` (заменяет план из цикла на эту дату) |
| EffectiveDay | Модель данных одного слота (`date`, `category`, `shiftTypeId`, время, перерыв, `entryId`, `sortOrder`) — не калькулятор |
| DayPlan | Модель плана дня: `entries` (слоты), `workingEntries`, `primary` |
| `startDateUtc` | Дата начала графика в `shift_patterns` (UTC millis; 0 — без ограничения); даты раньше неё — пустые (OFF) |
| PART_TIME | Подработка (единственный источник overtime в статистике) |
| isFullNightShift | Вся смена считается ночной |
| `isSalaryDerived` | Цена смены = оклад / плановое число основных смен месяца |
| `PayMode.MONTHLY_FIXED` | Фиксированный месячный оклад: `monthlySalary`, окладные типы — `salaryShiftTypeIds`; выплата = факт. смены × плановая цена |
| `PayMethod.SALARY` | Метод оплаты типа смены: `payAmount` начисляется один раз за период; из UI не выбирается |
| `active_session` | Таблица активной сессии таймера; одна глобальная строка (`id = 1`) |
| `session_history` | История завершённых сессий таймера (план/факт, перерыв); входит в полный бэкап (`sessionHistory`) |
| Overlay profile | Второй профиль поверх календаря (не активный для stats/alarm) |
