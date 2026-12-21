package com.smenaday.app.ui.feature.calendar

import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ShiftPattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Ключ LRU-кэша сеток месяцев обязан включать «сегодня»: иначе процесс,
 * переживший смену даты, отдаёт из кэша подсветку вчерашнего дня.
 */
class MonthCellsKeyTest {

    private fun cache() = CalendarCache(
        profile = Profile(
            id = 1,
            externalId = "ext-1",
            name = "Мой график",
            isOwn = true,
            color = "#2196F3",
            createdAt = 0L,
            updatedAt = 0L,
            deviceId = "device-1"
        ),
        pattern = ShiftPattern(
            id = 1,
            profileId = 1,
            anchorDateUtc = 0L,
            cycleLength = 4,
            sequence = "DAY,DAY,OFF,OFF"
        ),
        shiftTypes = emptyList(),
        overrides = emptyList()
    )

    @Test
    fun `different today gives different cache key`() {
        val c = cache()
        val month = YearMonth.of(2026, 12)
        val key1 = MonthCellsKey(c, null, month, LocalDate.of(2026, 12, 21))
        val key2 = MonthCellsKey(c, null, month, LocalDate.of(2026, 12, 22))
        assertNotEquals(key1, key2)
    }

    @Test
    fun `different month gives different cache key`() {
        val c = cache()
        val today = LocalDate.of(2026, 12, 21)
        val key1 = MonthCellsKey(c, null, YearMonth.of(2026, 12), today)
        val key2 = MonthCellsKey(c, null, YearMonth.of(2027, 1), today)
        assertNotEquals(key1, key2)
    }

    @Test
    fun `same inputs give equal cache key`() {
        val c = cache()
        val today = LocalDate.of(2026, 12, 21)
        val key1 = MonthCellsKey(c, null, YearMonth.of(2026, 12), today)
        val key2 = MonthCellsKey(c, null, YearMonth.of(2026, 12), today)
        assertEquals(key1, key2)
    }
}
