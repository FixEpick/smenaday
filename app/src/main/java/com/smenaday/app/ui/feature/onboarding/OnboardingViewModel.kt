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

/**
 * Шаблоны циклов для онбординга и настроек графика.
 *
 * [cycle] — последовательность категорий дней, начиная с первого дня цикла;
 * длина цикла = `cycle.size` (проверяется в `SchedulePresetTest`).
 * Пресеты используют только DAY/NIGHT/OFF: время смены (в т.ч. 24ч для «суток»)
 * задаётся в типах смен, а не в шаблоне.
 */
enum class SchedulePreset(val cycle: List<ShiftCategory>) {
    /**
     * Сутки через трое (1/3): 24ч смена + 3 выходных. Цикл 4 дня.
     * Для 24ч пользователь выставляет время в типе смены «День».
     */
    ONE_ON_THREE_OFF(listOf(
        ShiftCategory.DAY,
        ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF
    )),

    /** 2 через 2: 2 дня + 2 выходных. Цикл 4 дня. */
    TWO_ON_TWO_OFF(listOf(ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.OFF, ShiftCategory.OFF)),

    /** День, ночь, 2 выходных. Цикл 4 дня. */
    DAY_NIGHT_TWO_OFF(listOf(
        ShiftCategory.DAY, ShiftCategory.NIGHT, ShiftCategory.OFF, ShiftCategory.OFF
    )),

    /** 3 через 3: 3 дня + 3 выходных. Цикл 6 дней. */
    THREE_ON_THREE_OFF(listOf(
        ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY,
        ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF
    )),

    /** 5 через 2: 5 дней + 2 выходных. Цикл 7 дней. */
    FIVE_ON_TWO_OFF(listOf(
        ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY,
        ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.OFF, ShiftCategory.OFF
    )),

    /** 6 через 1: 6 дней + 1 выходной. Цикл 7 дней. */
    SIX_ON_ONE_OFF(listOf(
        ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY,
        ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.OFF
    )),

    /**
     * 2-2-3 (типичный 12ч-цикл): 2 дня, 2 ночи, 3 выходных.
     * Цикл 7 дней (длина = 2 + 2 + 3).
     */
    TWO_TWO_THREE_OFF(listOf(
        ShiftCategory.DAY, ShiftCategory.DAY,
        ShiftCategory.NIGHT, ShiftCategory.NIGHT,
        ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF
    )),

    /**
     * Pitman-подобный (2-2-4): 2 дня, 2 ночи, 4 выходных.
     * Цикл 8 дней.
     */
    PITMAN_TWO_TWO_FOUR(listOf(
        ShiftCategory.DAY, ShiftCategory.DAY,
        ShiftCategory.NIGHT, ShiftCategory.NIGHT,
        ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF
    )),

    /**
     * DuPont-подобный упрощённый 28-дневный ротационный график:
     * 4 ночи → 3 вых → 3 дня → 1 вых → 3 дня → 3 вых → 4 ночи → 7 вых.
     * Итого 28 дней: 14 смен (8 ночных + 6 дневных) и 14 выходных.
     * Упрощение: время смен берётся из типов смен «Ночь»/«День».
     */
    DUPONT_28(listOf(
        ShiftCategory.NIGHT, ShiftCategory.NIGHT, ShiftCategory.NIGHT, ShiftCategory.NIGHT,
        ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF,
        ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY,
        ShiftCategory.OFF,
        ShiftCategory.DAY, ShiftCategory.DAY, ShiftCategory.DAY,
        ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF,
        ShiftCategory.NIGHT, ShiftCategory.NIGHT, ShiftCategory.NIGHT, ShiftCategory.NIGHT,
        ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF,
        ShiftCategory.OFF, ShiftCategory.OFF, ShiftCategory.OFF
    )),

    /** Свой цикл — редактируется в конструкторе цикла, [cycle] пуст. */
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
