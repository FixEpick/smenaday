package com.smenaday.app.ui.feature.stats

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.DayOverrideEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.ForecastCalculator
import com.smenaday.app.core.domain.StatsCalculator
import com.smenaday.app.core.domain.StatsPeriod
import com.smenaday.app.core.domain.StatsResult
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ProfileSettings
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

data class CategoryStats(
    val category: ShiftCategory,
    val shifts: Int,
    val hours: Double,
    val pay: Double
)

/** Столбик гистограммы: месяц, количество смен и доход на руки. */
data class MonthBar(
    val month: YearMonth,
    val shifts: Int,
    val netPay: Double
)

/** Режим отображения статистики: месяц или год. */
enum class StatsMode { MONTH, YEAR }

data class StatsUiState(
    val isLoading: Boolean = true,
    val mode: StatsMode = StatsMode.MONTH,
    val month: YearMonth? = null,
    val year: Int = 0,
    val currency: String = "₽",
    val netPay: Double = 0.0,
    val grossPay: Double = 0.0,
    val tax: Double = 0.0,
    val totalHours: Double = 0.0,
    val nightHours: Double = 0.0,
    val overtimeHours: Double = 0.0,
    val categories: List<CategoryStats> = emptyList(),
    val forecastHours: Double = 0.0,
    val forecastNetPay: Double = 0.0,
    val forecastMonth: java.time.Month? = null,
    val monthlyShifts: List<MonthBar> = emptyList()
)

class StatsViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)

    private val selectedMonth = MutableStateFlow(YearMonth.now())
    private val selectedMode = MutableStateFlow(StatsMode.MONTH)

    private val profileFlow = db.profileDao().getAll().map { it.firstOrNull() }

    private val settingsFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(null)
        else db.profileSettingsDao().getByProfileId(p.id)
    }

    private val patternFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(null)
        else db.shiftPatternDao().getByProfileId(p.id)
    }

    private val shiftTypesFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(emptyList())
        else db.shiftTypeDao().getShiftTypes(p.id)
    }

    private val overridesFlow = profileFlow.flatMapLatest { p ->
        if (p == null) flowOf(emptyList())
        else db.dayOverrideDao().getOverridesForMonth(p.id, 0L, Long.MAX_VALUE)
    }

    private data class StatsData(
        val profile: ProfileEntity?,
        val settings: ProfileSettingsEntity?,
        val pattern: ShiftPatternEntity?,
        val types: List<ShiftTypeEntity>,
        val overrides: List<DayOverrideEntity>
    )

    private val data = combine(
        profileFlow, settingsFlow, patternFlow, shiftTypesFlow, overridesFlow
    ) { p, s, pat, t, o -> StatsData(p, s, pat, t, o) }

    val uiState: StateFlow<StatsUiState> = combine(
        selectedMonth, selectedMode, data
    ) { month, mode, d ->
        buildUiState(month, mode, d.profile, d.settings, d.pattern, d.types, d.overrides)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatsUiState())

    fun setMode(mode: StatsMode) {
        selectedMode.value = mode
    }

    fun previousMonth() {
        if (selectedMode.value == StatsMode.YEAR) {
            selectedMonth.value = selectedMonth.value.minusYears(1)
        } else {
            selectedMonth.value = selectedMonth.value.minusMonths(1)
        }
    }

    fun nextMonth() {
        if (selectedMode.value == StatsMode.YEAR) {
            selectedMonth.value = selectedMonth.value.plusYears(1)
        } else {
            selectedMonth.value = selectedMonth.value.plusMonths(1)
        }
    }

    private fun buildUiState(
        month: YearMonth,
        mode: StatsMode,
        profile: ProfileEntity?,
        settings: ProfileSettingsEntity?,
        pattern: ShiftPatternEntity?,
        types: List<ShiftTypeEntity>,
        overrides: List<DayOverrideEntity>
    ): StatsUiState {
        if (profile == null || pattern == null) return StatsUiState(isLoading = true)

        val p = profile.toDomain()
        val s = settings?.toDomain()
        val pat = pattern.toDomain()
        val shiftTypes = types.map { it.toDomain() }
        val ovs = overrides.map { it.toDomain() }

        val isYear = mode == StatsMode.YEAR
        val period = if (isYear) {
            StatsPeriod(
                LocalDate.of(month.year, 1, 1),
                LocalDate.of(month.year + 1, 1, 1)
            )
        } else {
            StatsPeriod(month.atDay(1), month.plusMonths(1).atDay(1))
        }
        val result = StatsCalculator.calculateStats(period, p, shiftTypes, pat, ovs, s)

        // Разбивка по категориям: прогоняем калькулятор с одним типом за раз
        val categories = ShiftCategory.entries.mapNotNull { category ->
            val type = shiftTypes.firstOrNull { it.category == category } ?: return@mapNotNull null
            val single = StatsCalculator.calculateStats(
                period, p, listOf(type), pat, ovs, s
            )
            if (single.totalShifts == 0 && single.basePay == 0.0 && single.nightPay == 0.0) {
                null
            } else {
                CategoryStats(
                    category = category,
                    shifts = single.totalShifts,
                    hours = single.totalHours,
                    pay = single.basePay + single.nightPay + single.overtimePay
                )
            }
        }

        // Гистограмма: год — 12 месяцев, месяц — последние 6 месяцев
        val monthlyShifts = if (isYear) {
            (1..12).map { m ->
                val ym = YearMonth.of(month.year, m)
                val r = StatsCalculator.calculateStats(
                    StatsPeriod(ym.atDay(1), ym.plusMonths(1).atDay(1)),
                    p, shiftTypes, pat, ovs, s
                )
                MonthBar(ym, r.totalShifts, r.netPay)
            }
        } else {
            (0..5).map { back ->
                val m = month.minusMonths((5 - back).toLong())
                val r = StatsCalculator.calculateStats(
                    StatsPeriod(m.atDay(1), m.plusMonths(1).atDay(1)),
                    p, shiftTypes, pat, ovs, s
                )
                MonthBar(m, r.totalShifts, r.netPay)
            }
        }

        // Прогноз на следующий месяц (только для месячного режима)
        val forecast = if (isYear) null else ForecastCalculator.forecastNextMonth(
            profile = p,
            settings = s,
            pattern = pat,
            overrides = ovs,
            shiftTypes = shiftTypes,
            yearMonth = month.plusMonths(1)
        )
        return StatsUiState(
            isLoading = false,
            mode = mode,
            month = month,
            year = month.year,
            currency = s?.currencySymbol ?: "₽",
            netPay = result.netPay,
            grossPay = result.grossPay,
            tax = result.tax,
            totalHours = result.totalHours,
            nightHours = result.nightHours,
            overtimeHours = result.overtimeHours,
            categories = categories,
            forecastHours = forecast?.totalHours ?: 0.0,
            forecastNetPay = forecast?.netPay ?: 0.0,
            forecastMonth = forecast?.let { month.plusMonths(1).month },
            monthlyShifts = monthlyShifts
        )
    }

    /**
     * Генерация годового PDF-отчёта (A4): таблица по месяцам + итог.
     * null — нет профиля/паттерна.
     */
    suspend fun exportYearPdf(year: Int): ByteArray? {
        val d = data.first()
        val profileEntity = d.profile ?: return null
        val patternEntity = d.pattern ?: return null
        val p = profileEntity.toDomain()
        val s = d.settings?.toDomain()
        val pat = patternEntity.toDomain()
        val shiftTypes = d.types.map { it.toDomain() }
        val ovs = d.overrides.map { it.toDomain() }

        val locale = Locale.getDefault()
        val monthNames = (1..12).map {
            Month.of(it).getDisplayName(TextStyle.FULL, locale)
        }
        val rows = (1..12).map { m ->
            val ym = YearMonth.of(year, m)
            val r = StatsCalculator.calculateStats(
                StatsPeriod(ym.atDay(1), ym.plusMonths(1).atDay(1)),
                p, shiftTypes, pat, ovs, s
            )
            com.smenaday.app.core.export.YearMonthRow(
                monthName = monthNames[m - 1],
                shifts = r.totalShifts,
                hours = r.totalHours,
                netPay = r.netPay
            )
        }
        val labels = com.smenaday.app.core.export.YearPdfLabels(
            title = getApplication<Application>().getString(
                com.smenaday.app.R.string.pdf_year_title
            ),
            colMonth = getApplication<Application>().getString(
                com.smenaday.app.R.string.pdf_col_month
            ),
            colShifts = getApplication<Application>().getString(
                com.smenaday.app.R.string.pdf_col_shifts
            ),
            colHours = getApplication<Application>().getString(
                com.smenaday.app.R.string.pdf_col_hours
            ),
            colNet = getApplication<Application>().getString(
                com.smenaday.app.R.string.pdf_col_net
            ),
            totalLabel = getApplication<Application>().getString(
                com.smenaday.app.R.string.pdf_year_total
            )
        )
        return com.smenaday.app.core.export.YearPdfExporter.buildPdf(
            year = year,
            profileName = p.name,
            rows = rows,
            currency = s?.currencySymbol ?: "₽",
            appName = "Smenaday",
            labels = labels
        )
    }

    private fun formatMoney(value: Double, currency: String?): String {
        val rounded = kotlin.math.round(value).toLong()
        val formatted = String.format(Locale("ru"), "%,d", rounded)
            .replace(',', ' ')
        return "$formatted ${currency ?: "₽"}"
    }

    // ---------- Mappers entity -> domain ----------

    private fun ProfileEntity.toDomain() = Profile(
        id = id, externalId = externalId, name = name, isOwn = isOwn,
        color = color, createdAt = createdAt, updatedAt = updatedAt, deviceId = deviceId
    )

    private fun ProfileSettingsEntity.toDomain() = ProfileSettings(
        currencySymbol = currencySymbol,
        taxPercent = taxPercent,
        taxDisplayMode = taxDisplayMode,
        hourPrecision = hourPrecision,
        nightIntervalStart = nightIntervalStart,
        nightIntervalEnd = nightIntervalEnd
    )

    private fun ShiftPatternEntity.toDomain() = ShiftPattern(
        id = id, profileId = profileId, anchorDateUtc = anchorDateUtc,
        cycleLength = cycleLength, sequence = sequence, startDateUtc = startDateUtc
    )

    private fun ShiftTypeEntity.toDomain() = ShiftType(
        id = id, profileId = profileId, category = category,
        displayName = displayName, color = color,
        defaultStartTime = defaultStartTime, defaultEndTime = defaultEndTime,
        payMethod = payMethod, payAmount = payAmount,
        salaryNormHoursMonth = salaryNormHoursMonth,
        nightBonusType = nightBonusType, nightBonusValue = nightBonusValue,
        alarmMinutesBefore = alarmMinutesBefore, isPaid = isPaid,
        paidFixedPerDay = paidFixedPerDay
    )

    private fun DayOverrideEntity.toDomain() = DayOverride(
        id = id, profileId = profileId, dateUtc = dateUtc, shiftTypeId = shiftTypeId,
        customStartTime = customStartTime, customEndTime = customEndTime,
        manualAlarmTime = manualAlarmTime
    )
}
