package com.smenaday.app.core.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.smenaday.app.core.reminder.ReminderScheduler
import com.smenaday.app.core.timer.TimeTrackRepository
import com.smenaday.app.widget.WidgetScheduler
import kotlinx.coroutines.runBlocking

/**
 * Перезагрузка / смена времени / смена часового пояса —
 * AlarmManager и WorkManager сами восстанавливаются,
 * но перестраховываемся явным пересчётом.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> Unit
            else -> return
        }
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                runBlocking {
                    AlarmScheduler.scheduleNextAlarm(appContext)
                    ReminderScheduler.scheduleAll(appContext)
                    // Активная смена таймера: уведомление и напоминание clock-out
                    TimeTrackRepository(appContext).restore()
                    WidgetScheduler.ensurePeriodic(appContext)
                    WidgetScheduler.scheduleNow(appContext)
                    WidgetScheduler.scheduleDailyRefresh(appContext)
                }
            } finally {
                pendingResult.finish()
            }
        }.start()
    }
}
