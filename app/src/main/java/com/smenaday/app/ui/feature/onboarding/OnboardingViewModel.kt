package com.smenaday.app.ui.feature.onboarding

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smenaday.app.R
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.SeedRepository
import com.smenaday.app.core.datastore.AppLanguage
import com.smenaday.app.core.datastore.LocaleReloader
import com.smenaday.app.core.datastore.ThemeMode
import com.smenaday.app.core.datastore.UiSettings
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.model.ShiftCategory
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class SchedulePreset(val cycle: List<ShiftCategory>) {
    ONE_ON_THREE_OFF(listOf(
        ShiftCategory.DAY,
        ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF
    )),
    TWO_ON_TWO_OFF(listOf(ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.OFF, ShiftCategory.OFF)),
    DAY_NIGHT_TWO_OFF(listOf(
        ShiftCategory.DAY, ShiftCategory.NIGHT, ShiftCategory.OFF, ShiftCategory.OFF
    )),
    THREE_ON_THREE_OFF(listOf(
        ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY,
        ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF
    )),
    FIVE_ON_TWO_OFF(listOf(
        ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY,
        ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.OFF, ShiftCategory.OFF
    )),
    CUSTOM(emptyList())
}

data class OnboardingUiState(
    val profileName: String = "",
    val preset: SchedulePreset = SchedulePreset.TWO_ON_TWO_OFF,
    val customCycle: List<ShiftCategory> = listOf(ShiftCategory.DAY, ShiftCategory.OFF),
    val cycleStartIndex: Int = 0,
    /** Дата начала графика (UTC millis). -1 — не выбрана (по умолчанию «сегодня»). */
    val startDateUtc: Long = -1,
    val isSaving: Boolean = false
) {
    val effectiveCycle: List<ShiftCategory>
        get() = if (preset == SchedulePreset.CUSTOM) customCycle else preset.cycle
}

class OnboardingViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val seedRepository = SeedRepository(db)
    private val uiSettingsRepository = UiSettingsRepository(application)

    /** Настройки UI (тема/язык) — для селекторов на слайде приветствия. */
    val uiSettings: StateFlow<UiSettings> = uiSettingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiSettings())

    /** null — ещё загружается, true — профиль есть, false — нужен онбординг. */
    val hasProfile: StateFlow<Boolean?> = db.profileDao().getAll()
        .map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState

    fun setProfileName(name: String) {
        _uiState.value = _uiState.value.copy(profileName = name)
    }

    fun selectPreset(preset: SchedulePreset) {
        _uiState.value = _uiState.value.copy(preset = preset)
    }

    fun setCustomCycle(cycle: List<ShiftCategory>) {
        _uiState.value = _uiState.value.copy(customCycle = cycle)
    }

    /** Выбор дня цикла, который является «сегодня» (0-based). */
    fun setCycleStartIndex(index: Int) {
        _uiState.value = _uiState.value.copy(cycleStartIndex = index)
    }

    /** Дата начала графика (UTC millis, уже resolved). */
    fun setStartDate(utcMillis: Long) {
        _uiState.value = _uiState.value.copy(startDateUtc = utcMillis)
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { uiSettingsRepository.setThemeMode(mode) }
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

    fun finish() {
        val state = _uiState.value
        if (state.isSaving || state.effectiveCycle.isEmpty()) return
        viewModelScope.launch {
            _uiState.value = state.copy(isSaving = true)
            val cycle = state.effectiveCycle
            val index = state.cycleStartIndex.coerceIn(0, cycle.size - 1)
            val startDate = if (state.startDateUtc > 0) {
                state.startDateUtc
            } else {
                com.smenaday.app.core.domain.DateTimeConverters
                    .localDateToUtcMillis(java.time.LocalDate.now())
            }
            seedRepository.seed(state.profileName, cycle, index, startDate)
        }
    }
}
