package com.smenaday.app.core.domain

import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import java.time.LocalDate

/**
 * Вычисляет эффективный день: сначала ищет DayOverride на дату,
 * иначе определяет категорию по позиции в цикле паттерна.
 *
 * sequence в ShiftPattern — список категорий через запятую, например "DAY,DAY,NIGHT,OFF,OFF".
 * Позиция в цикле: (date - anchorDate) mod cycleLength.
 */
object ShiftCalculator {

    fun getEffectiveDay(
        profileId: Long,
        date: LocalDate,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>
    ): EffectiveDay {
        val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
        // Даты раньше «даты начала графика» — пустые (OFF), без цвета смены.
        if (pattern.startDateUtc > 0 && dateUtc < pattern.startDateUtc) {
            return EffectiveDay(
                date = date,
                category = ShiftCategory.OFF,
                shiftTypeId = null,
                startTime = null,
                endTime = null,
                isOvernight = false
            )
        }
        val override = overrides.firstOrNull {
            it.profileId == profileId && it.dateUtc == dateUtc
        }
        if (override != null) {
            val shiftType = shiftTypes.firstOrNull { it.id == override.shiftTypeId }
            return buildEffectiveDay(
                date = date,
                shiftType = shiftType,
                fallbackCategory = ShiftCategory.OFF,
                customStartTime = override.customStartTime,
                customEndTime = override.customEndTime,
                overrideBreakMinutes = override.breakMinutes
            )
        }

        val anchorDate = DateTimeConverters.utcMillisToLocalDate(pattern.anchorDateUtc)
        val dayOffset = date.toEpochDay() - anchorDate.toEpochDay()
        val cycleIndex = Math.floorMod(dayOffset, pattern.cycleLength.toLong()).toInt()
        val categories = parseSequence(pattern.sequence)
        val category = categories[cycleIndex % categories.size]
        val shiftType = shiftTypes.firstOrNull {
            it.profileId == profileId && it.category == category
        }

        return buildEffectiveDay(
            date = date,
            shiftType = shiftType,
            fallbackCategory = category,
            customStartTime = null,
            customEndTime = null,
            overrideBreakMinutes = null
        )
    }

    /** Категория дня по циклу паттерна (без учёта DayOverride). */
    fun cycleCategory(date: LocalDate, pattern: ShiftPattern): ShiftCategory {
        if (pattern.startDateUtc > 0 &&
            DateTimeConverters.localDateToUtcMillis(date) < pattern.startDateUtc
        ) {
            return ShiftCategory.OFF
        }
        val anchorDate = DateTimeConverters.utcMillisToLocalDate(pattern.anchorDateUtc)
        val dayOffset = date.toEpochDay() - anchorDate.toEpochDay()
        val cycleIndex = Math.floorMod(dayOffset, pattern.cycleLength.toLong()).toInt()
        val categories = parseSequence(pattern.sequence)
        return categories[cycleIndex % categories.size]
    }

    private fun buildEffectiveDay(
        date: LocalDate,
        shiftType: ShiftType?,
        fallbackCategory: ShiftCategory,
        customStartTime: String?,
        customEndTime: String?,
        overrideBreakMinutes: Int?
    ): EffectiveDay {
        if (shiftType == null) {
            return EffectiveDay(
                date = date,
                category = fallbackCategory,
                shiftTypeId = null,
                startTime = null,
                endTime = null,
                isOvernight = false,
                breakMinutes = 0
            )
        }
        val start = DateTimeConverters.parseTime(customStartTime ?: shiftType.defaultStartTime)
        val end = DateTimeConverters.parseTime(customEndTime ?: shiftType.defaultEndTime)
        val isOvernight = start != null && end != null && !end.isAfter(start)
        val breakMinutes = overrideBreakMinutes ?: shiftType.defaultBreakMinutes
        return EffectiveDay(
            date = date,
            category = shiftType.category,
            shiftTypeId = shiftType.id,
            startTime = start,
            endTime = end,
            isOvernight = isOvernight,
            breakMinutes = breakMinutes
        )
    }

    fun parseSequence(sequence: String): List<ShiftCategory> {
        val parsed = sequence.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { name ->
                runCatching { ShiftCategory.valueOf(name) }.getOrNull()
            }
        return parsed.ifEmpty { listOf(ShiftCategory.OFF) }
    }
}
