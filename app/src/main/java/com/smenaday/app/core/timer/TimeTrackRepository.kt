package com.smenaday.app.core.timer

import android.content.Context
import androidx.room.withTransaction
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.ActiveSessionEntity
import com.smenaday.app.core.database.entity.DayOverrideEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.toDomain
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.datastore.activeProfileFlow
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.domain.ShiftCalculator
import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.core.reminder.ReminderScheduler
import com.smenaday.app.widget.WidgetScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Итог завершённой смены — показывается в snackbar. */
data class SessionStopResult(
    val date: LocalDate,
    val workedMinutes: Long,
    val breakMinutes: Int,
)

/**
 * Таймер смены: clock-in / пауза / продолжение / clock-out.
 *
 * Работает с активным профилем (`activeProfileFlow`), одна сессия на всё приложение
 * (singleton-строка `active_session`). При завершении фактические время и перерыв
 * записываются в `day_overrides` на дату смены, поэтому статистика и календарь
 * считаются теми же калькуляторами, что и раньше.
 */
class TimeTrackRepository(context: Context) {

    private val appContext = context.applicationContext
    private val db = AppDatabase.getInstance(appContext)
    private val uiSettingsRepository = UiSettingsRepository(appContext)
    private val activeProfile: Flow<ProfileEntity?> =
        activeProfileFlow(db.profileDao(), uiSettingsRepository)

    fun observeActiveSession(): Flow<ActiveSessionEntity?> = db.activeSessionDao().observe()

    /**
     * Старт смены. Возвращает false, если сессия уже идёт, нет активного профиля
     * или на сегодня нет рабочей смены с известным типом (тогда нечего записать в override).
     */
    suspend fun start(): Boolean {
        val session = buildSessionForStart() ?: return false
        db.activeSessionDao().upsert(session)
        SessionNotifier.show(appContext, session)
        ClockOutReminder.schedule(appContext, session.plannedEndAt)
        // Активная сессия изменилась — обновляем виджет (кнопка «Завершить»)
        WidgetScheduler.scheduleNow(appContext)
        return true
    }

    /** Готовит сессию для старта; null — старт невозможен (сессия идёт, нет смены/типа). */
    private suspend fun buildSessionForStart(): ActiveSessionEntity? {
        if (db.activeSessionDao().get() != null) return null

        val profile = activeProfile.first()
        val patternEntity = profile?.let { owner -> db.shiftPatternDao().getByProfileId(owner.id).first() }
        val shiftTypes = profile?.let { owner ->
            db.shiftTypeDao().getShiftTypes(owner.id).first().map { type -> type.toDomain() }
        }.orEmpty()
        val overrides = profile?.let { owner ->
            db.dayOverrideDao().getOverridesForMonth(owner.id, 0L, Long.MAX_VALUE).first()
                .map { override -> override.toDomain() }
        }.orEmpty()

        val effective = if (profile != null && patternEntity != null) {
            resolveEffectiveDay(
                profileId = profile.id,
                pattern = patternEntity.toDomain(),
                overrides = overrides,
                shiftTypes = shiftTypes,
                now = LocalDateTime.now()
            )
        } else {
            null
        }
        val shiftTypeId = effective?.shiftTypeId

        return if (profile != null && effective != null && shiftTypeId != null) {
            ActiveSessionEntity(
                profileId = profile.id,
                shiftTypeId = shiftTypeId,
                dateUtc = DateTimeConverters.localDateToUtcMillis(effective.date),
                startedAt = System.currentTimeMillis(),
                plannedEndAt = effective.endDateTime()?.let { toEpochMillis(it) }
            )
        } else {
            null
        }
    }

    /** Постановка на паузу. Напоминание clock-out снимается: смена не идёт. */
    suspend fun pause(): Boolean {
        val session = db.activeSessionDao().get()?.takeIf { it.pausedAt == null } ?: return false
        val updated = session.copy(pausedAt = System.currentTimeMillis())
        db.activeSessionDao().upsert(updated)
        SessionNotifier.show(appContext, updated)
        ClockOutReminder.cancel(appContext)
        return true
    }

    /** Продолжение после паузы: время паузы уходит в накопленный итог. */
    suspend fun resume(): Boolean {
        val session = db.activeSessionDao().get()
        val pausedAt = session?.pausedAt
        if (session == null || pausedAt == null) return false
        val now = System.currentTimeMillis()
        val updated = session.copy(
            pausedAt = null,
            pausedTotalMs = session.pausedTotalMs.coerceAtLeast(0L) + (now - pausedAt).coerceAtLeast(0L)
        )
        db.activeSessionDao().upsert(updated)
        SessionNotifier.show(appContext, updated)
        ClockOutReminder.schedule(appContext, updated.plannedEndAt)
        return true
    }

    /**
     * Завершение смены: фактические начало/конец и перерыв пишутся в `day_overrides`
     * на дату сессии. Возвращает итог для snackbar либо null, если сессии нет.
     */
    suspend fun stop(nowMs: Long = System.currentTimeMillis()): SessionStopResult? {
        val session = db.activeSessionDao().get() ?: return null
        val pausedTotalMs = session.pausedTotalMs.coerceAtLeast(0L) +
            (session.pausedAt?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L)
        val workedMs = SessionCalculator.elapsedMs(
            startedAt = session.startedAt,
            pausedAt = session.pausedAt,
            pausedTotalMs = session.pausedTotalMs,
            nowMs = nowMs
        )
        val pausedMinutes = SessionCalculator.toMinutes(pausedTotalMs)
        val date = DateTimeConverters.utcMillisToLocalDate(session.dateUtc)
        val breakMinutes = writeDayOverride(session, nowMs, pausedMinutes)

        db.activeSessionDao().deleteAll()
        SessionNotifier.cancel(appContext)
        ClockOutReminder.cancel(appContext)
        // День изменился — пересчитываем будильник, напоминания и виджет
        AlarmScheduler.scheduleNextAlarm(appContext)
        ReminderScheduler.scheduleAll(appContext)
        WidgetScheduler.scheduleNow(appContext)

        return SessionStopResult(
            date = date,
            workedMinutes = workedMs / SessionCalculator.MS_PER_MINUTE,
            breakMinutes = breakMinutes
        )
    }

    /**
     * Восстановление после перезагрузки или запуска приложения: показывает
     * ongoing-уведомление, если сессия активна, и переставляет напоминание clock-out.
     */
    suspend fun restore() {
        val session = db.activeSessionDao().get()
        if (session == null) {
            SessionNotifier.cancel(appContext)
            ClockOutReminder.cancel(appContext)
            return
        }
        SessionNotifier.show(appContext, session)
        if (session.pausedAt == null) {
            ClockOutReminder.schedule(appContext, session.plannedEndAt)
        } else {
            ClockOutReminder.cancel(appContext)
        }
    }

    /**
     * Пишет (или обновляет) `day_override` на дату сессии фактическими временем и перерывом.
     * Возвращает перерыв, который реально применён к дню (минуты).
     */
    private suspend fun writeDayOverride(
        session: ActiveSessionEntity,
        endMs: Long,
        pausedMinutes: Int
    ): Int = db.withTransaction {
        val existing = db.dayOverrideDao().getAllByProfile(session.profileId)
            .firstOrNull { it.dateUtc == session.dateUtc }
        val shiftTypeId = session.shiftTypeId ?: existing?.shiftTypeId
        if (shiftTypeId == null) {
            android.util.Log.w(TAG, "stop: тип смены не определён — day_override не записан")
            return@withTransaction pausedMinutes
        }
        // Фактические паузы заменяют план; без пауз остаётся ранее заданный перерыв дня
        val breakMinutes = SessionCalculator.resolveBreakMinutes(pausedMinutes, existing?.breakMinutes)
        val entity = DayOverrideEntity(
            id = existing?.id ?: 0L,
            profileId = session.profileId,
            dateUtc = session.dateUtc,
            shiftTypeId = shiftTypeId,
            customStartTime = DateTimeConverters.formatTime(localTime(session.startedAt)),
            customEndTime = DateTimeConverters.formatTime(localTime(endMs)),
            manualAlarmTime = existing?.manualAlarmTime,
            customPayAmount = existing?.customPayAmount,
            breakMinutes = breakMinutes
        )
        if (existing != null) {
            db.dayOverrideDao().update(entity)
        } else {
            db.dayOverrideDao().insert(entity)
        }
        breakMinutes ?: db.shiftTypeDao().getById(shiftTypeId).first()?.defaultBreakMinutes ?: 0
    }

    /**
     * День, к которому относится старт: идущая сейчас смена (в том числе ночная,
     * начавшаяся вчера), иначе сегодняшний рабочий день, иначе null.
     */
    private fun resolveEffectiveDay(
        profileId: Long,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>,
        now: LocalDateTime
    ): EffectiveDay? {
        val today = now.toLocalDate()
        val candidates = (-1L..0L).map { offset ->
            ShiftCalculator.getEffectiveDay(
                profileId = profileId,
                date = today.plusDays(offset),
                pattern = pattern,
                overrides = overrides,
                shiftTypes = shiftTypes
            )
        }
        val running = candidates.firstOrNull { eff -> eff.isWorking && covers(eff, now) }
        return running ?: candidates.last().takeIf { it.isWorking }
    }

    private fun covers(eff: EffectiveDay, now: LocalDateTime): Boolean {
        val start = eff.startDateTime()
        val end = eff.endDateTime()
        return start != null && end != null && !now.isBefore(start) && now.isBefore(end)
    }

    private companion object {
        const val TAG = "TimeTrackRepository"
    }
}

private fun localTime(epochMs: Long) = Instant.ofEpochMilli(epochMs)
    .atZone(ZoneId.systemDefault())
    .toLocalTime()

private fun toEpochMillis(dateTime: LocalDateTime): Long =
    dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
