package com.smenaday.app.core.domain

import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class CurrentShiftResolverTest {

    private val profileId = 1L
    private val anchor = LocalDate.of(2024, 1, 1)

    private fun nightType() = ShiftType(
        id = 2,
        profileId = profileId,
        category = ShiftCategory.NIGHT,
        displayName = "Night",
        color = "#000",
        defaultStartTime = "20:00",
        defaultEndTime = "08:00",
        payMethod = PayMethod.NONE,
        payAmount = null,
        salaryNormHoursMonth = null,
        nightBonusType = NightBonusType.NONE,
        nightBonusValue = null,
        alarmMinutesBefore = 0,
        isPaid = false,
        paidFixedPerDay = false
    )

    private fun pattern(sequence: String) = ShiftPattern(
        id = 1,
        profileId = profileId,
        anchorDateUtc = DateTimeConverters.localDateToUtcMillis(anchor),
        cycleLength = 1,
        sequence = sequence
    )

    @Test
    fun `overnight shift started yesterday is current at 02_00`() {
        val pat = pattern("NIGHT")
        val types = listOf(nightType())
        // 2 января, 02:00 — идёт смена, начавшаяся 1 января в 20:00
        val now = LocalDateTime.of(2024, 1, 2, 2, 0)

        val (current, next) = CurrentShiftResolver.getCurrentAndNext(
            now, profileId, pat, emptyList(), types
        )

        assertNotNull(current)
        assertEquals(LocalDate.of(2024, 1, 1), current!!.date)
        assertTrue(current.isOvernight)
        assertEquals(LocalDateTime.of(2024, 1, 2, 8, 0), current.endDateTime())

        assertNotNull(next)
        assertEquals(LocalDate.of(2024, 1, 2), next!!.date)
    }

    @Test
    fun `between shifts current is null and next is upcoming`() {
        val pat = pattern("NIGHT")
        val types = listOf(nightType())
        // 2 января, 12:00 — вчерашняя смена закончилась в 08:00, сегодняшняя начнётся в 20:00
        val now = LocalDateTime.of(2024, 1, 2, 12, 0)

        val (current, next) = CurrentShiftResolver.getCurrentAndNext(
            now, profileId, pat, emptyList(), types
        )

        assertNull(current)
        assertNotNull(next)
        assertEquals(LocalDate.of(2024, 1, 2), next!!.date)
        assertEquals(LocalDateTime.of(2024, 1, 2, 20, 0), next.startDateTime())
    }

    @Test
    fun `day shift is current during its interval`() {
        val dayType = nightType().copy(
            id = 1,
            category = ShiftCategory.DAY,
            defaultStartTime = "08:00",
            defaultEndTime = "16:00"
        )
        val pat = pattern("DAY")
        val now = LocalDateTime.of(2024, 1, 2, 10, 0)

        val (current, _) = CurrentShiftResolver.getCurrentAndNext(
            now, profileId, pat, emptyList(), listOf(dayType)
        )

        assertNotNull(current)
        assertEquals(LocalDate.of(2024, 1, 2), current!!.date)
        assertEquals(ShiftCategory.DAY, current.category)
    }

    @Test
    fun `morning before night shift shows today shift and next is tomorrow`() {
        val pat = pattern("NIGHT")
        val types = listOf(nightType())
        // 2 января, 10:00 — вчерашняя смена закончилась в 08:00, сегодняшняя начнётся в 20:00
        val now = LocalDateTime.of(2024, 1, 2, 10, 0)

        val status = CurrentShiftResolver.getTodayStatus(
            now, profileId, pat, emptyList(), types
        )

        assertNotNull(status.todayShift)
        assertEquals(LocalDate.of(2024, 1, 2), status.todayShift!!.date)
        assertFalse(status.isRunning)
        assertNotNull(status.nextShift)
        assertEquals(LocalDate.of(2024, 1, 3), status.nextShift!!.date)
    }

    @Test
    fun `running night shift is marked as running`() {
        val pat = pattern("NIGHT")
        val types = listOf(nightType())
        val now = LocalDateTime.of(2024, 1, 2, 2, 0)

        val status = CurrentShiftResolver.getTodayStatus(
            now, profileId, pat, emptyList(), types
        )

        assertTrue(status.isRunning)
        assertNotNull(status.todayShift)
        assertEquals(LocalDate.of(2024, 1, 1), status.todayShift!!.date)
        assertNotNull(status.nextShift)
        assertEquals(LocalDate.of(2024, 1, 2), status.nextShift!!.date)
    }

    @Test
    fun `next slot on same day is returned for multi slot day`() {
        val dayType = nightType().copy(
            id = 1,
            category = ShiftCategory.DAY,
            defaultStartTime = "08:00",
            defaultEndTime = "12:00"
        )
        val eveningType = nightType().copy(
            id = 3,
            category = ShiftCategory.PART_TIME,
            defaultStartTime = "14:00",
            defaultEndTime = "18:00"
        )
        val pat = pattern("OFF")
        val date = LocalDate.of(2024, 1, 2)
        val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
        val overrides = listOf(
            com.smenaday.app.core.model.domain.DayOverride(
                id = 1, profileId = profileId, dateUtc = dateUtc, sortOrder = 0,
                shiftTypeId = dayType.id, customStartTime = null,
                customEndTime = null, manualAlarmTime = null
            ),
            com.smenaday.app.core.model.domain.DayOverride(
                id = 2, profileId = profileId, dateUtc = dateUtc, sortOrder = 1,
                shiftTypeId = eveningType.id, customStartTime = null,
                customEndTime = null, manualAlarmTime = null
            )
        )
        val now = LocalDateTime.of(2024, 1, 2, 9, 0)

        val status = CurrentShiftResolver.getTodayStatus(
            now, profileId, pat, overrides, listOf(dayType, eveningType)
        )

        assertTrue(status.isRunning)
        assertEquals(LocalDateTime.of(2024, 1, 2, 8, 0), status.todayShift?.startDateTime())
        assertEquals(LocalDateTime.of(2024, 1, 2, 14, 0), status.nextShift?.startDateTime())
    }

    @Test
    fun `no working shifts returns nulls`() {
        val pat = pattern("OFF")
        val now = LocalDateTime.of(2024, 1, 2, 10, 0)

        val (current, next) = CurrentShiftResolver.getCurrentAndNext(
            now, profileId, pat, emptyList(), emptyList()
        )

        assertNull(current)
        assertNull(next)
    }
}
