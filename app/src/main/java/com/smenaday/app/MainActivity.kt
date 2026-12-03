package com.smenaday.app

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.core.alarm.NotificationHelper
import com.smenaday.app.core.datastore.AppLanguage
import com.smenaday.app.core.datastore.LocaleReloader
import com.smenaday.app.core.datastore.ThemeMode
import com.smenaday.app.core.datastore.UiSettings
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.reminder.ReminderScheduler
import com.smenaday.app.ui.navigation.MainScreen
import com.smenaday.app.ui.theme.SmenadayTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val uiSettingsRepository by lazy { UiSettingsRepository(applicationContext) }

    override fun attachBaseContext(newBase: Context) {
        // Применяем сохранённую локаль до создания ресурсов (страховка на случай,
        // если setApplicationLocales не пересоздал Activity).
        // applicationContext Activity ещё null на этом этапе — берём из newBase.
        val repo = UiSettingsRepository(newBase.applicationContext ?: newBase)
        val language = runBlocking { repo.settings.first().language }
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
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)
        // Пересчёт будильника и напоминаний при каждом запуске приложения.
        lifecycleScope.launch {
            AlarmScheduler.scheduleNextAlarm(this@MainActivity)
            ReminderScheduler.scheduleAll(this@MainActivity)
        }
        setContent {
            val settings by uiSettingsRepository.settings.collectAsState(initial = UiSettings())
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            SmenadayTheme(darkTheme = darkTheme, dynamicColor = settings.dynamicColor) {
                MainScreen()
            }
        }
    }
}