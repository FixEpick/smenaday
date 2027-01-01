package com.smenaday.app.core.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.smenaday.app.core.alarm.NotificationHelper
import com.smenaday.app.core.database.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Срабатывание напоминания clock-out: «смена идёт дольше плана». */
class ClockOutReminderReceiver : BroadcastReceiver() {

    // BroadcastReceiver: любая ошибка не должна ронять процесс
    @Suppress("TooGenericExceptionCaught")
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val session = AppDatabase.getInstance(appContext).activeSessionDao().get()
                // Показываем только если смена всё ещё идёт (не завершена и не на паузе)
                if (session != null && session.pausedAt == null) {
                    NotificationHelper.showClockOutReminder(appContext)
                }
            } catch (t: Throwable) {
                android.util.Log.e("ClockOutReminderReceiver", "show reminder failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
