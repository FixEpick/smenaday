package com.smenaday.app.core.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Логика таймера смены: отработанное время и перевод пауз в перерыв дня. */
class SessionCalculatorTest {

    private val minute = SessionCalculator.MS_PER_MINUTE

    @Test
    fun elapsed_withoutPauses_isNowMinusStart() {
        val startedAt = 1_000_000L
        val now = startedAt + 3 * 60 * minute

        val elapsed = SessionCalculator.elapsedMs(startedAt, pausedAt = null, pausedTotalMs = 0L, nowMs = now)

        assertEquals(180 * minute, elapsed)
    }

    @Test
    fun elapsed_whilePaused_doesNotGrow() {
        val startedAt = 1_000_000L
        val pausedAt = startedAt + 2 * 60 * minute
        val now = pausedAt + 45 * minute

        val elapsed = SessionCalculator.elapsedMs(startedAt, pausedAt, pausedTotalMs = 0L, nowMs = now)

        // Пауза идёт 45 минут — они не в отработанном времени
        assertEquals(120 * minute, elapsed)
    }

    @Test
    fun elapsed_withAccumulatedPauses_subtractsThemAll() {
        val startedAt = 1_000_000L
        val pausedTotalMs = 30 * minute
        val now = startedAt + 4 * 60 * minute

        val elapsed = SessionCalculator.elapsedMs(startedAt, pausedAt = null, pausedTotalMs, now)

        assertEquals((4 * 60 - 30) * minute, elapsed)
    }

    @Test
    fun elapsed_withCurrentAndAccumulatedPauses() {
        val startedAt = 1_000_000L
        val pausedAt = startedAt + 3 * 60 * minute
        val pausedTotalMs = 20 * minute
        val now = pausedAt + 10 * minute

        val elapsed = SessionCalculator.elapsedMs(startedAt, pausedAt, pausedTotalMs, now)

        assertEquals((3 * 60 - 20) * minute, elapsed)
    }

    @Test
    fun elapsed_neverNegative_whenClockGoesBack() {
        val startedAt = 5_000_000L

        val elapsed = SessionCalculator.elapsedMs(startedAt, pausedAt = null, pausedTotalMs = 0L, nowMs = 1_000L)

        assertEquals(0L, elapsed)
    }

    @Test
    fun toMinutes_floorsToWholeMinutes() {
        assertEquals(0, SessionCalculator.toMinutes(59_999L))
        assertEquals(1, SessionCalculator.toMinutes(minute))
        assertEquals(2, SessionCalculator.toMinutes(2 * minute + 59_999L))
        assertEquals(0, SessionCalculator.toMinutes(-5 * minute))
    }

    @Test
    fun resolveBreakMinutes_usesPausesWhenTheyHappen() {
        // Фактические паузы заменяют план
        assertEquals(35, SessionCalculator.resolveBreakMinutes(35, existingBreakMinutes = 60))
        assertEquals(1, SessionCalculator.resolveBreakMinutes(1, existingBreakMinutes = null))
    }

    @Test
    fun resolveBreakMinutes_keepsExistingBreakWhenNoPauses() {
        assertEquals(60, SessionCalculator.resolveBreakMinutes(0, existingBreakMinutes = 60))
        // null — «взять defaultBreakMinutes типа смены»
        assertNull(SessionCalculator.resolveBreakMinutes(0, existingBreakMinutes = null))
    }
}
