package com.smenaday.app.core.domain

import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.CompletedSession
import com.smenaday.app.core.model.domain.DayEntry
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Тесты сравнения «план / факт» в статистике. */
class StatsPlanFactTest {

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

    private fun dayType(start: String = "08:00", end: String = "16:00") = ShiftType(
        id = 1,
        profileId = profileId,
        category = ShiftCategory.DAY,
        displayName = "День",
        color = "#000",
        defaultStartTime = start,
        defaultEndTime = end,
        payMethod = PayMethod.HOURLY,
        payAmount = 100.0,
        salaryNormHoursMonth = null,
        nightBonusType = NightBonusType.NONE,
        nightBonusValue = null,
        alarmMinutesBefore = 0,
        isPaid = true,
        paidFixedPerDay = false
    )

    private fun pattern(sequence: String = "DAY") = ShiftPattern(
        id = 1,
        profileId = profileId,
        anchorDateUtc = DateTimeConverters.localDateToUtcMillis(anchor),
        cycleLength = sequence.split(",").size,
        sequence = sequence
    )

    private fun entry(
        date: LocalDate,
        id: Long = 5,
        start: String? = null,
        end: String? = null,
        breakMinutes: Int? = null
    ) = DayEntry(
        id = id,
        profileId = profileId,
        dateUtc = DateTimeConverters.localDateToUtcMillis(date),
        sortOrder = 0,
        shiftTypeId = 1,
        customStartTime = start,
        customEndTime = end,
        manualAlarmTime = null,
        breakMinutes = breakMinutes
    )

    private fun session(
        date: LocalDate,
        entryId: Long?,
        plannedMinutes: Int,
        workedMinutes: Int
    ) = CompletedSession(
        dateUtc = DateTimeConverters.localDateToUtcMillis(date),
        shiftTypeId = 1,
        entryId = entryId,
        plannedMinutes = plannedMinutes,
        workedMinutes = workedMinutes
    )

    @Test
    fun `day with plan only falls back to fact equal plan`() {
        val result = StatsCalculator.calculatePlanFact(
            period = StatsPeriod(anchor, anchor.plusDays(1)),
            profile = profile(),
            shiftTypes = listOf(dayType()),
            pattern = pattern(),
            overrides = emptyList(),
            sessions = emptyList()
        )

        assertEquals(8.0, result.planHours, 0.001)
        assertEquals(8.0, result.factHours, 0.001)
        assertEquals(0.0, result.deltaHours, 0.001)
        assertEquals(1, result.planDays)
        assertEquals(1, result.factDays)
        assertEquals(0, result.deltaDays)

        assertEquals(1, result.categories.size)
        val category = result.categories.first()
        assertEquals(ShiftCategory.DAY, category.category)
        assertEquals(8.0, category.planHours, 0.001)
        assertEquals(8.0, category.factHours, 0.001)
    }

    @Test
    fun `day with timer session uses session worked minutes and planned snapshot`() {
        // Слот перезаписан таймером: 09:00–15:00 с перерывом 30 мин → 5.5 ч в day_entries.
        // План до перезаписи зафиксирован в сессии: 480 мин (8 ч).
        val entry = entry(anchor, start = "09:00", end = "15:00", breakMinutes = 30)
        val session = session(
            date = anchor,
            entryId = entry.id,
            plannedMinutes = 480,
            workedMinutes = 280
        )

        val result = StatsCalculator.calculatePlanFact(
            period = StatsPeriod(anchor, anchor.plusDays(1)),
            profile = profile(),
            shiftTypes = listOf(dayType()),
            pattern = pattern(),
            overrides = listOf(entry),
            sessions = listOf(session)
        )

        assertEquals(8.0, result.planHours, 0.001)
        assertEquals(280.0 / 60.0, result.factHours, 0.001)
        assertEquals(280.0 / 60.0 - 8.0, result.deltaHours, 0.001)
        assertEquals(1, result.planDays)
        assertEquals(1, result.factDays)

        val category = result.categories.single()
        assertEquals(8.0, category.planHours, 0.001)
        assertEquals(280.0 / 60.0, category.factHours, 0.001)
    }

    @Test
    fun `day without session keeps plan as fact next to day with session`() {
        // Два дня: первый — только план (fallback), второй — завершённая сессия.
        val entry = entry(anchor.plusDays(1), id = 6, start = "09:00", end = "15:00", breakMinutes = 30)
        val session = session(
            date = anchor.plusDays(1),
            entryId = entry.id,
            plannedMinutes = 480,
            workedMinutes = 270
        )

        val result = StatsCalculator.calculatePlanFact(
            period = StatsPeriod(anchor, anchor.plusDays(2)),
            profile = profile(),
            shiftTypes = listOf(dayType()),
            pattern = pattern("DAY,DAY"),
            overrides = listOf(entry),
            sessions = listOf(session)
        )

        // План: 8 + 8 = 16 ч, факт: 8 (fallback) + 270/60 = 12.5 ч
        assertEquals(16.0, result.planHours, 0.001)
        assertEquals(8.0 + 270.0 / 60.0, result.factHours, 0.001)
        assertEquals(2, result.planDays)
        assertEquals(2, result.factDays)
        assertEquals(8.0 + 270.0 / 60.0 - 16.0, result.deltaHours, 0.001)
    }

    @Test
    fun `empty period gives zero plan fact`() {
        val result = StatsCalculator.calculatePlanFact(
            period = StatsPeriod(anchor, anchor),
            profile = profile(),
            shiftTypes = listOf(dayType()),
            pattern = pattern(),
            overrides = emptyList(),
            sessions = emptyList()
        )

        assertEquals(0.0, result.planHours, 0.001)
        assertEquals(0.0, result.factHours, 0.001)
        assertEquals(0.0, result.deltaHours, 0.001)
        assertEquals(0, result.planDays)
        assertEquals(0, result.factDays)
        assertEquals(0, result.deltaDays)
        assertTrue(result.categories.isEmpty())
    }
}
