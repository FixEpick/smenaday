package com.smenaday.app.core.domain

import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import java.time.LocalDateTime

/**
 * Статус смен на момент [now]:
 *  - [todayShift] — смена, относящаяся к сегодняшнему дню: идущая прямо сейчас
 *    (в том числе ночная, начавшаяся вчера) или запланированная на сегодня
 *    (даже если она начнётся вечером);
 *  - [isRunning] — идёт ли смена прямо сейчас;
 *  - [nextShift] — первая рабочая смена после сегодняшней.
 */
data class ShiftStatus(
    val todayShift: EffectiveDay?,
    val isRunning: Boolean,
    val nextShift: EffectiveDay?
)

/**
 * Определяет текущую и следующую рабочую смену на момент [now].
 *
 * Критический случай — ночная смена: смена 20:00–08:00, начавшаяся вчера,
 * в 02:00 ночи считается текущей (её интервал [вчера 20:00, сегодня 08:00)).
 */
object CurrentShiftResolver {

    private const val LOOKBACK_DAYS = 1L
    private const val LOOKAHEAD_DAYS = 31L

    /**
     * @return ShiftStatus: смена на сегодня, признак «идёт сейчас» и следующая смена.
     * Если сегодня по графику смена есть (пусть и вечером) — она попадает в todayShift.
     */
    fun getTodayStatus(
        now: LocalDateTime,
        profileId: Long,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>
    ): ShiftStatus {
        val today = now.toLocalDate()
        val working = (-LOOKBACK_DAYS..LOOKAHEAD_DAYS)
            .map { offset ->
                ShiftCalculator.getEffectiveDay(
                    profileId = profileId,
                    date = today.plusDays(offset),
                    pattern = pattern,
                    overrides = overrides,
                    shiftTypes = shiftTypes
                )
            }
            .filter { it.isWorking }

        val running = working.firstOrNull { eff ->
            val (start, end) = eff.interval() ?: return@firstOrNull false
            !now.isBefore(start) && now.isBefore(end)
        }
        val todayScheduled = working.firstOrNull { it.date == today }
        val todayShift = running ?: todayScheduled

        val next = working.firstOrNull { eff ->
            val start = eff.startDateTime() ?: return@firstOrNull false
            start.isAfter(now) && eff != todayShift
        }
        return ShiftStatus(
            todayShift = todayShift,
            isRunning = running != null,
            nextShift = next
        )
    }

    /**
     * @return Pair(current, next). current = null, если смена сейчас не идёт.
     * next = первая будущая рабочая смена (интервал начинается строго после now).
     */
    fun getCurrentAndNext(
        now: LocalDateTime,
        profileId: Long,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>
    ): Pair<EffectiveDay?, EffectiveDay?> {
        val today = now.toLocalDate()
        val effectiveDays = (-LOOKBACK_DAYS..LOOKAHEAD_DAYS).map { offset ->
            ShiftCalculator.getEffectiveDay(
                profileId = profileId,
                date = today.plusDays(offset),
                pattern = pattern,
                overrides = overrides,
                shiftTypes = shiftTypes
            )
        }
        val working = effectiveDays.filter { it.isWorking }

        val current = working.firstOrNull { eff ->
            val (start, end) = eff.interval() ?: return@firstOrNull false
            !now.isBefore(start) && now.isBefore(end)
        }
        val next = working.firstOrNull { eff ->
            eff.interval()?.first?.isAfter(now) == true
        }
        return current to next
    }

    private fun EffectiveDay.interval(): Pair<LocalDateTime, LocalDateTime>? {
        val start = startDateTime() ?: return null
        val end = endDateTime() ?: return null
        return start to end
    }
}
