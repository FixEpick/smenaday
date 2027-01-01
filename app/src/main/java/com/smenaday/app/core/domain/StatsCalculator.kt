package com.smenaday.app.core.domain

import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.CompletedSession
import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ProfileSettings
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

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
 * Переработка: только ручные смены «Подработка» (PART_TIME), поставленные
 * поверх основного графика цикла. Смены цикла (в том числе перенесённые
 * на выходной день) и любые шаблоны (1/3, 2/2, 3/3 и т.д.) дают 0.
 * Часы переработки оплачиваются по среднему часовому из basePay/totalHours.
 * Режим MONTHLY_FIXED: цена окладной смены = оклад / плановое число окладных смен
 * (по паттерну, без overrides), а выплата = фактическое число смен * цена —
 * снятая смена уменьшает выплату на стоимость одной смены.
 */
object StatsCalculator {

    private val DEFAULT_NIGHT_START = LocalTime.of(22, 0)
    private val DEFAULT_NIGHT_END = LocalTime.of(6, 0)
    private const val DEFAULT_TAX_PERCENT = 13.0

    fun calculateStats(
        period: StatsPeriod,
        profile: Profile,
        shiftTypes: List<ShiftType>,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        settings: ProfileSettings? = null,
        /** Полный список типов смен — для подсчёта основных смен (цена от оклада). */
        allShiftTypes: List<ShiftType> = shiftTypes
    ): StatsResult {
        val nightStart = settings?.nightIntervalStart
            ?.let(DateTimeConverters::parseTime) ?: DEFAULT_NIGHT_START
        val nightEnd = settings?.nightIntervalEnd
            ?.let(DateTimeConverters::parseTime) ?: DEFAULT_NIGHT_END
        val taxPercent = settings?.taxPercent ?: DEFAULT_TAX_PERCENT

        // Режим фиксированного оклада. Цена смены фиксируется по плану (паттерн
        // без overrides): оклад / плановое число окладных смен. Выплата считается
        // по факту: фактическое число смен * цена. Поэтому снятая смена
        // («Выходной»/«Отгул»/«Отпуск»/«Больничный») уменьшает выплату ровно
        // на стоимость одной смены, а цена смены не растёт.
        val salary = settings?.monthlySalary ?: 0.0
        val monthlyFixed = settings?.payMode == PayMode.MONTHLY_FIXED && salary > 0.0
        val salaryTypeIds = settings.salaryTypeIdSet()
        val plannedFixedShiftCount = if (monthlyFixed) {
            countFixedShifts(period, profile, shiftTypes, pattern, emptyList(), salaryTypeIds)
        } else 0
        val actualFixedShiftCount = if (monthlyFixed) {
            countFixedShifts(period, profile, shiftTypes, pattern, overrides, salaryTypeIds)
        } else 0
        val fixedShiftCost = if (plannedFixedShiftCount > 0) {
            salary / plannedFixedShiftCount
        } else 0.0

        // Динамическая цена смены «от оклада»: оклад / плановое кол-во основных смен
        // в месяце (тоже по паттерну без overrides — чтобы цена не «прыгала» от снятых смен).
        // Основные смены — типы из оклада, а если они не заданы — «День» и «Ночь».
        // Цена считается по месяцу конкретной даты (кэш — чтобы не пересчитывать).
        val mainTypeIds = mainShiftTypeIds(allShiftTypes, salaryTypeIds)
        val derivedCostByMonth = mutableMapOf<java.time.YearMonth, Double>()
        fun derivedShiftCostFor(date: LocalDate): Double {
            if (salary <= 0.0) return 0.0
            val ym = java.time.YearMonth.from(date)
            return derivedCostByMonth.getOrPut(ym) {
                val monthPeriod = StatsPeriod(ym.atDay(1), ym.plusMonths(1).atDay(1))
                val count = countFixedShifts(
                    monthPeriod, profile, allShiftTypes, pattern, emptyList(), mainTypeIds
                )
                if (count > 0) salary / count else 0.0
            }
        }

        // Записи слотов по датам: на день может быть 0..N слотов
        val entriesByDate = overrides.groupBy { it.dateUtc }

        var totalHours = 0.0
        var totalShifts = 0
        var nightHours = 0.0
        var overtimeHours = 0.0
        var basePay = 0.0
        var nightPay = 0.0
        var salaryAdded = false

        var date = period.startDate
        while (date.isBefore(period.endDateExclusive)) {
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val dayEntries = entriesByDate[dateUtc].orEmpty().associateBy { it.id }
            val plan = ShiftCalculator.getDayPlan(
                profileId = profile.id,
                date = date,
                pattern = pattern,
                overrides = overrides,
                shiftTypes = shiftTypes
            )
            val cycleCat = ShiftCalculator.cycleCategory(date, pattern)
            for (effective in plan.entries) {
                val shiftType = effective.shiftTypeId?.let { id ->
                    shiftTypes.firstOrNull { it.id == id }
                }
                if (shiftType != null) {
                    val dayEntry = effective.entryId?.let { dayEntries[it] }
                    if (effective.isWorking) {
                        totalShifts++
                        val start = effective.startDateTime()!!
                        val end = effective.endDateTime()!!
                        val rawMinutes = Duration.between(start, end).toMinutes()
                        val grossHours = rawMinutes / 60.0
                        val hours = (rawMinutes - effective.breakMinutes).coerceAtLeast(0) / 60.0
                        totalHours += hours

                        // Переработка: только ручные «Подработки» (PART_TIME) поверх
                        // основного графика. Смены цикла (DAY/NIGHT), даже перенесённые
                        // на выходной день, переработкой не считаются.
                        if (dayEntry != null && effective.category == ShiftCategory.PART_TIME &&
                            cycleCat != ShiftCategory.PART_TIME
                        ) {
                            overtimeHours += hours
                        }

                        // Ночные часы:
                        //  - «полная ночная смена» (флаг у типа) — все часы смены;
                        //  - иначе — только пересечение с ночным интервалом (22:00–06:00).
                        val shiftNightHours = if (shiftType.isFullNightShift) {
                            grossHours
                        } else {
                            nightOverlapHours(start, end, nightStart, nightEnd)
                        }.coerceIn(0.0, grossHours)
                        nightHours += shiftNightHours

                        val inSalary = monthlyFixed && shiftType.id in salaryTypeIds
                        val shiftPay = when {
                            // Окладные смены копятся после цикла: факт × плановая цена смены
                            inSalary -> 0.0
                            // Своя оплата за слот (подработка и др.) — приоритет над ставкой типа
                            dayEntry?.customPayAmount != null -> dayEntry.customPayAmount
                            // Динамическая цена: оклад / кол-во основных смен в месяце
                            shiftType.isSalaryDerived -> derivedShiftCostFor(date)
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
                        val skipBonuses = inSalary
                        if (!skipBonuses && shiftType.payMethod == PayMethod.SALARY && !salaryAdded) {
                            basePay += shiftType.payAmount ?: 0.0
                            salaryAdded = true
                        }

                        if (!skipBonuses && shiftNightHours > 0 &&
                            shiftType.nightBonusType != NightBonusType.NONE
                        ) {
                            nightPay += when (shiftType.nightBonusType) {
                                NightBonusType.PERCENT ->
                                    shiftPay * (shiftType.nightBonusValue ?: 0.0) / 100.0
                                NightBonusType.PER_HOUR ->
                                    shiftNightHours * (shiftType.nightBonusValue ?: 0.0)
                                NightBonusType.NONE -> 0.0
                            }
                        }
                    } else if (shiftType.isPaid) {
                        basePay += dayEntry?.customPayAmount ?: (shiftType.payAmount ?: 0.0)
                    }
                }
            }
            date = date.plusDays(1)
        }

        // Окладная часть: фактическое число окладных смен × плановая цена смены.
        // Нерабочие дни (Отгул/Отпуск/Больничный/Выходной) в счёт не входят,
        // но добавку за них даёт только isPaid + payAmount (у них payAmount = null/0).
        if (monthlyFixed) {
            basePay += actualFixedShiftCount * fixedShiftCost
        }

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

    /**
     * Сравнение плана и факта за период — см. [PlanFactCalculator].
     */
    fun calculatePlanFact(
        period: StatsPeriod,
        profile: Profile,
        shiftTypes: List<ShiftType>,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        sessions: List<CompletedSession>
    ): PlanFactStats = PlanFactCalculator.calculate(
        period = period,
        profileId = profile.id,
        shiftTypes = shiftTypes,
        pattern = pattern,
        overrides = overrides,
        sessions = sessions
    )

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
     * Стоимость одной смены в периоде при режиме MONTHLY_FIXED:
     * monthlySalary / плановое количество рабочих смен типов из salaryShiftTypeIds
     * (по паттерну, без учёта overrides — цена смены стабильна в течение месяца).
     * 0.0 — режим выключен или смен нет.
     */
    fun fixedSalaryShiftCost(
        period: StatsPeriod,
        profile: Profile,
        shiftTypes: List<ShiftType>,
        pattern: ShiftPattern,
        settings: ProfileSettings?
    ): Double {
        if (!isMonthlyFixed(settings)) return 0.0
        val ids = settings.salaryTypeIdSet()
        val n = countFixedShifts(period, profile, shiftTypes, pattern, emptyList(), ids)
        return if (n > 0) (settings?.monthlySalary ?: 0.0) / n else 0.0
    }

    /**
     * Типы «основных смен» для расчёта цены от оклада:
     * типы из оклада, а если их нет — смены «День» и «Ночь».
     */
    fun mainShiftTypeIds(shiftTypes: List<ShiftType>, salaryTypeIds: Set<Long>): Set<Long> =
        salaryTypeIds.ifEmpty {
            shiftTypes.filter {
                it.category == ShiftCategory.DAY || it.category == ShiftCategory.NIGHT
            }.map { it.id }.toSet()
        }

    /** Количество основных смен в периоде по плану (без overrides) — для цены смены от оклада. */
    fun mainShiftCount(
        period: StatsPeriod,
        profile: Profile,
        shiftTypes: List<ShiftType>,
        pattern: ShiftPattern,
        settings: ProfileSettings?
    ): Int {
        val ids = mainShiftTypeIds(shiftTypes, settings.salaryTypeIdSet())
        return countFixedShifts(period, profile, shiftTypes, pattern, emptyList(), ids)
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
            val plan = ShiftCalculator.getDayPlan(
                profileId = profile.id,
                date = date,
                pattern = pattern,
                overrides = overrides,
                shiftTypes = shiftTypes
            )
            count += plan.workingEntries.count { it.shiftTypeId in salaryTypeIds }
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
