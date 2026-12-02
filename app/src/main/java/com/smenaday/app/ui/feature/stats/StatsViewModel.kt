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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

data class CategoryStats(
    val category: ShiftCategory,
    val shifts: Int,
    val hours: Double,
    val pay: Double
)

data class StatsUiState(
    val isLoading: Boolean = true,
    val monthTitle: String = "",
    val currency: String = "₽",
    val netPay: Double = 0.0,
    val grossPay: Double = 0.0,
    val tax: Double = 0.0,
    val totalHours: Double = 0.0,
    val nightHours: Double = 0.0,
    val overtimeHours: Double = 0.0,
    val categories: List<CategoryStats> = emptyList(),
    val forecastText: String = ""
)

class StatsViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)

    private val selectedMonth = MutableStateFlow(YearMonth.now())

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

    val uiState: StateFlow<StatsUiState> = combine(selectedMonth, data) { month, d ->
        buildUiState(month, d.profile, d.settings, d.pattern, d.types, d.overrides)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatsUiState())

    fun previousMonth() {
        selectedMonth.value = selectedMonth.value.minusMonths(1)
    }

    fun nextMonth() {
        selectedMonth.value = selectedMonth.value.plusMonths(1)
    }

    private fun buildUiState(
        month: YearMonth,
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

        val period = StatsPeriod(month.atDay(1), month.plusMonths(1).atDay(1))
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

        // Прогноз на следующий месяц
        val forecast = ForecastCalculator.forecastNextMonth(
            profile = p,
            settings = s,
            pattern = pat,
            overrides = ovs,
            shiftTypes = shiftTypes,
            yearMonth = month.plusMonths(1)
        )
        val nextMonthName = month.plusMonths(1).month
            .getDisplayName(TextStyle.FULL, Locale("ru"))
        val forecastText = "Прогноз на $nextMonthName: ~ ${forecast.totalHours.toInt()} ч, " +
            "~ ${formatMoney(forecast.netPay, s?.currencySymbol)}"

        return StatsUiState(
            isLoading = false,
            monthTitle = "${monthNameRu(month.month)} ${month.year}",
            currency = s?.currencySymbol ?: "₽",
            netPay = result.netPay,
            grossPay = result.grossPay,
            tax = result.tax,
            totalHours = result.totalHours,
            nightHours = result.nightHours,
            overtimeHours = result.overtimeHours,
            categories = categories,
            forecastText = forecastText
        )
    }

    private fun monthNameRu(month: java.time.Month): String = when (month) {
        java.time.Month.JANUARY -> "Январь"
        java.time.Month.FEBRUARY -> "Февраль"
        java.time.Month.MARCH -> "Март"
        java.time.Month.APRIL -> "Апрель"
        java.time.Month.MAY -> "Май"
        java.time.Month.JUNE -> "Июнь"
        java.time.Month.JULY -> "Июль"
        java.time.Month.AUGUST -> "Август"
        java.time.Month.SEPTEMBER -> "Сентябрь"
        java.time.Month.OCTOBER -> "Октябрь"
        java.time.Month.NOVEMBER -> "Ноябрь"
        java.time.Month.DECEMBER -> "Декабрь"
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
        cycleLength = cycleLength, sequence = sequence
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
