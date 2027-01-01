package com.smenaday.app.widget

import com.smenaday.app.core.domain.StatsResult
import com.smenaday.app.core.model.ShiftCategory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Пригодность кэша статистики виджета: привязка к профилю и свежесть. */
class WidgetCacheProfileTest {

    private val zone = ZoneId.of("Europe/Moscow")
    private val today = LocalDate.of(2026, 3, 10)

    private fun millis(dateTime: LocalDateTime): Long =
        dateTime.atZone(zone).toInstant().toEpochMilli()

    private fun cached(
        profileId: Long,
        timestamp: Long = millis(LocalDateTime.of(2026, 3, 10, 12, 0))
    ) = WidgetCache.CachedStats(
        result = StatsResult(
            totalHours = 8.0,
            totalShifts = 1,
            nightHours = 0.0,
            overtimeHours = 0.0,
            basePay = 4000.0,
            nightPay = 0.0,
            overtimePay = 0.0,
            grossPay = 4000.0,
            tax = 520.0,
            netPay = 3480.0
        ),
        categories = listOf(CategoryStat(ShiftCategory.DAY, 1, 8.0)),
        currency = "₽",
        timestamp = timestamp,
        profileId = profileId
    )

    @Test
    fun `cache of the same profile computed today is valid`() {
        val now = millis(LocalDateTime.of(2026, 3, 10, 12, 30))
        assertTrue(WidgetCache.isValidFor(cached(profileId = 1), 1L, today, now, zone))
    }

    @Test
    fun `cache of another profile is invalid`() {
        val now = millis(LocalDateTime.of(2026, 3, 10, 12, 30))
        assertFalse(WidgetCache.isValidFor(cached(profileId = 2), 1L, today, now, zone))
    }

    @Test
    fun `legacy cache without profile id is invalid`() {
        val now = millis(LocalDateTime.of(2026, 3, 10, 12, 30))
        val legacy = cached(profileId = WidgetCache.NO_PROFILE_ID)
        assertFalse(WidgetCache.isValidFor(legacy, 1L, today, now, zone))
    }

    @Test
    fun `stale cache of the same profile is invalid`() {
        val now = millis(LocalDateTime.of(2026, 3, 10, 20, 0))
        assertFalse(WidgetCache.isValidFor(cached(profileId = 1), 1L, today, now, zone))
    }

    @Test
    fun `missing cache is invalid`() {
        val now = millis(LocalDateTime.of(2026, 3, 10, 12, 30))
        assertFalse(WidgetCache.isValidFor(null, 1L, today, now, zone))
    }
}
