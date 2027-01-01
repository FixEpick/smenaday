package com.smenaday.app.core.domain

import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.DayEntry
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Проверки копирования дня (DayCopyHelper):
 * - все слоты дня (два штуки) переносятся на другую дату без потери полей;
 * - день без записей (только цикл) материализуется в слоты;
 * - расчёт целевых дат: +7 дней, текущая неделя (пн–вс), диапазон from–to.
 */
class DayCopyHelperTest {

    private val profileId = 1L
    private val source = LocalDate.of(2027, 1, 14) // четверг

    private val dayType = shiftType(id = 10, category = ShiftCategory.DAY)
    private val nightType = shiftType(id = 20, category = ShiftCategory.NIGHT)
    private val offType = shiftType(id = 30, category = ShiftCategory.OFF)
    private val shiftTypes = listOf(dayType, nightType, offType)

    private fun shiftType(id: Long, category: ShiftCategory) = ShiftType(
        id = id,
        profileId = profileId,
        category = category,
        displayName = "",
        color = "#FF0000",
        defaultStartTime = "08:00",
        defaultEndTime = "20:00",
        payMethod = PayMethod.HOURLY,
        payAmount = null,
        salaryNormHoursMonth = null,
        nightBonusType = NightBonusType.NONE,
        nightBonusValue = null,
        alarmMinutesBefore = 60,
        isPaid = true,
        paidFixedPerDay = false
    )

    private fun entry(
        sortOrder: Int,
        shiftTypeId: Long,
        date: LocalDate = source,
        customStart: String? = null,
        customEnd: String? = null,
        breakMinutes: Int? = null,
        customPay: Double? = null,
        alarm: String? = null
    ) = DayEntry(
        id = sortOrder + 100L,
        profileId = profileId,
        dateUtc = DateTimeConverters.localDateToUtcMillis(date),
        sortOrder = sortOrder,
        shiftTypeId = shiftTypeId,
        customStartTime = customStart,
        customEndTime = customEnd,
        manualAlarmTime = alarm,
        customPayAmount = customPay,
        breakMinutes = breakMinutes
    )

    private fun emptyPlan(date: LocalDate) = DayPlan(
        date = date,
        entries = listOf(
            EffectiveDay(
                date = date,
                category = ShiftCategory.DAY,
                shiftTypeId = null,
                startTime = null,
                endTime = null,
                isOvernight = false
            )
        )
    )

    @Test
    fun `two slots copied to another date keep all fields`() {
        val sourceEntries = listOf(
            entry(0, shiftTypeId = dayType.id, customStart = "09:00", customEnd = "18:00"),
            entry(
                sortOrder = 1,
                shiftTypeId = nightType.id,
                breakMinutes = 30,
                customPay = 1500.0,
                alarm = "19:15"
            )
        )

        val slots = DayCopyHelper.slotsToCopy(
            profileId = profileId,
            sourceEntries = sourceEntries,
            plan = emptyPlan(source),
            shiftTypes = shiftTypes
        )
        val target = LocalDate.of(2027, 1, 15)
        val copied = DayCopyHelper.materialize(slots, target)

        assertEquals(2, copied.size)
        assertEquals(DateTimeConverters.localDateToUtcMillis(target), copied[0].dateUtc)
        assertEquals(DateTimeConverters.localDateToUtcMillis(target), copied[1].dateUtc)
        // id сброшен — на цели создаются новые записи
        assertEquals(listOf(0L, 0L), copied.map { it.id })
        // слот 1: день со своим временем, без потери полей
        assertEquals(dayType.id, copied[0].shiftTypeId)
        assertEquals(0, copied[0].sortOrder)
        assertEquals("09:00", copied[0].customStartTime)
        assertEquals("18:00", copied[0].customEndTime)
        // слот 2: ночь с перерывом, своей оплатой и будильником
        assertEquals(nightType.id, copied[1].shiftTypeId)
        assertEquals(1, copied[1].sortOrder)
        assertEquals(30, copied[1].breakMinutes)
        assertEquals(1500.0, copied[1].customPayAmount!!, 0.0)
        assertEquals("19:15", copied[1].manualAlarmTime)
    }

    @Test
    fun `cycle only day is materialized into slots`() {
        val pattern = ShiftPattern(
            id = 1,
            profileId = profileId,
            anchorDateUtc = DateTimeConverters.localDateToUtcMillis(source),
            cycleLength = 2,
            sequence = "DAY,OFF"
        )
        val plan = ShiftCalculator.getDayPlan(
            profileId = profileId,
            date = source,
            pattern = pattern,
            overrides = emptyList(),
            shiftTypes = shiftTypes
        )

        val slots = DayCopyHelper.slotsToCopy(
            profileId = profileId,
            sourceEntries = emptyList(),
            plan = plan,
            shiftTypes = shiftTypes
        )

        assertEquals(1, slots.size)
        assertEquals(dayType.id, slots[0].shiftTypeId)
        // Время по умолчанию типа смены: кастомных значений не пишем
        assertEquals(null, slots[0].customStartTime)
        assertEquals(null, slots[0].customEndTime)
        assertEquals(null, slots[0].breakMinutes)
    }

    @Test
    fun `cycle day off is materialized with off shift type`() {
        val offDay = source.plusDays(1)
        val pattern = ShiftPattern(
            id = 1,
            profileId = profileId,
            anchorDateUtc = DateTimeConverters.localDateToUtcMillis(source),
            cycleLength = 2,
            sequence = "DAY,OFF"
        )
        val plan = ShiftCalculator.getDayPlan(
            profileId = profileId,
            date = offDay,
            pattern = pattern,
            overrides = emptyList(),
            shiftTypes = shiftTypes
        )

        val slots = DayCopyHelper.slotsToCopy(
            profileId = profileId,
            sourceEntries = emptyList(),
            plan = plan,
            shiftTypes = shiftTypes
        )

        assertEquals(1, slots.size)
        assertEquals(offType.id, slots[0].shiftTypeId)
    }

    @Test
    fun `next seven days exclude source date`() {
        val targets = DayCopyHelper.targetDates(source, CopyDayTarget.NEXT_7_DAYS)

        assertEquals(7, targets.size)
        assertEquals(source.plusDays(1), targets.first())
        assertEquals(source.plusDays(7), targets.last())
        assertTrue(source !in targets)
    }

    @Test
    fun `this week is monday to sunday excluding source`() {
        val targets = DayCopyHelper.targetDates(source, CopyDayTarget.THIS_WEEK)

        assertEquals(6, targets.size)
        assertEquals(LocalDate.of(2027, 1, 11), targets.first()) // понедельник
        assertEquals(LocalDate.of(2027, 1, 17), targets.last())  // воскресенье
        assertTrue(source !in targets)
    }

    @Test
    fun `date range is normalized and excludes source`() {
        val from = LocalDate.of(2027, 1, 10)
        val to = LocalDate.of(2027, 1, 16)

        val direct = DayCopyHelper.targetDates(source, CopyDayTarget.DATE_RANGE, from, to)
        val reversed = DayCopyHelper.targetDates(source, CopyDayTarget.DATE_RANGE, to, from)

        assertEquals(direct, reversed)
        assertEquals(6, direct.size) // 7 дней диапазона минус исходный день
        assertTrue(source !in direct)
        assertEquals(from, direct.first())
        assertEquals(to, direct.last())
    }

    @Test
    fun `date range longer than limit is truncated`() {
        val from = LocalDate.of(2027, 1, 1)
        val to = from.plusDays(1000)

        val targets = DayCopyHelper.targetDates(source, CopyDayTarget.DATE_RANGE, from, to)

        // MAX_RANGE_DAYS дней минус исходный день (он внутри диапазона)
        assertEquals(DayCopyHelper.MAX_RANGE_DAYS - 1, targets.size)
    }

    @Test
    fun `date range without bounds returns empty list`() {
        assertTrue(
            DayCopyHelper.targetDates(source, CopyDayTarget.DATE_RANGE).isEmpty()
        )
    }
}
