package com.smenaday.app.core.domain

import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StatsPeriodsTest {

    private val profileId = 1L

    private fun period(
        type: StatsPeriodType,
        anchor: LocalDate,
        from: LocalDate? = null,
        to: LocalDate? = null
    ): StatsPeriod = StatsPeriods.periodOf(
        StatsPeriodSelection(
            type = type,
            anchorDate = anchor,
            customFrom = from,
            customTo = to
        )
    )

    private fun assertPeriod(
        actual: StatsPeriod,
        start: LocalDate,
        endExclusive: LocalDate
    ) {
        assertEquals(start, actual.startDate)
        assertEquals(endExclusive, actual.endDateExclusive)
    }

    // ---------- Неделя ----------

    @Test
    fun `week starts on monday and ends next monday`() {
        // Воскресенье 7 января 2024 → неделя 1–7 января
        assertPeriod(
            period(StatsPeriodType.WEEK, LocalDate.of(2024, 1, 7)),
            LocalDate.of(2024, 1, 1),
            LocalDate.of(2024, 1, 8)
        )
    }

    @Test
    fun `monday anchor returns same monday`() {
        assertPeriod(
            period(StatsPeriodType.WEEK, LocalDate.of(2024, 1, 1)),
            LocalDate.of(2024, 1, 1),
            LocalDate.of(2024, 1, 8)
        )
    }

    @Test
    fun `week crossing month and year boundaries`() {
        // Вторник 31 декабря 2024 → понедельник 30 декабря 2024
        assertPeriod(
            period(StatsPeriodType.WEEK, LocalDate.of(2024, 12, 31)),
            LocalDate.of(2024, 12, 30),
            LocalDate.of(2025, 1, 6)
        )
        // Среда 29 января 2025 → неделя пересекает февраль
        assertPeriod(
            period(StatsPeriodType.WEEK, LocalDate.of(2025, 1, 29)),
            LocalDate.of(2025, 1, 27),
            LocalDate.of(2025, 2, 3)
        )
    }

    // ---------- 1–15 ----------

    @Test
    fun `first half of 31-day month is 1 to 15 inclusive`() {
        val p = period(StatsPeriodType.HALF_MONTH_1, LocalDate.of(2025, 3, 20))
        assertPeriod(p, LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 16))
    }

    @Test
    fun `first half of february leap and non-leap year`() {
        assertPeriod(
            period(StatsPeriodType.HALF_MONTH_1, LocalDate.of(2024, 2, 10)),
            LocalDate.of(2024, 2, 1),
            LocalDate.of(2024, 2, 16)
        )
        assertPeriod(
            period(StatsPeriodType.HALF_MONTH_1, LocalDate.of(2025, 2, 10)),
            LocalDate.of(2025, 2, 1),
            LocalDate.of(2025, 2, 16)
        )
    }

    // ---------- 16–конец месяца ----------

    @Test
    fun `second half of 31-day month is 16 to end`() {
        assertPeriod(
            period(StatsPeriodType.HALF_MONTH_2, LocalDate.of(2025, 3, 5)),
            LocalDate.of(2025, 3, 16),
            LocalDate.of(2025, 4, 1)
        )
    }

    @Test
    fun `second half of 30-day month ends on first of next month`() {
        assertPeriod(
            period(StatsPeriodType.HALF_MONTH_2, LocalDate.of(2025, 4, 1)),
            LocalDate.of(2025, 4, 16),
            LocalDate.of(2025, 5, 1)
        )
    }

    @Test
    fun `second half of february includes leap day`() {
        val leap = period(StatsPeriodType.HALF_MONTH_2, LocalDate.of(2024, 2, 1))
        assertPeriod(leap, LocalDate.of(2024, 2, 16), LocalDate.of(2024, 3, 1))
        assertEquals(14L, java.time.temporal.ChronoUnit.DAYS.between(leap.startDate, leap.endDateExclusive))

        val nonLeap = period(StatsPeriodType.HALF_MONTH_2, LocalDate.of(2025, 2, 1))
        assertPeriod(nonLeap, LocalDate.of(2025, 2, 16), LocalDate.of(2025, 3, 1))
        assertEquals(13L, java.time.temporal.ChronoUnit.DAYS.between(nonLeap.startDate, nonLeap.endDateExclusive))
    }

    @Test
    fun `second half of december ends on first of next year`() {
        assertPeriod(
            period(StatsPeriodType.HALF_MONTH_2, LocalDate.of(2024, 12, 20)),
            LocalDate.of(2024, 12, 16),
            LocalDate.of(2025, 1, 1)
        )
    }

    // ---------- Месяц и год ----------

    @Test
    fun `month and year periods`() {
        assertPeriod(
            period(StatsPeriodType.MONTH, LocalDate.of(2024, 2, 29)),
            LocalDate.of(2024, 2, 1),
            LocalDate.of(2024, 3, 1)
        )
        assertPeriod(
            period(StatsPeriodType.YEAR, LocalDate.of(2024, 6, 15)),
            LocalDate.of(2024, 1, 1),
            LocalDate.of(2025, 1, 1)
        )
    }

    // ---------- Произвольный диапазон ----------

    @Test
    fun `custom range end date is inclusive`() {
        assertPeriod(
            period(
                StatsPeriodType.CUSTOM,
                LocalDate.of(2025, 1, 1),
                from = LocalDate.of(2025, 1, 10),
                to = LocalDate.of(2025, 1, 20)
            ),
            LocalDate.of(2025, 1, 10),
            LocalDate.of(2025, 1, 21)
        )
    }

    @Test
    fun `custom range swaps reversed bounds and handles single day`() {
        assertPeriod(
            period(
                StatsPeriodType.CUSTOM,
                LocalDate.of(2025, 1, 1),
                from = LocalDate.of(2025, 2, 5),
                to = LocalDate.of(2025, 2, 1)
            ),
            LocalDate.of(2025, 2, 1),
            LocalDate.of(2025, 2, 6)
        )
        assertPeriod(
            period(
                StatsPeriodType.CUSTOM,
                LocalDate.of(2025, 1, 1),
                from = LocalDate.of(2025, 2, 5),
                to = LocalDate.of(2025, 2, 5)
            ),
            LocalDate.of(2025, 2, 5),
            LocalDate.of(2025, 2, 6)
        )
    }

    // ---------- Навигация ----------

    @Test
    fun `navigation shifts by selected period type`() {
        val week = StatsPeriodSelection(StatsPeriodType.WEEK, LocalDate.of(2024, 1, 10))
        assertEquals(
            LocalDate.of(2024, 1, 3),
            StatsPeriods.shift(week, -1).anchorDate
        )
        assertEquals(
            LocalDate.of(2024, 1, 17),
            StatsPeriods.shift(week, 1).anchorDate
        )

        val half1 = StatsPeriodSelection(StatsPeriodType.HALF_MONTH_1, LocalDate.of(2024, 1, 10))
        assertEquals(
            LocalDate.of(2023, 12, 10),
            StatsPeriods.shift(half1, -1).anchorDate
        )
        assertEquals(
            LocalDate.of(2024, 2, 10),
            StatsPeriods.shift(half1, 1).anchorDate
        )

        val half2 = StatsPeriodSelection(StatsPeriodType.HALF_MONTH_2, LocalDate.of(2024, 1, 20))
        assertEquals(
            LocalDate.of(2023, 12, 20),
            StatsPeriods.shift(half2, -1).anchorDate
        )
        assertEquals(
            LocalDate.of(2024, 2, 20),
            StatsPeriods.shift(half2, 1).anchorDate
        )

        val month = StatsPeriodSelection(StatsPeriodType.MONTH, LocalDate.of(2024, 1, 15))
        assertEquals(
            LocalDate.of(2023, 12, 15),
            StatsPeriods.shift(month, -1).anchorDate
        )
        assertEquals(
            LocalDate.of(2024, 2, 15),
            StatsPeriods.shift(month, 1).anchorDate
        )

        val year = StatsPeriodSelection(StatsPeriodType.YEAR, LocalDate.of(2024, 6, 1))
        assertEquals(
            LocalDate.of(2023, 6, 1),
            StatsPeriods.shift(year, -1).anchorDate
        )
        assertEquals(
            LocalDate.of(2025, 6, 1),
            StatsPeriods.shift(year, 1).anchorDate
        )
    }

    @Test
    fun `custom navigation shifts range by its length`() {
        val custom = StatsPeriodSelection(
            type = StatsPeriodType.CUSTOM,
            anchorDate = LocalDate.of(2025, 1, 1),
            customFrom = LocalDate.of(2025, 1, 10),
            customTo = LocalDate.of(2025, 1, 14)
        )
        val next = StatsPeriods.shift(custom, 1)
        assertEquals(LocalDate.of(2025, 1, 15), next.customFrom)
        assertEquals(LocalDate.of(2025, 1, 19), next.customTo)

        assertEquals(LocalDate.of(2025, 1, 15), next.anchorDate)

        val prev = StatsPeriods.shift(custom, -1)
        assertEquals(LocalDate.of(2025, 1, 5), prev.customFrom)
        assertEquals(LocalDate.of(2025, 1, 9), prev.customTo)
        assertEquals(LocalDate.of(2025, 1, 5), prev.anchorDate)
    }

    // ---------- Границы через StatsCalculator ----------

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

    private fun pattern(sequence: String) = ShiftPattern(
        id = 1,
        profileId = profileId,
        anchorDateUtc = DateTimeConverters.localDateToUtcMillis(LocalDate.of(2024, 1, 1)),
        cycleLength = sequence.split(',').size,
        sequence = sequence
    )

    private fun dayType() = ShiftType(
        id = 1,
        profileId = profileId,
        category = ShiftCategory.DAY,
        displayName = "День",
        color = "#000",
        defaultStartTime = "09:00",
        defaultEndTime = "17:00",
        payMethod = PayMethod.FIXED_PER_SHIFT,
        payAmount = 1000.0,
        salaryNormHoursMonth = null,
        nightBonusType = NightBonusType.NONE,
        nightBonusValue = null,
        alarmMinutesBefore = 0,
        isPaid = false,
        paidFixedPerDay = false
    )

    private fun calculate(period: StatsPeriod, sequence: String = "DAY"): StatsResult =
        StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = listOf(dayType()),
            pattern = pattern(sequence),
            overrides = emptyList(),
            settings = null
        )

    @Test
    fun `calculator counts only days of first half`() {
        val result = calculate(
            period(StatsPeriodType.HALF_MONTH_1, LocalDate.of(2025, 3, 25))
        )
        assertEquals(15, result.totalShifts)
        assertEquals(120.0, result.totalHours, 0.001)
        assertEquals(15000.0, result.basePay, 0.001)
    }

    @Test
    fun `calculator counts only days of second half including month end`() {
        val march = calculate(
            period(StatsPeriodType.HALF_MONTH_2, LocalDate.of(2025, 3, 1))
        )
        assertEquals(16, march.totalShifts)
        assertEquals(128.0, march.totalHours, 0.001)

        val februaryLeap = calculate(
            period(StatsPeriodType.HALF_MONTH_2, LocalDate.of(2024, 2, 1))
        )
        assertEquals(14, februaryLeap.totalShifts)

        val february = calculate(
            period(StatsPeriodType.HALF_MONTH_2, LocalDate.of(2025, 2, 1))
        )
        assertEquals(13, february.totalShifts)
    }

    @Test
    fun `calculator counts exactly seven days of week`() {
        val result = calculate(
            period(StatsPeriodType.WEEK, LocalDate.of(2024, 1, 4))
        )
        assertEquals(7, result.totalShifts)
        assertEquals(56.0, result.totalHours, 0.001)
    }

    @Test
    fun `calculator returns zeros on empty period`() {
        val result = calculate(
            period(StatsPeriodType.WEEK, LocalDate.of(2024, 1, 4)),
            sequence = "OFF"
        )
        assertEquals(0, result.totalShifts)
        assertEquals(0.0, result.totalHours, 0.001)
        assertEquals(0.0, result.grossPay, 0.001)
        assertEquals(0.0, result.netPay, 0.001)
    }
}
