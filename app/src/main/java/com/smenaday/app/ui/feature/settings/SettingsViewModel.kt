package com.smenaday.app.ui.feature.settings

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smenaday.app.BuildConfig
import com.smenaday.app.core.datastore.AppLanguage
import com.smenaday.app.core.datastore.LocaleReloader
import com.smenaday.app.core.datastore.ThemeMode
import com.smenaday.app.core.datastore.UiSettings
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val isLoading: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val profileName: String = "",
    val currencySymbol: String = "₽",
    val taxPercent: String = "13",
    val versionName: String = BuildConfig.VERSION_NAME,
    val shiftTypes: List<ShiftTypeEntity> = emptyList()
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val uiSettingsRepository = UiSettingsRepository(application)

    private val profileFlow = db.profileDao().getAll().map { it.firstOrNull() }

    private val settingsFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(null)
        else db.profileSettingsDao().getByProfileId(p.id)
    }

    private val shiftTypesFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(emptyList())
        else db.shiftTypeDao().getShiftTypes(p.id)
    }

    private val uiSettingsFlow = uiSettingsRepository.settings

    val uiState: StateFlow<SettingsUiState> = combine(
        uiSettingsFlow, profileFlow, settingsFlow, shiftTypesFlow
    ) { ui, profile, settings, types ->
        SettingsUiState(
            isLoading = false,
            themeMode = ui.themeMode,
            dynamicColor = ui.dynamicColor,
            language = ui.language,
            profileName = profile?.name ?: "",
            currencySymbol = settings?.currencySymbol ?: "₽",
            taxPercent = settings?.taxPercent?.toInt()?.toString() ?: "13",
            versionName = BuildConfig.VERSION_NAME,
            shiftTypes = types
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { uiSettingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { uiSettingsRepository.setDynamicColor(enabled) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            uiSettingsRepository.setLanguage(language)
            val locales = when (language) {
                AppLanguage.SYSTEM -> LocaleListCompat.getEmptyLocaleList()
                AppLanguage.RU -> LocaleListCompat.forLanguageTags("ru")
                AppLanguage.EN -> LocaleListCompat.forLanguageTags("en")
            }
            AppCompatDelegate.setApplicationLocales(locales)
            // Страховка: если система не пересоздала Activity — пересоздаём вручную.
            LocaleReloader.onLanguageChanged?.invoke()
        }
    }

    fun updateProfileName(name: String) {
        viewModelScope.launch {
            val profile = profileFlow.first() ?: return@launch
            if (name.isBlank()) return@launch
            db.profileDao().update(profile.copy(name = name.trim()))
        }
    }

    fun updateCurrencySymbol(symbol: String) {
        viewModelScope.launch {
            val profile = profileFlow.first() ?: return@launch
            val settings = settingsFlow.first() ?: return@launch
            db.profileSettingsDao().update(
                settings.copy(currencySymbol = symbol.ifBlank { "₽" })
            )
        }
    }

    fun updateTaxPercent(percent: String) {
        viewModelScope.launch {
            val profile = profileFlow.first() ?: return@launch
            val settings = settingsFlow.first() ?: return@launch
            val value = percent.toDoubleOrNull() ?: return@launch
            db.profileSettingsDao().update(settings.copy(taxPercent = value.coerceIn(0.0, 100.0)))
        }
    }

    fun updateShiftType(updated: ShiftTypeEntity) {
        viewModelScope.launch { db.shiftTypeDao().update(updated) }
    }
}
