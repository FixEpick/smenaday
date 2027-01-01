package com.smenaday.app.ui.feature.calendar

import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.DayEntry
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Проверки недельного вида:
 * - старт недели всегда понедельник (пн–вс);
 * - buildWeekDays возвращает 7 дней с планами через ShiftCalculator,
 *   включая несколько слотов и отметку «сегодня».
 */
class WeekCalendarTest {

    private val profileId = 1L
    private val monday = LocalDate.of(2027, 1, 11)

    private val profile = Profile(
        id = profileId,
        externalId = "p1",
        name = "Test",
        isOwn = true,
        color = "#FF0000",
        createdAt = 0,
        updatedAt = 0,
        deviceId = "d"
    )

    private fun shiftType(id: Long, category: ShiftCategory, color: String) = ShiftType(
        id = id,
        profileId = profileId,
        category = category,
        displayName = "",
        color = color,
        defaultStartTime = if (category == ShiftCategory.OFF) null else "08:00",
        defaultEndTime = if (category == ShiftCategory.OFF) null else "20:00",
        payMethod = PayMethod.HOURLY,
        payAmount = null,
        salaryNormHoursMonth = null,
        nightBonusType = NightBonusType.NONE,
        nightBonusValue = null,
        alarmMinutesBefore = 60,
        isPaid = true,
        paidFixedPerDay = false
    )

    private val dayType = shiftType(10, ShiftCategory.DAY, "#112233")
    private val nightType = shiftType(20, ShiftCategory.NIGHT, "#445566")
    private val offType = shiftType(30, ShiftCategory.OFF, "#000000")

    private val pattern = ShiftPattern(
        id = 1,
        profileId = profileId,
        anchorDateUtc = DateTimeConverters.localDateToUtcMillis(monday),
        cycleLength = 2,
        sequence = "DAY,OFF"
    )

    private fun entry(sortOrder: Int, typeId: Long, date: LocalDate) = DayEntry(
        id = sortOrder + 1L,
        profileId = profileId,
        dateUtc = DateTimeConverters.localDateToUtcMillis(date),
        sortOrder = sortOrder,
        shiftTypeId = typeId,
        customStartTime = null,
        customEndTime = null,
        manualAlarmTime = null
    )

    @Test
    fun `week starts on monday for any day of week`() {
        assertEquals(monday, weekStartOf(monday)) // понедельник
        assertEquals(monday, weekStartOf(monday.plusDays(3))) // четверг
        assertEquals(monday, weekStartOf(monday.plusDays(6))) // воскресенье
    }

    @Test
    fun `week days cover monday to sunday and use day plan`() {
        val cache = CalendarCache(
            profile = profile,
            pattern = pattern,
            shiftTypes = listOf(dayType, nightType, offType),
            overrides = emptyList(),
            notes = mapOf(monday to emptyList()),
            reminderDates = setOf(monday.plusDays(2))
        )

        val days = buildWeekDays(cache, monday, today = monday)

        assertEquals(7, days.size)
        assertEquals(monday, days.first().date)
        assertEquals(monday.plusDays(6), days.last().date)
        assertTrue(days.first().isToday)
        assertFalse(days[1].isToday)
        assertEquals(ShiftCategory.DAY, days[0].plan.primary?.category)
        assertEquals(ShiftCategory.OFF, days[1].plan.primary?.category)
        assertEquals(dayType.color, days[0].colorHex)
        assertTrue(days[2].hasReminders)
    }

    @Test
    fun `day with two entries exposes both slots`() {
        val secondType = nightType
        val cache = CalendarCache(
            profile = profile,
            pattern = pattern,
            shiftTypes = listOf(dayType, secondType, offType),
            overrides = listOf(
                entry(0, dayType.id, monday),
                entry(1, secondType.id, monday)
            )
        )

        val days = buildWeekDays(cache, monday, today = monday)

        assertEquals(2, days.first().plan.entries.size)
        assertEquals(2, days.first().plan.workingSlotCount)
        assertEquals(dayType.id, days.first().plan.entries[0].shiftTypeId)
        assertEquals(secondType.id, days.first().plan.entries[1].shiftTypeId)
    }
}
