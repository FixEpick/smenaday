package com.smenaday.app.core.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.smenaday.app.core.reminder.ReminderScheduler
import kotlinx.coroutines.runBlocking

/**
 * Перезагрузка / смена времени / смена часового пояса —
 * AlarmManager и WorkManager сами восстанавливаются,
 * но перестраховываемся явным пересчётом.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                runBlocking {
                    AlarmScheduler.scheduleNextAlarm(appContext)
                    ReminderScheduler.scheduleAll(appContext)
                }
            } finally {
                pendingResult.finish()
            }
        }.start()
    }
}
