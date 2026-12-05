package com.smenaday.app.core.domain

import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ProfileSettings
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Диапазон дат [startDate, endDateExclusive) для расчёта статистики. */
data class StatsPeriod(
    val startDate: LocalDate,
    val endDateExclusive: LocalDate
)

data class StatsResult(
    val totalHours: Double,
    val totalShifts: Int,
    val nightHours: Double,
    val overtimeHours: Double,
    val basePay: Double,
    val nightPay: Double,
    val overtimePay: Double,
    val grossPay: Double,
    val tax: Double,
    val netPay: Double
)

/**
 * Расчёт часов, ночных часов, оплаты, налога и переработки за период.
 *
 * Правила оплаты (из ShiftType.payMethod):
 *  - HOURLY: payAmount * часы
 *  - FIXED_PER_SHIFT: payAmount за каждую смену
 *  - SALARY: payAmount один раз за период (оклад)
 *  - NONE: 0
 * Ночная доплата: PERCENT — % от оплаты смены, PER_HOUR — value * ночные часы.
 * Нерабочий день с isPaid=true добавляет payAmount (фикс за день).
 * НДФЛ: grossPay * taxPercent / 100 (по умолчанию 13%).
 * Переработка: часы сверх нормы 40 ч/нед; оплачивается по среднему часовому
 * из basePay/totalHours.
 */
object StatsCalculator {

    private val DEFAULT_NIGHT_START = LocalTime.of(22, 0)
    private val DEFAULT_NIGHT_END = LocalTime.of(6, 0)
    private const val DEFAULT_WEEKLY_NORM_HOURS = 40.0
    private const val DEFAULT_TAX_PERCENT = 13.0

    fun calculateStats(
        period: StatsPeriod,
        profile: Profile,
        shiftTypes: List<ShiftType>,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        settings: ProfileSettings? = null
    ): StatsResult {
        val nightStart = settings?.nightIntervalStart
            ?.let(DateTimeConverters::parseTime) ?: DEFAULT_NIGHT_START
        val nightEnd = settings?.nightIntervalEnd
            ?.let(DateTimeConverters::parseTime) ?: DEFAULT_NIGHT_END
        val taxPercent = settings?.taxPercent ?: DEFAULT_TAX_PERCENT

        // Режим фиксированного оклада: стоимость одной смены = оклад / N смен за период
        val monthlyFixed = settings?.payMode == PayMode.MONTHLY_FIXED &&
            (settings?.monthlySalary ?: 0.0) > 0.0
        val salaryTypeIds = settings.salaryTypeIdSet()
        val fixedShiftCount = if (monthlyFixed) {
            countFixedShifts(period, profile, shiftTypes, pattern, overrides, salaryTypeIds)
        } else 0
        val fixedShiftCost = if (fixedShiftCount > 0) {
            settings!!.monthlySalary / fixedShiftCount
        } else 0.0

        var totalHours = 0.0
        var totalShifts = 0
        var nightHours = 0.0
        var basePay = 0.0
        var nightPay = 0.0
        var salaryAdded = false

        var date = period.startDate
        while (date.isBefore(period.endDateExclusive)) {
            val effective = ShiftCalculator.getEffectiveDay(
                profileId = profile.id,
                date = date,
                pattern = pattern,
                overrides = overrides,
                shiftTypes = shiftTypes
            )
            val shiftType = effective.shiftTypeId?.let { id ->
                shiftTypes.firstOrNull { it.id == id }
            }

            if (shiftType != null) {
                if (effective.isWorking) {
                    totalShifts++
                    val start = effective.startDateTime()!!
                    val end = effective.endDateTime()!!
                    val hours = Duration.between(start, end).toMinutes() / 60.0
                    totalHours += hours

                    val shiftNightHours = nightOverlapHours(start, end, nightStart, nightEnd)
                    nightHours += shiftNightHours

                    val shiftPay = when {
                        monthlyFixed && shiftType.id in salaryTypeIds -> fixedShiftCost
                        else -> when (shiftType.payMethod) {
                            PayMethod.HOURLY -> hours * (shiftType.payAmount ?: 0.0)
                            PayMethod.FIXED_PER_SHIFT -> shiftType.payAmount ?: 0.0
                            PayMethod.SALARY -> 0.0
                            PayMethod.NONE -> 0.0
                        }
                    }
                    basePay += shiftPay

                    // В режиме оклада ночная доплата и переработка не начисляются —
                    // итог за месяц строго равен monthlySalary.
                    val skipBonuses = monthlyFixed && shiftType.id in salaryTypeIds
                    if (!skipBonuses && shiftType.payMethod == PayMethod.SALARY && !salaryAdded) {
                        basePay += shiftType.payAmount ?: 0.0
                        salaryAdded = true
                    }

                    if (!skipBonuses && shiftNightHours > 0 && shiftType.nightBonusType != NightBonusType.NONE) {
                        nightPay += when (shiftType.nightBonusType) {
                            NightBonusType.PERCENT ->
                                shiftPay * (shiftType.nightBonusValue ?: 0.0) / 100.0
                            NightBonusType.PER_HOUR ->
                                shiftNightHours * (shiftType.nightBonusValue ?: 0.0)
                            NightBonusType.NONE -> 0.0
                        }
                    }
                } else if (shiftType.isPaid) {
                    basePay += shiftType.payAmount ?: 0.0
                }
            }
            date = date.plusDays(1)
        }

        val periodDays = ChronoUnit.DAYS.between(period.startDate, period.endDateExclusive).toDouble()
        val normHours = periodDays / 7.0 * DEFAULT_WEEKLY_NORM_HOURS
        val overtimeHours = maxOf(0.0, totalHours - normHours)
        val averageRate = if (totalHours > 0) basePay / totalHours else 0.0
        val overtimePay = if (monthlyFixed) 0.0 else overtimeHours * averageRate

        val grossPay = basePay + nightPay + overtimePay
        val tax = grossPay * taxPercent / 100.0
        val netPay = grossPay - tax

        return StatsResult(
            totalHours = totalHours,
            totalShifts = totalShifts,
            nightHours = nightHours,
            overtimeHours = overtimeHours,
            basePay = basePay,
            nightPay = nightPay,
            overtimePay = overtimePay,
            grossPay = grossPay,
            tax = tax,
            netPay = netPay
        )
    }

    /** ID типов смен, входящих в расчёт месячного оклада (парсинг salaryShiftTypeIds). */
    fun ProfileSettings?.salaryTypeIdSet(): Set<Long> =
        this?.salaryShiftTypeIds
            ?.split(',')
            ?.mapNotNull { it.trim().toLongOrNull() }
            ?.toSet() ?: emptySet()

    /** Включён ли режим фиксированного месячного оклада. */
    fun isMonthlyFixed(settings: ProfileSettings?): Boolean =
        settings?.payMode == PayMode.MONTHLY_FIXED && (settings?.monthlySalary ?: 0.0) > 0.0

    /**
     * Динамическая стоимость одной смены в периоде при режиме MONTHLY_FIXED:
     * monthlySalary / количество рабочих смен типов из salaryShiftTypeIds.
     * 0.0 — режим выключен или смен нет.
     */
    fun fixedSalaryShiftCost(
        period: StatsPeriod,
        profile: Profile,
        shiftTypes: List<ShiftType>,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        settings: ProfileSettings?
    ): Double {
        if (!isMonthlyFixed(settings)) return 0.0
        val ids = settings.salaryTypeIdSet()
        val n = countFixedShifts(period, profile, shiftTypes, pattern, overrides, ids)
        return if (n > 0) (settings?.monthlySalary ?: 0.0) / n else 0.0
    }

    /** Количество рабочих смен в периоде, входящих в оклад. */
    private fun countFixedShifts(
        period: StatsPeriod,
        profile: Profile,
        shiftTypes: List<ShiftType>,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        salaryTypeIds: Set<Long>
    ): Int {
        if (salaryTypeIds.isEmpty()) return 0
        var count = 0
        var date = period.startDate
        while (date.isBefore(period.endDateExclusive)) {
            val effective = ShiftCalculator.getEffectiveDay(
                profileId = profile.id,
                date = date,
                pattern = pattern,
                overrides = overrides,
                shiftTypes = shiftTypes
            )
            if (effective.isWorking && effective.shiftTypeId in salaryTypeIds) {
                count++
            }
            date = date.plusDays(1)
        }
        return count
    }

    /**
     * Пересечение интервала смены [shiftStart, shiftEnd) с ночным интервалом.
     * Ночной интервал может пересекать полночь (например 22:00–06:00).
     */
    private fun nightOverlapHours(
        shiftStart: LocalDateTime,
        shiftEnd: LocalDateTime,
        nightStart: LocalTime,
        nightEnd: LocalTime
    ): Double {
        var overlapMinutes = 0L
        var day = shiftStart.toLocalDate().minusDays(1)
        val lastDay = shiftEnd.toLocalDate()
        while (!day.isAfter(lastDay)) {
            val windowStart = day.atTime(nightStart)
            val windowEnd = if (!nightEnd.isAfter(nightStart)) {
                day.plusDays(1).atTime(nightEnd)
            } else {
                day.atTime(nightEnd)
            }
            val overlapStart = maxOf(shiftStart, windowStart)
            val overlapEnd = minOf(shiftEnd, windowEnd)
            if (overlapEnd.isAfter(overlapStart)) {
                overlapMinutes += Duration.between(overlapStart, overlapEnd).toMinutes()
            }
            day = day.plusDays(1)
        }
        return overlapMinutes / 60.0
    }
}
