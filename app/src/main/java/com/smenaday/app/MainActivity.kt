package com.smenaday.app

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.core.alarm.NotificationHelper
import com.smenaday.app.core.datastore.AppLanguage
import com.smenaday.app.core.datastore.LanguageMirror
import com.smenaday.app.core.datastore.LocaleReloader
import com.smenaday.app.core.datastore.ThemeMode
import com.smenaday.app.core.datastore.UiSettings
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.datastore.createAppLanguageController
import com.smenaday.app.core.reminder.ReminderScheduler
import com.smenaday.app.core.timer.TimeTrackRepository
import com.smenaday.app.ui.navigation.MainScreen
import com.smenaday.app.core.updater.UpdateChecker
import com.smenaday.app.widget.WidgetScheduler
import com.smenaday.app.ui.theme.SmenadayTheme
import com.smenaday.app.ui.util.clearFocusOnTap
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val uiSettingsRepository by lazy { UiSettingsRepository(applicationContext) }

    private val languageController by lazy {
        createAppLanguageController(applicationContext, uiSettingsRepository)
    }

    /** Язык, с которым была создана Activity (для асинхронной сверки после старта). */
    private var startupLanguage: AppLanguage = AppLanguage.SYSTEM
    private var languageReconciled = false

    /** Дата из deep link виджета (extra OPEN_DATE), ждёт передачи в UI. */
    private var pendingOpenDate by mutableStateOf<LocalDate?>(null)

    /** Запрос на переключение вкладки из ярлыка: (target, nonce) — nonce для повторных нажатий. */
    private var pendingShortcut by mutableStateOf<Pair<String, Int>?>(null)
    private var shortcutNonce = 0

    private fun handleShortcutIntent(intent: android.content.Intent?) {
        intent?.getStringExtra("SHORTCUT_TARGET")?.let { target ->
            pendingShortcut = target to ++shortcutNonce
        }
    }

    private fun handleOpenDateIntent(intent: android.content.Intent?) {
        intent?.getStringExtra("OPEN_DATE")?.let { raw ->
            runCatching { LocalDate.parse(raw) }.getOrNull()?.let {
                pendingOpenDate = it
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        // Локаль применяем до создания ресурсов по синхронному загрузочному зеркалу.
        // DataStore и корутины здесь не используются.
        val language = LanguageMirror(newBase).read()
        startupLanguage = language
        val locale = when (language) {
            AppLanguage.RU -> Locale("ru")
            AppLanguage.EN -> Locale("en")
            AppLanguage.SYSTEM -> null
        }
        if (locale != null) {
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(locale)
            super.attachBaseContext(newBase.createConfigurationContext(config))
        } else {
            super.attachBaseContext(newBase)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LocaleReloader.onLanguageChanged = { recreate() }
        handleOpenDateIntent(intent)
        handleShortcutIntent(intent)
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)
        // Пересчёт будильника и напоминаний при каждом запуске приложения.
        lifecycleScope.launch {
            AlarmScheduler.scheduleNextAlarm(this@MainActivity)
            ReminderScheduler.scheduleAll(this@MainActivity)
            // Активная смена таймера: возвращаем уведомление и напоминание clock-out
            TimeTrackRepository(this@MainActivity).restore()
            WidgetScheduler.ensurePeriodic(this@MainActivity)
            WidgetScheduler.scheduleNow(this@MainActivity)
            WidgetScheduler.scheduleDailyRefresh(this@MainActivity)
            UpdateChecker.check(this@MainActivity)
        }
        setContent {
            val settings by uiSettingsRepository.settings.collectAsState(initial = UiSettings())
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            SmenadayTheme(darkTheme = darkTheme, dynamicColor = settings.dynamicColor) {
                // Статус-бар/навигация: светлые иконки в тёмной теме, тёмные — в светлой.
                // enableEdgeToEdge() определяет тему по системе, поэтому переопределяем
                // явно при смене themeMode приложения.
                val view = LocalView.current
                val window = (view.context as Activity).window
                SideEffect {
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !darkTheme
                        isAppearanceLightNavigationBars = !darkTheme
                    }
                }
                // Глобальное скрытие клавиатуры: тап вне поля ввода по всему
                // приложению снимает фокус. Диалоги и шторки живут в отдельных
                // окнах — там обработчик вешается локально (Modifier.clearFocusOnTap).
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clearFocusOnTap()
                ) {
                    MainScreen(
                        openDate = pendingOpenDate,
                        shortcutTarget = pendingShortcut
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!languageReconciled) {
            languageReconciled = true
            // Асинхронная сверка: DataStore — источник истины, зеркало только
            // восстанавливается по нему. В штатном сценарии языки совпадают.
            lifecycleScope.launch {
                languageController.reconcile(startupLanguage)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleOpenDateIntent(intent)
        handleShortcutIntent(intent)
    }
}