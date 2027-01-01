package com.smenaday.app.core.domain

import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.PayMode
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
        isPaid: Boolean = false,
        defaultBreakMinutes: Int = 0,
        isFullNightShift: Boolean = false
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
        paidFixedPerDay = false,
        defaultBreakMinutes = defaultBreakMinutes,
        isFullNightShift = isFullNightShift
    )

    private fun pattern(cycleLength: Int, sequence: String) = ShiftPattern(
        id = 1,
        profileId = profileId,
        anchorDateUtc = DateTimeConverters.localDateToUtcMillis(anchor),
        cycleLength = cycleLength,
        sequence = sequence
    )

    private fun override(date: LocalDate, shiftTypeId: Long) =
        com.smenaday.app.core.model.domain.DayOverride(
            profileId = profileId,
            dateUtc = DateTimeConverters.localDateToUtcMillis(date),
            shiftTypeId = shiftTypeId,
            customStartTime = null,
            customEndTime = null,
            manualAlarmTime = null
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
    fun `overtime counts only part-time shifts not day shifts on rest days`() {
        // Цикл DAY,OFF,OFF. Две подработки (12ч каждая) + смена «День» на выходной.
        // В переработку идут только подработки — 24 часа, а не 36.
        val pat = pattern(3, "DAY,OFF,OFF")
        val day = shiftType(1, ShiftCategory.DAY, "08:00", "20:00")
        val partTime = shiftType(2, ShiftCategory.PART_TIME, "08:00", "20:00")
        fun override(date: LocalDate, typeId: Long) =
            com.smenaday.app.core.model.domain.DayOverride(
                profileId = profileId,
                dateUtc = DateTimeConverters.localDateToUtcMillis(date),
                shiftTypeId = typeId,
                customStartTime = null,
                customEndTime = null,
                manualAlarmTime = null
            )
        val overrides = listOf(
            override(LocalDate.of(2024, 1, 2), 2),
            override(LocalDate.of(2024, 1, 3), 2),
            override(LocalDate.of(2024, 1, 5), 1)
        )
        val period = StatsPeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 7))

        val result = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = listOf(day, partTime),
            pattern = pat,
            overrides = overrides,
            settings = settings()
        )

        assertEquals(24.0, result.overtimeHours, 0.001)
        assertEquals(60.0, result.totalHours, 0.001)
        assertEquals(5, result.totalShifts)
    }

    @Test
    fun `nine full night shifts give 108 night hours`() {
        // Ночная смена 20:00–08:00 с флагом «полная ночная смена»: 9 смен x 12ч.
        val pat = pattern(1, "NIGHT")
        val night = shiftType(1, ShiftCategory.NIGHT, "20:00", "08:00")
            .copy(isFullNightShift = true)
        val period = StatsPeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 10))

        val result = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = listOf(night),
            pattern = pat,
            overrides = emptyList(),
            settings = settings()
        )

        assertEquals(9, result.totalShifts)
        assertEquals(108.0, result.totalHours, 0.001)
        assertEquals(108.0, result.nightHours, 0.001)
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
    fun `nine night shifts two part-time and eight day shifts give 108 night hours`() {
        // Паттерн: 9 ночных + 8 дневных (цикл 17 дней), все смены по 12 часов.
        // Поверх двух ночных дней ставятся подработки (08:00–20:00) — это переработка.
        // Ожидаем: ночные = только 9 ночных смен x 12ч = 108 (подработки и день — 0),
        // переработка = 2 подработки x 12ч = 24.
        val night = shiftType(1, ShiftCategory.NIGHT, "20:00", "08:00")
            .copy(isFullNightShift = true)
        val day = shiftType(2, ShiftCategory.DAY, "08:00", "20:00")
        val partTime = shiftType(3, ShiftCategory.PART_TIME, "08:00", "20:00")
        val cycle = List(9) { "NIGHT" } + List(8) { "DAY" }
        val pat = pattern(cycle.size, cycle.joinToString(","))
        // Дни 18 и 19 цикла — снова NIGHT; заменяем их на подработки
        val overrides = listOf(
            override(LocalDate.of(2024, 1, 18), partTime.id),
            override(LocalDate.of(2024, 1, 19), partTime.id)
        )
        val period = StatsPeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 20))

        val result = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = listOf(night, day, partTime),
            pattern = pat,
            overrides = overrides,
            settings = settings()
        )

        assertEquals(19, result.totalShifts)
        assertEquals(19 * 12.0, result.totalHours, 0.001)
        assertEquals(108.0, result.nightHours, 0.001)
        assertEquals(24.0, result.overtimeHours, 0.001)
    }

    @Test
    fun `part-time shift without night flag gives zero night hours`() {
        val partTime = shiftType(3, ShiftCategory.PART_TIME, "20:00", "08:00")
        val pat = pattern(1, "OFF")
        val overrides = listOf(override(LocalDate.of(2024, 1, 1), partTime.id))
        val period = StatsPeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 2))

        val result = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = listOf(partTime),
            pattern = pat,
            overrides = overrides,
            settings = settings()
        )

        // Ночная смена без флага — только пересечение с 22:00–06:00 (8ч)
        assertEquals(12.0, result.totalHours, 0.001)
        assertEquals(8.0, result.nightHours, 0.001)
    }

    @Test
    fun `manually enabled full night flag is honored for non night category`() {
        // Пользователь сам включил «полную ночную смену» у подработки —
        // все её часы идут в ночные
        val partTime = shiftType(3, ShiftCategory.PART_TIME, "08:00", "20:00")
            .copy(isFullNightShift = true)
        val pat = pattern(1, "OFF")
        val overrides = listOf(override(LocalDate.of(2024, 1, 1), partTime.id))
        val period = StatsPeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 2))

        val result = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = listOf(partTime),
            pattern = pat,
            overrides = overrides,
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

    @Test
    fun `monthly fixed salary minus one shift keeps shift price and cuts pay by shift cost`() {
        // Оклад 132 000, паттерн 2/2 -> 16 окладных смен в январе 2024.
        // Одна смена заменена на «Выходной» (OFF): 15 смен x 8 250 = 123 750.
        val pat = pattern(2, "DAY,OFF")
        val day = shiftType(
            id = 1,
            category = ShiftCategory.DAY,
            start = "08:00",
            end = "20:00",
            payMethod = PayMethod.SALARY,
            payAmount = 132_000.0,
            isPaid = true
        )
        val off = shiftType(
            id = 2,
            category = ShiftCategory.OFF,
            start = null,
            end = null,
            payMethod = PayMethod.NONE,
            payAmount = null,
            isPaid = true
        )
        val types = listOf(day, off)
        val period = StatsPeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 2, 1))
        val salarySettings = settings(taxPercent = 0.0).copy(
            payMode = PayMode.MONTHLY_FIXED,
            monthlySalary = 132_000.0,
            salaryShiftTypeIds = "1"
        )

        val full = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = types,
            pattern = pat,
            overrides = emptyList(),
            settings = salarySettings
        )
        val withOff = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = types,
            pattern = pat,
            overrides = listOf(override(LocalDate.of(2024, 1, 1), off.id)),
            settings = salarySettings
        )

        // Плановая цена смены не растёт при снятой смене
        assertEquals(
            8250.0,
            StatsCalculator.fixedSalaryShiftCost(period, profile(), types, pat, salarySettings),
            0.001
        )
        assertEquals(16, full.totalShifts)
        assertEquals(132_000.0, full.basePay, 0.001)
        assertEquals(15, withOff.totalShifts)
        assertEquals(123_750.0, withOff.basePay, 0.001)
        assertEquals(123_750.0, withOff.netPay, 0.001)
        // «На руки» уменьшилось ровно на стоимость одной смены
        assertEquals(8250.0, full.netPay - withOff.netPay, 0.001)
    }

    @Test
    fun `breakMinutes reduces total hours and hourly pay but not night hours`() {
        val nightShift = shiftType(
            id = 1,
            category = ShiftCategory.NIGHT,
            start = "20:00",
            end = "08:00",
            payMethod = PayMethod.HOURLY,
            payAmount = 100.0,
            defaultBreakMinutes = 60,
            isFullNightShift = true
        )
        val types = listOf(nightShift)
        val pat = ShiftPattern(1, profileId, DateTimeConverters.localDateToUtcMillis(anchor), 1, "NIGHT")
        val period = StatsPeriod(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 2))

        val result = StatsCalculator.calculateStats(
            period = period,
            profile = profile(),
            shiftTypes = types,
            pattern = pat,
            overrides = emptyList(),
            settings = settings(taxPercent = 0.0)
        )

        assertEquals(11.0, result.totalHours, 0.001)
        assertEquals(12.0, result.nightHours, 0.001)
        assertEquals(1100.0, result.basePay, 0.001)
    }

    @Test
    fun `two slots in one day sum hours and pay`() {
        val pat = pattern(1, "OFF")
        val day = shiftType(
            id = 1,
            category = ShiftCategory.DAY,
            start = "08:00",
            end = "12:00",
            payMethod = PayMethod.HOURLY,
            payAmount = 100.0
        )
        val evening = shiftType(
            id = 2,
            category = ShiftCategory.PART_TIME,
            start = "14:00",
            end = "18:00",
            payMethod = PayMethod.HOURLY,
            payAmount = 200.0
        )
        val date = LocalDate.of(2024, 1, 1)
        val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
        val entries = listOf(
            com.smenaday.app.core.model.domain.DayOverride(
                id = 1, profileId = profileId, dateUtc = dateUtc, sortOrder = 0,
                shiftTypeId = day.id, customStartTime = null,
                customEndTime = null, manualAlarmTime = null
            ),
            com.smenaday.app.core.model.domain.DayOverride(
                id = 2, profileId = profileId, dateUtc = dateUtc, sortOrder = 1,
                shiftTypeId = evening.id, customStartTime = null,
                customEndTime = null, manualAlarmTime = null, breakMinutes = 30
            )
        )

        val result = StatsCalculator.calculateStats(
            period = StatsPeriod(date, date.plusDays(1)),
            profile = profile(),
            shiftTypes = listOf(day, evening),
            pattern = pat,
            overrides = entries,
            settings = settings(taxPercent = 0.0)
        )

        assertEquals(2, result.totalShifts)
        assertEquals(7.5, result.totalHours, 0.001)
        assertEquals(4 * 100.0 + 3.5 * 200.0, result.basePay, 0.001)
    }
}
