package com.smenaday.app.core.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** Тип периода статистики. */
enum class StatsPeriodType {
    /** ISO-неделя: понедельник – воскресенье. */
    WEEK,
    /** Первая половина месяца: 1–15 число. */
    HALF_MONTH_1,
    /** Вторая половина месяца: 16 число – конец месяца. */
    HALF_MONTH_2,
    MONTH,
    YEAR,
    /** Произвольный диапазон дат, заданный пользователем. */
    CUSTOM
}

/**
 * Выбор периода статистики.
 *
 * Для стандартных типов используется [anchorDate] — любая дата внутри периода.
 * Для [StatsPeriodType.CUSTOM] — явные границы [customFrom]..[customTo] включительно.
 */
data class StatsPeriodSelection(
    val type: StatsPeriodType = StatsPeriodType.MONTH,
    val anchorDate: LocalDate = LocalDate.now(),
    val customFrom: LocalDate? = null,
    val customTo: LocalDate? = null
)

/**
 * Преобразование выбора периода в конкретный диапазон дат [StatsPeriod]
 * и навигация по соседним периодам.
 */
object StatsPeriods {

    /** День, которым заканчивается первая половина месяца. */
    const val HALF_MONTH_LAST_DAY = 15

    /** Понедельник недели, в которую входит [date]. */
    fun weekStart(date: LocalDate): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /**
     * Конкретный диапазон [startDate, endDateExclusive) для выбранного периода.
     * Пустой или перевёрнутый произвольный диапазон нормализуется.
     */
    fun periodOf(selection: StatsPeriodSelection): StatsPeriod {
        val anchor = selection.anchorDate
        return when (selection.type) {
            StatsPeriodType.WEEK -> {
                val start = weekStart(anchor)
                StatsPeriod(start, start.plusDays(DAYS_IN_WEEK))
            }
            StatsPeriodType.HALF_MONTH_1 -> {
                val first = anchor.withDayOfMonth(1)
                StatsPeriod(first, first.withDayOfMonth(HALF_MONTH_LAST_DAY + 1))
            }
            StatsPeriodType.HALF_MONTH_2 -> {
                val first = anchor.withDayOfMonth(1)
                StatsPeriod(
                    first.withDayOfMonth(HALF_MONTH_LAST_DAY + 1),
                    first.plusMonths(1)
                )
            }
            StatsPeriodType.MONTH -> {
                val first = anchor.withDayOfMonth(1)
                StatsPeriod(first, first.plusMonths(1))
            }
            StatsPeriodType.YEAR -> {
                val first = LocalDate.of(anchor.year, 1, 1)
                StatsPeriod(first, first.plusYears(1))
            }
            StatsPeriodType.CUSTOM -> {
                val from = selection.customFrom ?: anchor.withDayOfMonth(1)
                val to = selection.customTo ?: from.withDayOfMonth(from.lengthOfMonth())
                custom(from, to)
            }
        }
    }

    /** Произвольный период по включительным границам [from]..[to]. */
    fun custom(from: LocalDate, to: LocalDate): StatsPeriod {
        val start = if (from.isAfter(to)) to else from
        val endInclusive = if (from.isAfter(to)) from else to
        return StatsPeriod(start, endInclusive.plusDays(1))
    }

    /** Сдвиг выбранного периода: [step] < 0 — назад, [step] > 0 — вперёд. */
    fun shift(selection: StatsPeriodSelection, step: Long): StatsPeriodSelection {
        if (step == 0L) return selection
        return when (selection.type) {
            StatsPeriodType.WEEK -> selection.copy(
                anchorDate = selection.anchorDate.plusWeeks(step)
            )
            StatsPeriodType.HALF_MONTH_1,
            StatsPeriodType.HALF_MONTH_2,
            StatsPeriodType.MONTH -> selection.copy(
                anchorDate = selection.anchorDate.plusMonths(step)
            )
            StatsPeriodType.YEAR -> selection.copy(
                anchorDate = selection.anchorDate.plusYears(step)
            )
            StatsPeriodType.CUSTOM -> {
                val from = selection.customFrom ?: selection.anchorDate.withDayOfMonth(1)
                val to = selection.customTo
                    ?: from.withDayOfMonth(from.lengthOfMonth())
                val start = if (from.isAfter(to)) to else from
                val end = if (from.isAfter(to)) from else to
                val lengthDays = ChronoUnit.DAYS.between(start, end) + 1
                val delta = lengthDays * step
                val newFrom = from.plusDays(delta)
                selection.copy(
                    anchorDate = newFrom,
                    customFrom = newFrom,
                    customTo = to.plusDays(delta)
                )
            }
        }
    }

    private const val DAYS_IN_WEEK = 7L
}
