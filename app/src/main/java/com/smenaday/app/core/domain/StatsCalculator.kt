package com.smenaday.app.core.domain

import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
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

                    val shiftPay = when (shiftType.payMethod) {
                        PayMethod.HOURLY -> hours * (shiftType.payAmount ?: 0.0)
                        PayMethod.FIXED_PER_SHIFT -> shiftType.payAmount ?: 0.0
                        PayMethod.SALARY -> 0.0
                        PayMethod.NONE -> 0.0
                    }
                    basePay += shiftPay

                    if (shiftType.payMethod == PayMethod.SALARY && !salaryAdded) {
                        basePay += shiftType.payAmount ?: 0.0
                        salaryAdded = true
                    }

                    if (shiftNightHours > 0 && shiftType.nightBonusType != NightBonusType.NONE) {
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
        val overtimePay = overtimeHours * averageRate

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
