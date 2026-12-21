# Правила работы агента в проекте SmenaDay

## 1. Язык общения
- Всегда отвечай и общайся **только на русском языке**.
- Отчёты, комментарии в коде, сообщения коммитов — на русском (кроме технических терминов).
- Если пользователь пишет на русском — не переходи на английский.

## 2. Коммиты и пуш (делать самому)
Когда пользователь пишет «коммит», «закоммить», «пуш» или «релиз» — **не спрашивай разрешения**, а сразу:

1. Проверь `git status`.
2. Сформулируй осмысленное сообщение коммита по изменениям:
   - Формат: `Release vX.Y.Z: краткое описание` или `Fix: описание` / `Feat: описание`.
   - Если версия не менялась — используй `Fix:` / `Feat:` / `Refactor:`.
3. Выполни:
   ```bash
   git add .
   git commit -m "<сообщение>"
   git push origin main
   ```

Если пользователь написал «релиз» (или «релиз vX.Y.Z»):

1. Подними `APP_VERSION_NAME` и `APP_VERSION_CODE` в `gradle.properties` (код строго +1).
2. Обнови `CHANGELOG.md` (добавь секцию `## [X.Y.Z] — YYYY-MM-DD` с описанием изменений).
3. Закоммить изменения версии отдельным коммитом: `Release vX.Y.Z (versionCode N)`.
4. Создай тег и запушь его:
   ```bash
   git tag vX.Y.Z
   git push origin vX.Y.Z
   ```
   CI (`.github/workflows/release.yml`, триггер по тегам `v*`) сам соберёт APK и опубликует GitHub Release.
   `versionName` в CI берётся из тега (env `VERSION_NAME`), `versionCode` — всегда из `APP_VERSION_CODE`.

### Только stable-релизы на GitHub
- Тег и GitHub Release создаются **только для stable-версий** (без суффикса `-beta`).
- Бета-теги (`v1.9.3-beta.1` и т.п.) на GitHub **не публикуются**: `release.yml` игнорирует теги с `-`
  (`if: ${{ !contains(github.ref_name, '-') }}`), GitHub Release не создаётся.
- Бета для проверки собирается **локально**:
  ```bash
  ./gradlew assembleBetaRelease
  adb -s <device> install -r app/build/outputs/apk/beta/release/app-beta-release.apk
  ```
  Тег не создаётся, GitHub Release не появляется (пакет `com.smenaday.app.beta` ставится рядом со stable).
- Если в репозитории остался beta-тег/релиз — удали его:
  ```bash
  gh release delete <tag> --yes --cleanup-tag
  git push origin :refs/tags/<tag>
  ```

## 3. Тесты (обязательно)
Перед каждым коммитом запускай:

```bash
./gradlew testBetaDebugUnitTest
```

- Если тесты падают — не коммить, сначала исправь.
- Для новых фич добавляй unit-тесты (JUnit4) в `app/src/test/...`.
- Для критичных сценариев (БД, миграции, расчёты) добавляй instrumented-тесты в `app/src/androidTest/...`.
- Покрывай тестами отдельные блоки логики (`StatsCalculator`, `ShiftCalculator`, `CurrentShiftResolver`, `DurationFormatter`, экспорт/импорт), чтобы не ломались при изменениях.
- При изменении Room-сущностей — обязательно пиши `Migration` и проверяй его тестом.
- Флейворы проекта: `stable` и `beta` (задача вида `testStableDebugUnitTest` / `testBetaDebugUnitTest`).
- Перед пушем полезно прогнать то же, что в CI: `./gradlew testStableDebugUnitTest testBetaDebugUnitTest lintStableDebug lintBetaDebug detekt`.

## 4. Размер файлов и декомпозиция
- Не создавай файлы больше ~500–600 строк. Если файл разрастается — выноси логику в отдельные файлы/компоненты.
- Один файл = одна ответственность (экран, компонент, утилита, ViewModel-часть).
- Большие Composable-экраны разбивай на приватные `@Composable`-функции в отдельных файлах или в том же файле, но с чётким разделением.
- ViewModel не должна превышать ~400–500 строк; выноси логику в use-case/хелперы.
- Если видишь, что файл уже 800+ строк — предложи рефакторинг и разбей его.

## 5. Качество кода
- Следуй текущему стилю проекта (Kotlin, Compose, Material 3, Room, KSP).
- Не используй `!!` без проверки, не глотай исключения (`try/catch` с логированием).
- Не хардкодь строки — только `stringResource` (RU + EN).
- Не ломай существующие миграции БД и формат экспорта (обратная совместимость).
- Учитывай detekt-правила проекта (`app/detekt.yml`, baseline `app/detekt-baseline.xml`): новые замечания блокируют сборку.
- После изменений проверяй сборку: `./gradlew assembleBetaDebug`.
- Не коммить `*.new`, `*.hprof`, `*.apk`, `*.aab`, `/.artifacts/` (уже перечислены в `.gitignore`).
- Если CI падает на 429 от Maven Central — используй `.github/scripts/gradlew-retry.sh`
  (3 попытки, пауза 25 с, зеркало `repo1.maven.org` подключено в `settings.gradle.kts`).
  Локально: `bash .github/scripts/gradlew-retry.sh <tasks>` или
  `./gradlew <tasks>` (в Windows — через Git Bash / WSL).

## 6. Отчётность
После выполнения задачи присылай краткий отчёт:

- Что сделано (список).
- Какие тесты запускал и результат.
- Какие файлы изменены/созданы.
- Если что-то не получилось — честно скажи, не выдавай желаемое за действительное.
