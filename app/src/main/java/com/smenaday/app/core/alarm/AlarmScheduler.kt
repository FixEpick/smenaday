package com.smenaday.app.core.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.datastore.activeProfileFlow
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.domain.ShiftCalculator
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Планирует ближайший будильник через [AlarmManager.setAlarmClock] —
 * пробивает Doze и показывает иконку будильника в статус-баре.
 *
 * Время будильника: manualAlarmTime слота day_entries, иначе
 * startTime слота минус alarmMinutesBefore из ShiftType (по умолчанию 60).
 * При нескольких слотах в дне выбирается ближайший будущий будильник.
 */
object AlarmScheduler {

    private const val REQUEST_CODE = 42
    const val EXTRA_SHIFT_START_MILLIS = "shift_start_millis"
    const val EXTRA_MINUTES_TO_SHIFT = "minutes_to_shift"
    private const val LOOKAHEAD_DAYS = 40
    private const val DEFAULT_MINUTES_BEFORE = 60

    /** Пересчитывает и выставляет будильник на ближайшую рабочую смену. */
    suspend fun scheduleNextAlarm(context: Context) {
        scheduleNextAlarm(context, exactAlarmsAllowed = null)
    }

    /**
     * Внутренняя точка входа для тестов: [exactAlarmsAllowed] = null —
     * использовать системную проверку разрешения, иначе — принудительное
     * значение (позволяет проверить ветку отмены без изменения системы).
     */
    internal suspend fun scheduleNextAlarm(context: Context, exactAlarmsAllowed: Boolean?) {
        try {
            scheduleNextAlarmInternal(context.applicationContext, exactAlarmsAllowed)
        } catch (t: Throwable) {
            android.util.Log.e("AlarmScheduler", "scheduleNextAlarm failed", t)
        }
    }

    private suspend fun scheduleNextAlarmInternal(
        appContext: Context,
        exactAlarmsAllowed: Boolean?
    ) {
        val db = AppDatabase.getInstance(appContext)

        val profile = activeProfileFlow(db.profileDao(), UiSettingsRepository(appContext)).first() ?: run {
            cancelAlarm(appContext)
            return
        }
        val patternEntity = db.shiftPatternDao().getByProfileId(profile.id).first()
        val shiftTypes = db.shiftTypeDao().getShiftTypes(profile.id).first()
            .map { it.toDomain() }
        val overrides = db.dayEntryDao()
            .getEntriesForMonth(profile.id, 0L, Long.MAX_VALUE).first()
            .map { it.toDomain() }

        if (patternEntity == null) {
            cancelAlarm(appContext)
            return
        }
        val pattern = patternEntity.toDomain()

        val now = LocalDateTime.now()
        val today = now.toLocalDate()

        for (offset in 0..LOOKAHEAD_DAYS) {
            val date = today.plusDays(offset.toLong())
            val plan = ShiftCalculator.getDayPlan(
                profileId = profile.id,
                date = date,
                pattern = pattern,
                overrides = overrides,
                shiftTypes = shiftTypes
            )
            val candidates = plan.workingEntries.mapNotNull { slot ->
                alarmCandidate(date, slot, shiftTypes, now)
            }
            val best = candidates.minByOrNull { it.alarmDateTime } ?: continue
            val triggerAt = best.alarmDateTime
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val minutesToShift = ((best.shiftStartMillis - System.currentTimeMillis()) / 60_000L)
                .toInt().coerceAtLeast(0)

            setAlarm(
                appContext,
                triggerAt,
                best.shiftStartMillis,
                minutesToShift,
                exactAlarmsAllowed
            )
            android.util.Log.i(
                "AlarmScheduler",
                "Alarm set: ${best.alarmDateTime} (trigger=$triggerAt, shiftStart=${best.shiftStartMillis})"
            )
            return
        }
        // Нет будущих рабочих смен — снимаем будильник.
        cancelAlarm(appContext)
    }

    private data class AlarmCandidate(
        val alarmDateTime: LocalDateTime,
        val shiftStartMillis: Long
    )

    /** Ближайший будущий будильник для одного слота; null — слот уже прошёл. */
    private fun alarmCandidate(
        date: LocalDate,
        slot: EffectiveDay,
        shiftTypes: List<ShiftType>,
        now: LocalDateTime
    ): AlarmCandidate? {
        val shiftType = slot.shiftTypeId?.let { id -> shiftTypes.firstOrNull { it.id == id } }
        val minutesBefore = shiftType?.alarmMinutesBefore ?: DEFAULT_MINUTES_BEFORE
        val alarmTime: LocalTime? = DateTimeConverters.parseTime(slot.manualAlarmTime)
            ?: slot.startTime?.minusMinutes(minutesBefore.toLong())
        val shiftStart = slot.startDateTime()
        val alarmDateTime = alarmTime?.let { date.atTime(it) }
        return if (shiftStart != null && alarmDateTime != null && alarmDateTime.isAfter(now)) {
            AlarmCandidate(
                alarmDateTime = alarmDateTime,
                shiftStartMillis = shiftStart
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            )
        } else {
            null
        }
    }

    private fun setAlarm(
        context: Context,
        triggerAtMillis: Long,
        shiftStartMillis: Long,
        minutesToShift: Int,
        exactAlarmsAllowed: Boolean?
    ) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val canExact = exactAlarmsAllowed ?: canScheduleExactAlarms(context)
        if (!canExact) {
            // Точный будильник поставить нельзя — снимаем прежний, иначе он
            // сработает по устаревшим данным (например, после восстановления бэкапа).
            // Отмена идёт по тому же PendingIntent (requestCode 42 + AlarmReceiver),
            // что и установка в setAlarmClock ниже.
            cancelAlarm(context)
            android.util.Log.w(
                "AlarmScheduler",
                "SCHEDULE_EXACT_ALARM not granted — exact alarm skipped"
            )
            return
        }
        val showIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, com.smenaday.app.MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val operation = alarmPendingIntent(context, shiftStartMillis, minutesToShift)
        alarmManager.setAlarmClock(
            AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent),
            operation
        )
    }

    fun alarmPendingIntent(
        context: Context,
        shiftStartMillis: Long = 0L,
        minutesToShift: Int = 0
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, AlarmReceiver::class.java)
            .putExtra(EXTRA_SHIFT_START_MILLIS, shiftStartMillis)
            .putExtra(EXTRA_MINUTES_TO_SHIFT, minutesToShift),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun cancelAlarm(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(alarmPendingIntent(context))
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    // ---------- entity -> domain мапперы (минимальный набор) ----------

    private fun com.smenaday.app.core.database.entity.ShiftPatternEntity.toDomain() =
        ShiftPattern(
            id = id, profileId = profileId, anchorDateUtc = anchorDateUtc,
            cycleLength = cycleLength, sequence = sequence, startDateUtc = startDateUtc
        )

    private fun com.smenaday.app.core.database.entity.ShiftTypeEntity.toDomain() = ShiftType(
        id = id, profileId = profileId, category = category,
        displayName = displayName, color = color,
        defaultStartTime = defaultStartTime, defaultEndTime = defaultEndTime,
        payMethod = payMethod, payAmount = payAmount,
        salaryNormHoursMonth = salaryNormHoursMonth,
        nightBonusType = nightBonusType, nightBonusValue = nightBonusValue,
        alarmMinutesBefore = alarmMinutesBefore, isPaid = isPaid,
        paidFixedPerDay = paidFixedPerDay,
        isFullNightShift = isFullNightShift,
        isSalaryDerived = isSalaryDerived,
        defaultBreakMinutes = defaultBreakMinutes
    )

    private fun com.smenaday.app.core.database.entity.DayEntryEntity.toDomain() =
        com.smenaday.app.core.model.domain.DayEntry(
            id = id, profileId = profileId, dateUtc = dateUtc, sortOrder = sortOrder,
            shiftTypeId = shiftTypeId, customStartTime = customStartTime,
            customEndTime = customEndTime, manualAlarmTime = manualAlarmTime,
            customPayAmount = customPayAmount, breakMinutes = breakMinutes
        )
}
