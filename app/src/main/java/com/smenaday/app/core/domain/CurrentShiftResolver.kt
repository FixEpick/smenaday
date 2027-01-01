package com.smenaday.app.core.domain

import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import java.time.LocalDateTime

/**
 * Статус смен на момент [now]:
 *  - [todayShift] — слот, относящийся к сегодняшнему дню: идущий прямо сейчас
 *    (в том числе ночная, начавшаяся вчера) или ближайший запланированный на сегодня;
 *  - [isRunning] — идёт ли какой-либо слот прямо сейчас;
 *  - [nextShift] — ближайший рабочий слот после текущего/сегодняшнего.
 */
data class ShiftStatus(
    val todayShift: EffectiveDay?,
    val isRunning: Boolean,
    val nextShift: EffectiveDay?
)

/**
 * Определяет текущую и следующую рабочую смену на момент [now].
 * Учитывает все слоты дня из day_entries: они раскладываются в плоский список
 * рабочих слотов и проверяются по фактическому интервалу.
 */
object CurrentShiftResolver {

    private const val LOOKBACK_DAYS = 1L
    private const val LOOKAHEAD_DAYS = 31L

    fun getTodayStatus(
        now: LocalDateTime,
        profileId: Long,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>
    ): ShiftStatus {
        val today = now.toLocalDate()
        val working = workingSlots(now, profileId, pattern, overrides, shiftTypes)

        val running = working.firstOrNull { eff -> covers(eff, now) }
        val todayScheduled = working.firstOrNull { it.date == today }
        val todayShift = running ?: todayScheduled
        val next = working.firstOrNull { eff ->
            val start = eff.startDateTime()
            start != null && start.isAfter(now) && eff != todayShift
        }
        return ShiftStatus(
            todayShift = todayShift,
            isRunning = running != null,
            nextShift = next
        )
    }

    fun getCurrentAndNext(
        now: LocalDateTime,
        profileId: Long,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>
    ): Pair<EffectiveDay?, EffectiveDay?> {
        val working = workingSlots(now, profileId, pattern, overrides, shiftTypes)
        val current = working.firstOrNull { eff -> covers(eff, now) }
        val next = working.firstOrNull { eff ->
            eff.startDateTime()?.isAfter(now) == true
        }
        return current to next
    }

    /** Все рабочие слоты за окно [-1..+31] дней, отсортированные по началу. */
    private fun workingSlots(
        now: LocalDateTime,
        profileId: Long,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>
    ): List<EffectiveDay> {
        val today = now.toLocalDate()
        return (-LOOKBACK_DAYS..LOOKAHEAD_DAYS)
            .flatMap { offset ->
                ShiftCalculator.getDayPlan(
                    profileId = profileId,
                    date = today.plusDays(offset),
                    pattern = pattern,
                    overrides = overrides,
                    shiftTypes = shiftTypes
                ).workingEntries
            }
            .sortedWith(compareBy({ it.startDateTime() }, { it.date }, { it.sortOrder }))
    }

    private fun covers(eff: EffectiveDay, now: LocalDateTime): Boolean {
        val start = eff.startDateTime()
        val end = eff.endDateTime()
        return start != null && end != null &&
            !now.isBefore(start) && now.isBefore(end)
    }
}
