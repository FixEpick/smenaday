package com.smenaday.app.core.domain

import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class DebugStatsTest {

    @Test
    fun `december 2026 with seeded pattern`() {
        val profile = Profile(1, "e", "n", true, "#fff", 0, 0, "d")
        val anchor = LocalDate.of(2026, 12, 2)
        val pattern = ShiftPattern(1, 1, DateTimeConverters.localDateToUtcMillis(anchor), 4, "DAY,DAY,NIGHT,NIGHT")

        fun st(id: Long, cat: ShiftCategory, s: String?, e: String?, pm: PayMethod, amt: Double?, nb: NightBonusType = NightBonusType.NONE, nbv: Double? = null) =
            ShiftType(id, 1, cat, cat.name, "#fff", s, e, pm, amt, null, nb, nbv, 60, false, false)

        val types = listOf(
            st(1, ShiftCategory.DAY, "08:00", "20:00", PayMethod.HOURLY, 500.0),
            st(2, ShiftCategory.NIGHT, "20:00", "08:00", PayMethod.HOURLY, 600.0, NightBonusType.PERCENT, 20.0),
            st(3, ShiftCategory.PART_TIME, "10:00", "14:00", PayMethod.HOURLY, 300.0),
            st(4, ShiftCategory.OFF, null, null, PayMethod.NONE, null),
            st(5, ShiftCategory.VACATION, null, null, PayMethod.NONE, null),
            st(6, ShiftCategory.SICK, null, null, PayMethod.NONE, null),
            st(7, ShiftCategory.STUDY, null, null, PayMethod.NONE, null),
            st(8, ShiftCategory.MATERNITY, null, null, PayMethod.NONE, null),
            st(9, ShiftCategory.TIME_OFF, null, null, PayMethod.NONE, null)
        )

        val ym = YearMonth.of(2026, 12)
        val result = StatsCalculator.calculateStats(
            StatsPeriod(ym.atDay(1), ym.plusMonths(1).atDay(1)),
            profile, types, pattern, emptyList(), null
        )
        println("RESULT hours=${result.totalHours} shifts=${result.totalShifts} night=${result.nightHours} base=${result.basePay} nightPay=${result.nightPay} gross=${result.grossPay} tax=${result.tax} net=${result.netPay}")
        assertTrue(result.totalHours > 0)
    }
}
