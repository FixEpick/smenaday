package com.smenaday.app.core.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.smenaday.app.core.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Срабатывание будильника: уведомление + пересчёт следующего. */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                // Точный остаток считаем в момент показа: зарезервированное значение
                // могло устареть, пока будильник ждал срабатывания.
                val shiftStartMillis = intent.getLongExtra(
                    AlarmScheduler.EXTRA_SHIFT_START_MILLIS, 0L
                )
                val minutesToShift = if (shiftStartMillis > 0L) {
                    ((shiftStartMillis - System.currentTimeMillis()) / 60_000L)
                        .toInt().coerceAtLeast(0)
                } else {
                    intent.getIntExtra(AlarmScheduler.EXTRA_MINUTES_TO_SHIFT, 0)
                }
                NotificationHelper.showShiftAlarm(appContext, minutesToShift)
                // Сразу планируем следующий будильник.
                AlarmScheduler.scheduleNextAlarm(appContext)
                ReminderScheduler.scheduleAll(appContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
