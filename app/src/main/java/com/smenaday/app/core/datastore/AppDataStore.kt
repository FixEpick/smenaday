package com.smenaday.app.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ui_settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AppLanguage { SYSTEM, RU, EN }

/** Режим отображения календаря: месяц или неделя. */
enum class CalendarViewMode { MONTH, WEEK }

data class UiSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM,
    /** id профиля-оверлея в календаре; null — наложение выключено. */
    val overlayProfileId: Long? = null,
    /** id активного профиля; null — берется первый существующий профиль. */
    val activeProfileId: Long? = null,
    /** Месяц или неделя в календаре. */
    val viewMode: CalendarViewMode = CalendarViewMode.MONTH
)

object UiSettingsKeys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val APP_LANGUAGE = stringPreferencesKey("app_language")
    val OVERLAY_PROFILE_ID = longPreferencesKey("overlay_profile_id")
    val ACTIVE_PROFILE_ID = longPreferencesKey("active_profile_id")
    val VIEW_MODE = stringPreferencesKey("calendar_view_mode")
}

class UiSettingsRepository(private val context: Context) {

    val settings: Flow<UiSettings> = context.dataStore.data.map { prefs ->
        UiSettings(
            themeMode = prefs[UiSettingsKeys.THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[UiSettingsKeys.DYNAMIC_COLOR] ?: false,
            language = prefs[UiSettingsKeys.APP_LANGUAGE]
                ?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.SYSTEM,
            overlayProfileId = prefs[UiSettingsKeys.OVERLAY_PROFILE_ID],
            activeProfileId = prefs[UiSettingsKeys.ACTIVE_PROFILE_ID],
            viewMode = prefs[UiSettingsKeys.VIEW_MODE]
                ?.let { runCatching { CalendarViewMode.valueOf(it) }.getOrNull() }
                ?: CalendarViewMode.MONTH
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[UiSettingsKeys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[UiSettingsKeys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[UiSettingsKeys.APP_LANGUAGE] = language.name }
    }

    suspend fun setOverlayProfileId(profileId: Long?) {
        context.dataStore.edit {
            if (profileId == null) it.remove(UiSettingsKeys.OVERLAY_PROFILE_ID)
            else it[UiSettingsKeys.OVERLAY_PROFILE_ID] = profileId
        }
    }

    suspend fun setActiveProfileId(profileId: Long?) {
        context.dataStore.edit {
            if (profileId == null) it.remove(UiSettingsKeys.ACTIVE_PROFILE_ID)
            else it[UiSettingsKeys.ACTIVE_PROFILE_ID] = profileId
        }
    }

    suspend fun setViewMode(mode: CalendarViewMode) {
        context.dataStore.edit { it[UiSettingsKeys.VIEW_MODE] = mode.name }
    }
}
