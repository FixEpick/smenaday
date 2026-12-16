package com.smenaday.app.core.domain

import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.TaxDisplayMode
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ProfileSettings
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StatsCalculatorTest {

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

    private fun settings(taxPercent: Double = 13.0) = ProfileSettings(
        currencySymbol = "₽",
        taxPercent = taxPercent,
        taxDisplayMode = TaxDisplayMode.NET,
        hourPrecision = HourPrecision.MIN,
        nightIntervalStart = "22:00",
        nightIntervalEnd = "06:00"
    )

    private fun shiftType(
        id: Long,
        category: ShiftCategory,
        start: String?,
        end: String?,
        payMethod: PayMethod = PayMethod.NONE,
        payAmount: Double? = null,
        nightBonusType: NightBonusType = NightBonusType.NONE,
        nightBonusValue: Double? = null,
        isPaid: Boolean = false
    ) = ShiftType(
        id = id,
        profileId = profileId,
        category = category,
        displayName = category.name,
        color = "#000",
        defaultStartTime = start,
        defaultEndTime = end,
        payMethod = payMethod,
        payAmount = payAmount,
        salaryNormHoursMonth = null,
        nightBonusType = nightBonusType,
        nightBonusValue = nightBonusValue,
        alarmMinutesBefore = 0,
        isPaid = isPaid,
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
    fun `night shift 20-08 with night interval 22-06 gives 8 night hours`() {
        val pat = pattern(1, "NIGHT")
        val night = shiftType(1, ShiftCategory.NIGHT, "20:00", "08:00")
        val period = StatsPeriod(
            LocalDate.of(2024, 1, 1),
            LocalDate.of(2024, 1, 2)
        )

        val result = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = listOf(night),
            pattern = pat,
            overrides = emptyList(),
            settings = settings()
        )

        assertEquals(12.0, result.totalHours, 0.001)
        assertEquals(1, result.totalShifts)
        assertEquals(8.0, result.nightHours, 0.001)
    }

    @Test
    fun `salary 50000 with 160 hours and 13 percent tax gives 43500 net`() {
        // 28 дней, цикл 5/2 -> 20 рабочих дней x 8ч = 160ч, норма = 160ч -> без переработки
        val pat = pattern(7, "DAY,DAY,DAY,DAY,DAY,OFF,OFF")
        val day = shiftType(
            id = 1,
            category = ShiftCategory.DAY,
            start = "08:00",
            end = "16:00",
            payMethod = PayMethod.SALARY,
            payAmount = 50000.0,
            isPaid = true
        )
        val period = StatsPeriod(
            LocalDate.of(2024, 1, 1),
            LocalDate.of(2024, 1, 29)
        )

        val result = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = listOf(day),
            pattern = pat,
            overrides = emptyList(),
            settings = settings(taxPercent = 13.0)
        )

        assertEquals(160.0, result.totalHours, 0.001)
        assertEquals(20, result.totalShifts)
        assertEquals(0.0, result.overtimeHours, 0.001)
        assertEquals(50000.0, result.basePay, 0.001)
        assertEquals(50000.0, result.grossPay, 0.001)
        assertEquals(6500.0, result.tax, 0.001)
        assertEquals(43500.0, result.netPay, 0.001)
    }

    @Test
    fun `hourly pay plus night percent bonus`() {
        // Одна ночная смена за месяц (31-дневный цикл: NIGHT + 30 OFF),
        // чтобы totalHours не превышал месячную норму и не было переработки.
        val pat = pattern(31, "NIGHT," + List(30) { "OFF" }.joinToString(","))
        val night = shiftType(
            id = 1,
            category = ShiftCategory.NIGHT,
            start = "20:00",
            end = "08:00",
            payMethod = PayMethod.HOURLY,
            payAmount = 100.0,
            nightBonusType = NightBonusType.PERCENT,
            nightBonusValue = 50.0
        )
        val period = StatsPeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 2, 1))

        val result = StatsCalculator.calculateStats(
            period, profile(), listOf(night), pat, emptyList(), settings(taxPercent = 0.0)
        )

        // 12 часов * 100 = 1200 base; ночных 8ч -> бонус 50% от 1200 = 600
        assertEquals(1, result.totalShifts)
        assertEquals(1200.0, result.basePay, 0.001)
        assertEquals(600.0, result.nightPay, 0.001)
        assertEquals(1800.0, result.grossPay, 0.001)
    }

    @Test
    fun `full night shift counts all hours as night`() {
        val pat = pattern(1, "NIGHT")
        val night = shiftType(1, ShiftCategory.NIGHT, "20:00", "08:00")
            .copy(isFullNightShift = true)
        val period = StatsPeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 2))

        val result = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = listOf(night),
            pattern = pat,
            overrides = emptyList(),
            settings = settings()
        )

        assertEquals(12.0, result.totalHours, 0.001)
        assertEquals(12.0, result.nightHours, 0.001)
    }

    @Test
    fun `salary derived shift costs salary divided by main shifts in month`() {
        // Январь 2024: цикл DAY/OFF -> 16 смен «День»
        val pat = pattern(2, "DAY,OFF")
        val day = shiftType(1, ShiftCategory.DAY, "08:00", "20:00")
        val partTime = shiftType(3, ShiftCategory.PART_TIME, "10:00", "14:00")
            .copy(isSalaryDerived = true)
        val overrideDate = LocalDate.of(2024, 1, 2)
        val override = com.smenaday.app.core.model.domain.DayOverride(
            profileId = profileId,
            dateUtc = DateTimeConverters.localDateToUtcMillis(overrideDate),
            shiftTypeId = 3,
            customStartTime = null,
            customEndTime = null,
            manualAlarmTime = null
        )
        val period = StatsPeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 2, 1))
        val salarySettings = settings().copy(
            monthlySalary = 100_000.0,
            salaryShiftTypeIds = "1"
        )

        val result = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = listOf(day, partTime),
            pattern = pat,
            overrides = listOf(override),
            settings = salarySettings
        )

        // 100 000 / 16 основных смен = 6 250 за смену «Подработка»
        assertEquals(6250.0, result.basePay, 0.001)
        assertEquals(1, result.totalShifts - 16)
    }
}
