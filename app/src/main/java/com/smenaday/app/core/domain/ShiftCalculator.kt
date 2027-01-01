package com.smenaday.app.core.domain

import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.DayEntry
import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import java.time.LocalDate

/**
 * Вычисляет план дня: слоты из day_entries, если они есть, иначе один слот из цикла.
 *
 * Правило «cycle vs entries»: любая запись day_entries на дату полностью заменяет
 * план из цикла — цикл для этой даты не добавляется. Если записей нет, дата
 * описывается одним слотом по позиции в цикле (как раньше).
 */
object ShiftCalculator {

    /** Один слот дня (первый рабочий или первый), для обратной совместимости. */
    fun getEffectiveDay(
        profileId: Long,
        date: LocalDate,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>
    ): EffectiveDay =
        getDayPlan(profileId, date, pattern, overrides, shiftTypes).primary
            ?: emptyDay(date)

    /** Все слоты дня, отсортированные по sortOrder и id. */
    fun getDayPlan(
        profileId: Long,
        date: LocalDate,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>
    ): DayPlan {
        val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
        val beforeStart = pattern.startDateUtc > 0 && dateUtc < pattern.startDateUtc
        val dayEntries = if (beforeStart) {
            emptyList()
        } else {
            overrides
                .filter { it.profileId == profileId && it.dateUtc == dateUtc }
                .sortedWith(compareBy({ it.sortOrder }, { it.id }))
        }
        val slots = when {
            // Даты раньше «даты начала графика» — пустые (OFF), как и раньше.
            beforeStart -> listOf(emptyDay(date))
            dayEntries.isNotEmpty() -> dayEntries.map { entry ->
                val shiftType = shiftTypes.firstOrNull { it.id == entry.shiftTypeId }
                buildEffectiveDay(
                    date = date,
                    shiftType = shiftType,
                    fallbackCategory = ShiftCategory.OFF,
                    customStartTime = entry.customStartTime,
                    customEndTime = entry.customEndTime,
                    overrideBreakMinutes = entry.breakMinutes,
                    entry = entry
                )
            }
            else -> listOf(cycleSlot(profileId, date, pattern, shiftTypes))
        }
        return DayPlan(date, slots)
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

    private fun cycleSlot(
        profileId: Long,
        date: LocalDate,
        pattern: ShiftPattern,
        shiftTypes: List<ShiftType>
    ): EffectiveDay {
        val category = cycleCategory(date, pattern)
        val shiftType = shiftTypes.firstOrNull {
            it.profileId == profileId && it.category == category
        }
        return buildEffectiveDay(
            date = date,
            shiftType = shiftType,
            fallbackCategory = category,
            customStartTime = null,
            customEndTime = null,
            overrideBreakMinutes = null,
            entry = null
        )
    }

    private fun emptyDay(date: LocalDate) = EffectiveDay(
        date = date,
        category = ShiftCategory.OFF,
        shiftTypeId = null,
        startTime = null,
        endTime = null,
        isOvernight = false
    )

    private fun buildEffectiveDay(
        date: LocalDate,
        shiftType: ShiftType?,
        fallbackCategory: ShiftCategory,
        customStartTime: String?,
        customEndTime: String?,
        overrideBreakMinutes: Int?,
        entry: DayEntry?
    ): EffectiveDay {
        if (shiftType == null) {
            return EffectiveDay(
                date = date,
                category = fallbackCategory,
                shiftTypeId = null,
                startTime = null,
                endTime = null,
                isOvernight = false,
                breakMinutes = 0,
                entryId = entry?.id,
                sortOrder = entry?.sortOrder ?: 0,
                customStartTime = entry?.customStartTime,
                customEndTime = entry?.customEndTime,
                manualAlarmTime = entry?.manualAlarmTime,
                customPayAmount = entry?.customPayAmount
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
            breakMinutes = breakMinutes,
            entryId = entry?.id,
            sortOrder = entry?.sortOrder ?: 0,
            customStartTime = entry?.customStartTime,
            customEndTime = entry?.customEndTime,
            manualAlarmTime = entry?.manualAlarmTime,
            customPayAmount = entry?.customPayAmount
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
