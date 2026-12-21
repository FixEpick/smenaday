package com.smenaday.app.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Тесты свежести кэша виджета и расчёта полуночного тика. */
class WidgetFreshnessTest {

    private val zone = ZoneId.of("Europe/Moscow")

    private fun millis(dateTime: LocalDateTime): Long =
        dateTime.atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `next midnight tick is right after midnight`() {
        val now = LocalDateTime.of(2026, 3, 10, 23, 59, 59)
        val trigger = WidgetScheduler.nextMidnightMillis(now, zone)
        assertEquals(millis(LocalDateTime.of(2026, 3, 11, 0, 0, 5)), trigger)
    }

    @Test
    fun `next midnight tick after midnight moves to next day`() {
        val now = LocalDateTime.of(2026, 3, 11, 0, 1, 0)
        val trigger = WidgetScheduler.nextMidnightMillis(now, zone)
        assertEquals(millis(LocalDateTime.of(2026, 3, 12, 0, 0, 5)), trigger)
    }

    @Test
    fun `cache computed today within six hours is fresh`() {
        val today = LocalDate.of(2026, 3, 10)
        val ts = millis(LocalDateTime.of(2026, 3, 10, 12, 0))
        val now = ts + 60 * 60 * 1000L
        assertTrue(WidgetCache.isFreshAt(ts, today, now, zone))
    }

    @Test
    fun `cache older than six hours is stale even on same day`() {
        val today = LocalDate.of(2026, 3, 10)
        val ts = millis(LocalDateTime.of(2026, 3, 10, 6, 0))
        val now = ts + 7 * 60 * 60 * 1000L
        assertFalse(WidgetCache.isFreshAt(ts, today, now, zone))
    }

    @Test
    fun `cache from yesterday is stale right after midnight`() {
        val today = LocalDate.of(2026, 3, 10)
        val ts = millis(LocalDateTime.of(2026, 3, 9, 23, 50))
        val now = millis(LocalDateTime.of(2026, 3, 10, 0, 10))
        assertFalse(WidgetCache.isFreshAt(ts, today, now, zone))
    }

    @Test
    fun `empty timestamp is never fresh`() {
        val today = LocalDate.of(2026, 3, 10)
        val now = millis(LocalDateTime.of(2026, 3, 10, 12, 0))
        assertFalse(WidgetCache.isFreshAt(0L, today, now, zone))
    }
}
