package com.smenaday.app.ui.feature.calendar

import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.ui.theme.ShiftColorArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/**
 * Легенда месяца: у каждого пункта всегда есть непрозрачный цвет, а количество
 * смен считается по ячейкам текущего месяца и совпадает с сеткой.
 */
class MonthLegendTest {

    private val day = shiftType(id = 1, category = ShiftCategory.DAY, color = "#2196F3")
    private val night = shiftType(id = 2, category = ShiftCategory.NIGHT, color = "#9C27B0")
    private val partTime = shiftType(id = 3, category = ShiftCategory.PART_TIME, color = "#00BCD4")
    private val off = shiftType(id = 4, category = ShiftCategory.OFF, color = "#9E9E9E")
    private val vacation = shiftType(id = 5, category = ShiftCategory.VACATION, color = "#4CAF50")
    private val types = listOf(day, night, partTime, off, vacation)

    @Test
    fun `counts shifts per type for current month`() {
        val cells = listOf(
            cell(1, day),
            cell(2, day),
            cell(3, night),
            cell(4, partTime)
        )

        val records = legendRecords(cells, types)

        assertEquals(listOf(ShiftCategory.DAY, ShiftCategory.NIGHT, ShiftCategory.PART_TIME),
            records.map { it.category })
        assertEquals(listOf(2, 1, 1), records.map { it.count })
    }

    @Test
    fun `part time dot is always opaque`() {
        val records = legendRecords(listOf(cell(1, partTime)), types)
        val entry = records.single { it.category == ShiftCategory.PART_TIME }

        assertEquals(ShiftColorArgb.PART_TIME, entry.argb)
        assertEquals(0xFF, entry.argb ushr 24)
    }

    @Test
    fun `blank invalid and transparent colors fall back to category color`() {
        assertEquals(0xFF, legendArgb("", ShiftCategory.PART_TIME) ushr 24)
        assertEquals(ShiftColorArgb.PART_TIME, legendArgb("", ShiftCategory.PART_TIME))
        assertEquals(ShiftColorArgb.PART_TIME, legendArgb("не цвет", ShiftCategory.PART_TIME))
        assertEquals(ShiftColorArgb.PART_TIME, legendArgb("#00000000", ShiftCategory.PART_TIME))
        assertEquals(ShiftColorArgb.PART_TIME, legendArgb(null, ShiftCategory.PART_TIME))
    }

    @Test
    fun `explicit type color wins but is forced opaque`() {
        assertEquals(0xFF00BCD4.toInt(), legendArgb("#00BCD4", ShiftCategory.PART_TIME))
        assertEquals(0xFF112233.toInt(), legendArgb("#80112233", ShiftCategory.PART_TIME))
        // Некорректный hex не роняет легенду
        assertEquals(ShiftColorArgb.NIGHT, legendArgb("#zzzzzz", ShiftCategory.NIGHT))
    }

    @Test
    fun `every category has its own opaque fallback color`() {
        ShiftCategory.entries.forEach { category ->
            val argb = legendArgb(null, category)
            assertEquals("alpha для $category", 0xFF, argb ushr 24)
            assertEquals(ShiftColorArgb.forCategory(category), argb)
        }
    }

    @Test
    fun `non working categories and days outside month are ignored`() {
        val cells = listOf(
            cell(1, off),
            cell(2, vacation),
            cell(3, day, inCurrentMonth = false),
            cell(4, day)
        )

        val records = legendRecords(cells, types)

        assertEquals(1, records.size)
        assertEquals(ShiftCategory.DAY, records.single().category)
        assertEquals(1, records.single().count)
    }

    @Test
    fun `cell without shift type falls back to category`() {
        val cells = listOf(
            cell(1, type = null, category = ShiftCategory.PART_TIME)
        )

        val entry = legendRecords(cells, types).single()

        assertEquals(ShiftCategory.PART_TIME, entry.category)
        assertEquals(ShiftColorArgb.PART_TIME, entry.argb)
        assertEquals(1, entry.count)
        assertTrue(entry.shiftType == null)
    }

    @Test
    fun `entries are ordered by category`() {
        val cells = listOf(
            cell(1, partTime),
            cell(2, night),
            cell(3, day)
        )

        assertEquals(
            listOf(ShiftCategory.DAY, ShiftCategory.NIGHT, ShiftCategory.PART_TIME),
            legendRecords(cells, types).map { it.category }
        )
    }

    private fun cell(
        dayOfMonth: Int,
        type: ShiftType?,
        category: ShiftCategory = type?.category ?: ShiftCategory.OFF,
        inCurrentMonth: Boolean = true
    ): DayCell {
        val date = LocalDate.of(2026, 12, dayOfMonth)
        return DayCell(
            date = date,
            dayOfMonth = dayOfMonth,
            effective = EffectiveDay(
                date = date,
                category = category,
                shiftTypeId = type?.id,
                startTime = LocalTime.of(8, 0),
                endTime = LocalTime.of(20, 0),
                isOvernight = false
            ),
            isToday = false,
            isWeekend = false,
            inCurrentMonth = inCurrentMonth,
            colorHex = type?.color
        )
    }

    private fun shiftType(id: Long, category: ShiftCategory, color: String) = ShiftType(
        id = id,
        profileId = 1L,
        category = category,
        displayName = "",
        color = color,
        defaultStartTime = "08:00",
        defaultEndTime = "20:00",
        payMethod = PayMethod.HOURLY,
        payAmount = 500.0,
        salaryNormHoursMonth = null,
        nightBonusType = NightBonusType.NONE,
        nightBonusValue = null,
        alarmMinutesBefore = 60,
        isPaid = false,
        paidFixedPerDay = false
    )
}
