package com.smenaday.app.core.domain

import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ForecastCalculatorTest {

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

    @Test
    fun `forecast projects cycle into next month`() {
        val pat = ShiftPattern(
            id = 1,
            profileId = profileId,
            anchorDateUtc = DateTimeConverters.localDateToUtcMillis(anchor),
            cycleLength = 7,
            sequence = "DAY,DAY,DAY,DAY,DAY,OFF,OFF"
        )
        val day = ShiftType(
            id = 1,
            profileId = profileId,
            category = ShiftCategory.DAY,
            displayName = "Day",
            color = "#000",
            defaultStartTime = "08:00",
            defaultEndTime = "16:00",
            payMethod = PayMethod.HOURLY,
            payAmount = 100.0,
            salaryNormHoursMonth = null,
            nightBonusType = NightBonusType.NONE,
            nightBonusValue = null,
            alarmMinutesBefore = 0,
            isPaid = true,
            paidFixedPerDay = false
        )

        val result = ForecastCalculator.forecastNextMonth(
            profile = profile(),
            settings = null,
            pattern = pat,
            overrides = emptyList(),
            shiftTypes = listOf(day),
            yearMonth = YearMonth.of(2024, 2)
        )

        // Февраль 2024 (29 дней) при цикле 5/2 даёт 20-21 рабочий день
        assertTrue(result.totalShifts in 19..21)
        assertTrue(result.totalHours > 150.0)
        assertTrue(result.grossPay > 0.0)
        assertEquals(result.grossPay - result.tax, result.netPay, 0.001)
    }
}
