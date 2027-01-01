package com.smenaday.app.core.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.smenaday.app.core.alarm.NotificationHelper
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.ReminderEntity
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.datastore.activeProfileFlow
import com.smenaday.app.core.domain.DateTimeConverters
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime

/** Допуск на расхождение часов при проверке времени срабатывания. */
private const val FUTURE_TOLERANCE_MINUTES = 1L

/** Показывает уведомление-напоминание в назначенное время. */
class ReminderWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val reminderId = inputData.getLong(KEY_REMINDER_ID, 0L)
        val message = inputData.getString(KEY_MESSAGE)
        if (message != null) {
            val appContext = applicationContext
            val db = AppDatabase.getInstance(appContext)
            // Напоминание могли удалить, выключить или перенести, пока задача ждала
            // в очереди (в том числе после восстановления бэкапа) — проверяем
            // актуальные данные, а не только данные задачи.
            val reminder = db.reminderDao().getById(reminderId)
            val activeProfile = activeProfileFlow(db.profileDao(), UiSettingsRepository(appContext))
                .first()
            val relevant = isReminderRelevant(
                reminder = reminder,
                expectedMessage = message,
                activeProfileId = activeProfile?.id,
                now = LocalDateTime.now()
            )
            if (relevant) {
                NotificationHelper.showReminder(
                    appContext,
                    reminderId,
                    reminder?.message ?: message
                )
            }
        }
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

/**
 * Актуально ли напоминание для показа уведомления сейчас: существует, включено,
 * текст совпадает с поставленной задачей, время уже наступило и напоминание
 * принадлежит активному профилю (планируются только его напоминания).
 */
internal fun isReminderRelevant(
    reminder: ReminderEntity?,
    expectedMessage: String,
    activeProfileId: Long?,
    now: LocalDateTime
): Boolean {
    val time = DateTimeConverters.parseTime(reminder?.timeOfDay)
    val trigger = if (reminder != null && time != null) {
        LocalDateTime.of(DateTimeConverters.utcMillisToLocalDate(reminder.dateUtc), time)
    } else {
        null
    }
    return reminder != null &&
        reminder.isEnabled &&
        reminder.message == expectedMessage &&
        activeProfileId != null &&
        reminder.profileId == activeProfileId &&
        trigger != null &&
        !trigger.isAfter(now.plusMinutes(FUTURE_TOLERANCE_MINUTES))
}
