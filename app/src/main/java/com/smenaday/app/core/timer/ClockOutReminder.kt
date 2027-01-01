package com.smenaday.app.core.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.smenaday.app.core.alarm.AlarmScheduler

/**
 * Напоминание clock-out: «смена идёт дольше плана».
 *
 * Планируется на [DELAY_AFTER_PLAN_MS] позже планового конца смены ([plannedEndAt]).
 * Снимается при постановке на паузу и при завершении смены; при продолжении — ставится заново.
 * Используется обычный exact-alarm (не setAlarmClock), чтобы не занимать «будильник» в статус-баре.
 */
object ClockOutReminder {

    private const val REQUEST_CODE = 43
    private const val TAG = "ClockOutReminder"

    /** Задержка после планового конца смены, мс. */
    const val DELAY_AFTER_PLAN_MS = 10 * 60_000L

    fun schedule(context: Context, plannedEndAt: Long?) {
        val appContext = context.applicationContext
        val triggerAt = plannedEndAt?.plus(DELAY_AFTER_PLAN_MS)
        if (triggerAt == null || triggerAt <= System.currentTimeMillis()) {
            // План не известен или уже в прошлом — напоминание не нужно
            cancel(appContext)
        } else {
            scheduleAlarm(appContext, triggerAt)
        }
    }

    private fun scheduleAlarm(appContext: Context, triggerAt: Long) {
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val operation = pendingIntent(appContext)
        try {
            if (AlarmScheduler.canScheduleExactAlarms(appContext)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
            }
        } catch (e: SecurityException) {
            android.util.Log.w(TAG, "clock-out reminder not scheduled", e)
        }
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(pendingIntent(appContext))
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, ClockOutReminderReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}
