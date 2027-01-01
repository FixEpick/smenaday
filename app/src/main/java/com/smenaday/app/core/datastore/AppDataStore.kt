package com.smenaday.app.core.datastore

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private const val TAG = "UiSettingsRepository"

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

class UiSettingsRepository(context: Context) : LanguageStore {

    private val dataStore = UiSettingsDataStore.get(context)

    val settings: Flow<UiSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                Log.w(TAG, "Не удалось прочитать настройки UI", exception)
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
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

    override val language: Flow<AppLanguage> = settings
        .map { it.language }
        .distinctUntilChanged()

    override suspend fun setLanguage(language: AppLanguage) {
        dataStore.edit { it[UiSettingsKeys.APP_LANGUAGE] = language.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        editOrLog { it[UiSettingsKeys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        editOrLog { it[UiSettingsKeys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setOverlayProfileId(profileId: Long?) {
        editOrLog {
            if (profileId == null) it.remove(UiSettingsKeys.OVERLAY_PROFILE_ID)
            else it[UiSettingsKeys.OVERLAY_PROFILE_ID] = profileId
        }
    }

    suspend fun setActiveProfileId(profileId: Long?) {
        editOrLog {
            if (profileId == null) it.remove(UiSettingsKeys.ACTIVE_PROFILE_ID)
            else it[UiSettingsKeys.ACTIVE_PROFILE_ID] = profileId
        }
    }

    suspend fun setViewMode(mode: CalendarViewMode) {
        editOrLog { it[UiSettingsKeys.VIEW_MODE] = mode.name }
    }

    private suspend fun editOrLog(transform: suspend (MutablePreferences) -> Unit) {
        try {
            dataStore.edit(transform)
        } catch (e: IOException) {
            Log.w(TAG, "Не удалось записать настройки UI", e)
        }
    }
}
