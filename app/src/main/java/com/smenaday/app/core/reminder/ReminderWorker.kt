package com.smenaday.app.core.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.smenaday.app.core.alarm.NotificationHelper

/** Показывает уведомление-напоминание в назначенное время. */
class ReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val reminderId = inputData.getLong(KEY_REMINDER_ID, 0L)
        val message = inputData.getString(KEY_MESSAGE) ?: return Result.success()
        NotificationHelper.showReminder(applicationContext, reminderId, message)
        return Result.success()
    }

    companion object {
        const val KEY_REMINDER_ID = "reminder_id"
        const val KEY_MESSAGE = "message"

        fun inputData(reminderId: Long, message: String): Data =
            Data.Builder()
                .putLong(KEY_REMINDER_ID, reminderId)
                .putString(KEY_MESSAGE, message)
                .build()
    }
}
