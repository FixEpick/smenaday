package com.smenaday.app.core.timer

import android.content.Context
import androidx.room.withTransaction
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.ActiveSessionEntity
import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.SessionHistoryEntity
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
 * записываются в ОДИН слот `day_entries` на дату смены, не затрагивая остальные
 * слоты того же дня.
 *
 * Правило выбора слота при старте: идёт сейчас → стартуем его; иначе берём
 * ближайший будущий рабочий слот сегодня; если все сегодняшние слоты уже прошли —
 * последний рабочий слот дня (чтобы ручной старт оставался возможен).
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
            db.dayEntryDao().getEntriesForMonth(owner.id, 0L, Long.MAX_VALUE).first()
                .map { entry -> entry.toDomain() }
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
                entryId = effective.entryId,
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
     * Завершение смены: фактические начало/конец и перерыв пишутся в ОДИН слот
     * `day_entries` на дату сессии. Возвращает итог для snackbar либо null, если сессии нет.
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
        // План фиксируем до того, как слот будет перезаписан фактическими временем/перерывом
        val plannedMinutes = resolvePlannedMinutes(session)
        val written = writeDayEntry(session, nowMs, pausedMinutes)
        val rawMinutes = ((nowMs - session.startedAt).coerceAtLeast(0L) /
            SessionCalculator.MS_PER_MINUTE).toInt()
        val workedMinutes = (rawMinutes - written.breakMinutes).coerceAtLeast(0)
        db.sessionHistoryDao().insert(
            SessionHistoryEntity(
                profileId = session.profileId,
                dateUtc = session.dateUtc,
                shiftTypeId = written.shiftTypeId ?: session.shiftTypeId,
                entryId = written.entryId,
                startedAt = session.startedAt,
                endedAt = nowMs,
                pausedTotalMs = pausedTotalMs,
                breakMinutes = written.breakMinutes,
                plannedMinutes = plannedMinutes,
                workedMinutes = workedMinutes
            )
        )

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
            breakMinutes = written.breakMinutes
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
     * Пишет (или обновляет) ОДИН слот `day_entries` на дату сессии фактическими
     * временем и перерывом. Если сессия стартовала из конкретного слота (`entryId`),
     * обновляется именно он; остальные слоты дня не трогаются. Если слот не был
     * привязан — добавляется новый слот в конец дня.
     * Возвращает перерыв, который реально применён к слоту (минуты).
     */
    private data class WrittenSlot(
        val entryId: Long?,
        val shiftTypeId: Long?,
        val breakMinutes: Int
    )

    private suspend fun writeDayEntry(
        session: ActiveSessionEntity,
        endMs: Long,
        pausedMinutes: Int
    ): WrittenSlot = db.withTransaction {
        val dateEntries = db.dayEntryDao().getByDate(session.profileId, session.dateUtc)
        val existing = session.entryId?.let { id -> dateEntries.firstOrNull { it.id == id } }
        val shiftTypeId = existing?.shiftTypeId ?: session.shiftTypeId
        if (shiftTypeId == null) {
            android.util.Log.w(TAG, "stop: тип смены не определён — слот не записан")
            return@withTransaction WrittenSlot(null, null, pausedMinutes)
        }
        // Фактические паузы заменяют план; без пауз остаётся ранее заданный перерыв слота
        val breakMinutes = SessionCalculator.resolveBreakMinutes(pausedMinutes, existing?.breakMinutes)
        val startTime = DateTimeConverters.formatTime(localTime(session.startedAt))
        val endTime = DateTimeConverters.formatTime(localTime(endMs))
        val entryId = if (existing != null) {
            db.dayEntryDao().update(
                existing.copy(
                    customStartTime = startTime,
                    customEndTime = endTime,
                    breakMinutes = breakMinutes
                )
            )
            existing.id
        } else {
            val sortOrder = (dateEntries.maxOfOrNull { it.sortOrder } ?: -1) + 1
            db.dayEntryDao().insert(
                DayEntryEntity(
                    profileId = session.profileId,
                    dateUtc = session.dateUtc,
                    sortOrder = sortOrder,
                    shiftTypeId = shiftTypeId,
                    customStartTime = startTime,
                    customEndTime = endTime,
                    manualAlarmTime = null,
                    customPayAmount = null,
                    breakMinutes = breakMinutes
                )
            )
        }
        val appliedBreak = breakMinutes
            ?: db.shiftTypeDao().getById(shiftTypeId).first()?.defaultBreakMinutes
            ?: 0
        WrittenSlot(entryId = entryId, shiftTypeId = shiftTypeId, breakMinutes = appliedBreak)
    }

    /**
     * Плановая длительность слота сессии (минуты) до перезаписи слота фактом.
     * Для сессии из готового слота — из day_entries/цикла по entryId,
     * для сессии из цикла — по типу смены.
     */
    private suspend fun resolvePlannedMinutes(session: ActiveSessionEntity): Int {
        val patternEntity = db.shiftPatternDao()
            .getByProfileId(session.profileId).first() ?: return 0
        val shiftTypes = db.shiftTypeDao()
            .getShiftTypes(session.profileId).first()
            .map { it.toDomain() }
        val date = DateTimeConverters.utcMillisToLocalDate(session.dateUtc)
        val overrides = db.dayEntryDao()
            .getByDate(session.profileId, session.dateUtc)
            .map { it.toDomain() }
        val plan = ShiftCalculator.getDayPlan(
            profileId = session.profileId,
            date = date,
            pattern = patternEntity.toDomain(),
            overrides = overrides,
            shiftTypes = shiftTypes
        )
        val slot = if (session.entryId != null) {
            plan.entries.firstOrNull { it.entryId == session.entryId }
        } else {
            plan.workingEntries.firstOrNull { it.shiftTypeId == session.shiftTypeId }
                ?: plan.workingEntries.firstOrNull()
        }
        return slot?.workingMinutes()?.toInt()?.coerceAtLeast(0) ?: 0
    }

    /**
     * Слот, к которому относится старт: идущий сейчас (в том числе ночной,
     * начавшийся вчера), иначе ближайший будущий слот сегодня, иначе последний
     * рабочий слот сегодня. null — сегодня рабочего слота нет.
     */
    private fun resolveEffectiveDay(
        profileId: Long,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>,
        now: LocalDateTime
    ): EffectiveDay? {
        val today = now.toLocalDate()
        val allSlots = (-1L..0L).flatMap { offset ->
            ShiftCalculator.getDayPlan(
                profileId = profileId,
                date = today.plusDays(offset),
                pattern = pattern,
                overrides = overrides,
                shiftTypes = shiftTypes
            ).workingEntries
        }
        val running = allSlots.firstOrNull { slot -> covers(slot, now) }
        if (running != null) return running

        val todaySlots = allSlots.filter { it.date == today }
        val upcoming = todaySlots
            .filter { slot -> slot.startDateTime()?.isAfter(now) == true }
            .minByOrNull { slot -> slot.startDateTime() ?: now }
        return upcoming ?: todaySlots.lastOrNull()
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
