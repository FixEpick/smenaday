package com.smenaday.app.core.domain

import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ShiftCalculatorTest {

    private val profileId = 1L
    private val anchor = LocalDate.of(2024, 1, 1)

    private fun profile() = Profile(
        id = profileId,
        externalId = "ext",
        name = "Me",
        isOwn = true,
        color = "#fff",
        createdAt = 0,
        updatedAt = 0,
        deviceId = "dev"
    )

    private fun shiftType(
        id: Long,
        category: ShiftCategory,
        start: String?,
        end: String?
    ) = ShiftType(
        id = id,
        profileId = profileId,
        category = category,
        displayName = category.name,
        color = "#000",
        defaultStartTime = start,
        defaultEndTime = end,
        payMethod = PayMethod.NONE,
        payAmount = null,
        salaryNormHoursMonth = null,
        nightBonusType = NightBonusType.NONE,
        nightBonusValue = null,
        alarmMinutesBefore = 0,
        isPaid = false,
        paidFixedPerDay = false
    )

    private fun pattern(cycleLength: Int, sequence: String) = ShiftPattern(
        id = 1,
        profileId = profileId,
        anchorDateUtc = DateTimeConverters.localDateToUtcMillis(anchor),
        cycleLength = cycleLength,
        sequence = sequence
    )

    @Test
    fun `cycle pattern resolves categories by day offset`() {
        // Паттерн 2/2+: DAY,DAY,NIGHT,OFF,OFF — якорь 1 января = DAY
        val pat = pattern(5, "DAY,DAY,NIGHT,OFF,OFF")
        val types = listOf(
            shiftType(1, ShiftCategory.DAY, "08:00", "16:00"),
            shiftType(2, ShiftCategory.NIGHT, "20:00", "08:00")
        )

        fun day(monthDay: Int) = LocalDate.of(2024, 1, monthDay)

        val jan1 = ShiftCalculator.getEffectiveDay(profileId, day(1), pat, emptyList(), types)
        val jan2 = ShiftCalculator.getEffectiveDay(profileId, day(2), pat, emptyList(), types)
        val jan3 = ShiftCalculator.getEffectiveDay(profileId, day(3), pat, emptyList(), types)
        val jan4 = ShiftCalculator.getEffectiveDay(profileId, day(4), pat, emptyList(), types)
        val jan5 = ShiftCalculator.getEffectiveDay(profileId, day(5), pat, emptyList(), types)

        assertEquals(ShiftCategory.DAY, jan1.category)
        assertEquals(ShiftCategory.DAY, jan2.category)
        assertEquals(ShiftCategory.NIGHT, jan3.category)
        assertTrue(jan3.isOvernight)
        assertEquals(ShiftCategory.OFF, jan4.category)
        assertEquals(ShiftCategory.OFF, jan5.category)
        assertFalse(jan1.isOvernight)
    }

    @Test
    fun `day override wins over pattern`() {
        val pat = pattern(5, "DAY,DAY,NIGHT,OFF,OFF")
        val vacation = shiftType(3, ShiftCategory.VACATION, null, null)
        val types = listOf(
            shiftType(1, ShiftCategory.DAY, "08:00", "16:00"),
            vacation
        )
        val jan2 = LocalDate.of(2024, 1, 2)
        val overrides = listOf(
            DayOverride(
                id = 1,
                profileId = profileId,
                dateUtc = DateTimeConverters.localDateToUtcMillis(jan2),
                shiftTypeId = 3,
                customStartTime = null,
                customEndTime = null,
                manualAlarmTime = null
            )
        )

        val eff = ShiftCalculator.getEffectiveDay(profileId, jan2, pat, overrides, types)
        assertEquals(ShiftCategory.VACATION, eff.category)
        assertEquals(3L, eff.shiftTypeId)
    }

    @Test
    fun `override custom times are applied`() {
        val pat = pattern(1, "DAY")
        val dayType = shiftType(1, ShiftCategory.DAY, "08:00", "16:00")
        val date = LocalDate.of(2024, 1, 10)
        val overrides = listOf(
            DayOverride(
                id = 1,
                profileId = profileId,
                dateUtc = DateTimeConverters.localDateToUtcMillis(date),
                shiftTypeId = 1,
                customStartTime = "10:00",
                customEndTime = "18:00",
                manualAlarmTime = null
            )
        )

        val eff = ShiftCalculator.getEffectiveDay(profileId, date, pat, overrides, listOf(dayType))
        assertEquals(java.time.LocalTime.of(10, 0), eff.startTime)
        assertEquals(java.time.LocalTime.of(18, 0), eff.endTime)
        assertFalse(eff.isOvernight)
    }

    @Test
    fun `entries replace cycle and are sorted by sortOrder`() {
        val pat = pattern(1, "OFF")
        val dayType = shiftType(1, ShiftCategory.DAY, "08:00", "12:00")
        val nightType = shiftType(2, ShiftCategory.NIGHT, "20:00", "23:00")
        val date = LocalDate.of(2024, 1, 10)
        val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
        val entries = listOf(
            DayOverride(
                id = 2, profileId = profileId, dateUtc = dateUtc, sortOrder = 1,
                shiftTypeId = nightType.id, customStartTime = null,
                customEndTime = null, manualAlarmTime = null
            ),
            DayOverride(
                id = 1, profileId = profileId, dateUtc = dateUtc, sortOrder = 0,
                shiftTypeId = dayType.id, customStartTime = null,
                customEndTime = null, manualAlarmTime = null
            )
        )

        val plan = ShiftCalculator.getDayPlan(
            profileId, date, pat, entries, listOf(dayType, nightType)
        )

        assertEquals(2, plan.entries.size)
        assertEquals(ShiftCategory.DAY, plan.entries[0].category)
        assertEquals(ShiftCategory.NIGHT, plan.entries[1].category)
        assertEquals(1L, plan.entries[0].entryId)
        assertEquals(2L, plan.entries[1].entryId)
        assertEquals(2, plan.workingSlotCount)
    }

    @Test
    fun `utc millis roundtrip`() {
        val date = LocalDate.of(2024, 3, 15)
        assertEquals(date, DateTimeConverters.utcMillisToLocalDate(DateTimeConverters.localDateToUtcMillis(date)))
    }
}
