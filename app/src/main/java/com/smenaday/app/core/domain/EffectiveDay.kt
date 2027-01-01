package com.smenaday.app.core.domain

import com.smenaday.app.core.model.ShiftCategory
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Категории, которые считаются рабочими сменами (участвуют в расчёте часов и зарплаты). */
val WORKING_CATEGORIES = setOf(
    ShiftCategory.DAY,
    ShiftCategory.NIGHT,
    ShiftCategory.PART_TIME
)

/**
 * Результат вычисления эффективного дня: какая смена реально действует на дату
 * с учётом паттерна цикла и DayOverride'ов.
 */
data class EffectiveDay(
    val date: LocalDate,
    val category: ShiftCategory,
    val shiftTypeId: Long?,
    val startTime: LocalTime?,
    val endTime: LocalTime?,
    val isOvernight: Boolean,
    val breakMinutes: Int = 0
) {
    val isWorking: Boolean
        get() = category in WORKING_CATEGORIES && startTime != null && endTime != null

    fun startDateTime(): LocalDateTime? = startTime?.let { date.atTime(it) }

    /** Конец смены. Для ночных смен (end <= start) конец переносится на следующие сутки. */
    fun endDateTime(): LocalDateTime? {
        val start = startTime ?: return null
        val end = endTime ?: return null
        val base = date.atTime(end)
        return if (isOvernight) base.plusDays(1) else base
    }

    /** Отработанные часы за вычетом перерыва (не меньше 0). */
    fun workingHours(): Double {
        val start = startTime ?: return 0.0
        val end = endTime ?: return 0.0
        val rawMinutes = java.time.Duration.between(start, end).toMinutes()
        val netMinutes = (rawMinutes - breakMinutes).coerceAtLeast(0)
        return netMinutes / 60.0
    }
}
