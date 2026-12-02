package com.smenaday.app.core.domain

import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ProfileSettings
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import java.time.YearMonth

/**
 * Прогноз на следующий месяц: проецирует текущий цикл паттерна на даты
 * следующего месяца (с учётом уже существующих DayOverride) и считает
 * предполагаемый доход через StatsCalculator.
 */
object ForecastCalculator {

    fun forecastNextMonth(
        profile: Profile,
        settings: ProfileSettings?,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>,
        yearMonth: YearMonth
    ): StatsResult {
        val startDate = yearMonth.atDay(1)
        val endDateExclusive = yearMonth.plusMonths(1).atDay(1)
        return StatsCalculator.calculateStats(
            period = StatsPeriod(startDate, endDateExclusive),
            profile = profile,
            shiftTypes = shiftTypes,
            pattern = pattern,
            overrides = overrides,
            settings = settings
        )
    }
}
