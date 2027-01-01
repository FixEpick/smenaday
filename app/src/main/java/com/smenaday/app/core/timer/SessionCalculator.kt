package com.smenaday.app.core.timer

/**
 * Чистая (без Android) логика таймера смены: отработанное время с учётом пауз
 * и пересчёт пауз в перерыв дня.
 */
object SessionCalculator {

    /** Миллисекунд в минуте. */
    const val MS_PER_MINUTE = 60_000L

    /**
     * Отработанное время в миллисекундах на момент [nowMs]:
     * всё время с начала минус завершённые паузы минус текущая пауза (если она идёт).
     *
     * Расхождение часов (перевод времени назад) не даёт отрицательного значения.
     */
    fun elapsedMs(startedAt: Long, pausedAt: Long?, pausedTotalMs: Long, nowMs: Long): Long {
        val runningPause = pausedAt?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L
        val paused = pausedTotalMs.coerceAtLeast(0L) + runningPause
        return (nowMs - startedAt - paused).coerceAtLeast(0L)
    }

    /** Миллисекунды → минуты с округлением вниз (перерыв дня хранится в минутах). */
    fun toMinutes(milliseconds: Long): Int =
        (milliseconds.coerceAtLeast(0L) / MS_PER_MINUTE).toInt()

    /**
     * Перерыв дня после clock-out.
     *
     * Фактические паузы заменяют план: если пользователь хоть раз вставал на паузу,
     * в `day_override` пишется фактический перерыв (минуты пауз, вниз).
     * Если пауз не было — остаётся уже заданный перерыв дня ([existingBreakMinutes]);
     * null означает «взять defaultBreakMinutes типа смены» (см. ShiftCalculator).
     */
    fun resolveBreakMinutes(pausedMinutes: Int, existingBreakMinutes: Int?): Int? =
        if (pausedMinutes > 0) pausedMinutes else existingBreakMinutes
}
