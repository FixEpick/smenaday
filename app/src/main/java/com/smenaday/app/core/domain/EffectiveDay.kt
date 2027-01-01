package com.smenaday.app.core.domain

import com.smenaday.app.core.model.ShiftCategory
import java.time.Duration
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
 * Результат вычисления эффективного дня: один слот смены на дату
 * с учётом паттерна цикла и записей day_entries.
 */
data class EffectiveDay(
    val date: LocalDate,
    val category: ShiftCategory,
    val shiftTypeId: Long?,
    val startTime: LocalTime?,
    val endTime: LocalTime?,
    val isOvernight: Boolean,
    val breakMinutes: Int = 0,
    /** id записи day_entries; null — слот сгенерирован из цикла. */
    val entryId: Long? = null,
    /** Порядок слота внутри дня (0 для слота из цикла). */
    val sortOrder: Int = 0,
    val customStartTime: String? = null,
    val customEndTime: String? = null,
    val manualAlarmTime: String? = null,
    val customPayAmount: Double? = null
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

    /** Отработанные минуты за вычетом перерыва (не меньше 0). */
    fun workingMinutes(): Long {
        val start = startDateTime()
        val end = endDateTime()
        val rawMinutes = if (start != null && end != null) {
            Duration.between(start, end).toMinutes()
        } else {
            0L
        }
        return (rawMinutes - breakMinutes).coerceAtLeast(0L)
    }

    /** Отработанные часы за вычетом перерыва (не меньше 0). */
    fun workingHours(): Double = workingMinutes() / MINUTES_PER_HOUR

    private companion object {
        const val MINUTES_PER_HOUR = 60.0
    }
}

/** План дня: 0..N слотов. Пустой список не возвращается — цикл даёт один слот. */
data class DayPlan(
    val date: LocalDate,
    val entries: List<EffectiveDay>
) {
    val workingEntries: List<EffectiveDay>
        get() = entries.filter { it.isWorking }

    val isWorking: Boolean
        get() = workingEntries.isNotEmpty()

    /** Основной слот: первый рабочий, иначе первый слот дня (выходной/отпуск). */
    val primary: EffectiveDay?
        get() = workingEntries.firstOrNull() ?: entries.firstOrNull()

    val workingSlotCount: Int
        get() = workingEntries.size
}
