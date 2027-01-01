package com.smenaday.app.widget

import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.model.ShiftCategory
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** Тесты расчёта часов виджета: перерывы и ночные смены. */
class WidgetHoursTest {

    private val date = LocalDate.of(2026, 3, 10)

    private fun day(
        start: LocalTime,
        end: LocalTime,
        breakMinutes: Int = 0,
        overnight: Boolean = false,
        category: ShiftCategory = ShiftCategory.DAY
    ) = EffectiveDay(
        date = date,
        category = category,
        shiftTypeId = 1L,
        startTime = start,
        endTime = end,
        isOvernight = overnight,
        breakMinutes = breakMinutes
    )

    @Test
    fun `day shift hours subtract break`() {
        val hours = effectiveDayHours(day(LocalTime.of(9, 0), LocalTime.of(18, 0), 60))
        assertEquals(8.0, hours, 0.001)
    }

    @Test
    fun `overnight shift counts next day and subtracts break`() {
        val hours = effectiveDayHours(
            day(
                start = LocalTime.of(22, 0),
                end = LocalTime.of(6, 0),
                breakMinutes = 30,
                overnight = true,
                category = ShiftCategory.NIGHT
            )
        )
        assertEquals(7.5, hours, 0.001)
    }

    @Test
    fun `break longer than shift gives zero`() {
        val hours = effectiveDayHours(day(LocalTime.of(9, 0), LocalTime.of(10, 0), 90))
        assertEquals(0.0, hours, 0.001)
    }

    @Test
    fun `day off gives zero`() {
        val off = EffectiveDay(
            date = date,
            category = ShiftCategory.OFF,
            shiftTypeId = null,
            startTime = null,
            endTime = null,
            isOvernight = false
        )
        assertEquals(0.0, effectiveDayHours(off), 0.001)
    }

    @Test
    fun `week hours sum all days`() {
        val week = listOf(
            date to day(LocalTime.of(9, 0), LocalTime.of(18, 0), 60),
            date.plusDays(1) to day(LocalTime.of(22, 0), LocalTime.of(6, 0), 30, true),
            date.plusDays(2) to EffectiveDay(
                date = date.plusDays(2),
                category = ShiftCategory.OFF,
                shiftTypeId = null,
                startTime = null,
                endTime = null,
                isOvernight = false
            )
        )
        assertEquals(15.5, weekHours(week), 0.001)
    }
}
