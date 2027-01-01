package com.smenaday.app.core.reminder

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.datastore.activeProfileFlow
import com.smenaday.app.core.domain.DateTimeConverters
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.Duration

/**
 * Ставит WorkManager-задачи для всех включённых напоминаний.
 * Точность до минуты достаточна — AlarmManager не нужен.
 */
object ReminderScheduler {

    suspend fun scheduleAll(context: Context) {
        val appContext = context.applicationContext
        val db = AppDatabase.getInstance(appContext)
        val profile = activeProfileFlow(db.profileDao(), UiSettingsRepository(appContext)).first() ?: return
        val reminders = db.reminderDao().getByProfileId(profile.id).first()
        val workManager = WorkManager.getInstance(appContext)
        val now = LocalDateTime.now()

        reminders.forEach { reminder ->
            if (!reminder.isEnabled) {
                workManager.cancelUniqueWork(workName(reminder.id))
                return@forEach
            }
            val date = DateTimeConverters.utcMillisToLocalDate(reminder.dateUtc)
            val time: LocalTime = DateTimeConverters.parseTime(reminder.timeOfDay) ?: return@forEach
            val trigger = LocalDateTime.of(date, time)
            if (!trigger.isAfter(now)) return@forEach // прошедшее не планируем

            val delay = Duration.between(now, trigger)
            val request = OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delay)
                .setInputData(ReminderWorker.inputData(reminder.id, reminder.message))
                .build()
            workManager.enqueueUniqueWork(
                workName(reminder.id),
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    fun cancel(context: Context, reminderId: Long) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(workName(reminderId))
    }

    private fun workName(reminderId: Long) = "reminder_$reminderId"
}
