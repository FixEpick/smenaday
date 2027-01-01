package com.smenaday.app.core.reminder

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.datastore.activeProfileFlow
import com.smenaday.app.core.domain.DateTimeConverters
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Ставит WorkManager-задачи для всех включённых напоминаний активного профиля.
 * Точность до минуты достаточна — AlarmManager не нужен.
 *
 * Все задачи напоминаний помечаются общим тегом [TAG_ALL]. Перед постановкой
 * актуальных задач прежние задачи этого тега снимаются целиком, поэтому после
 * восстановления бэкапа или смены профиля в очереди не остаётся напоминаний
 * удалённых данных.
 */
object ReminderScheduler {

    /** Общий тег всех задач напоминаний — по нему снимаются устаревшие. */
    internal const val TAG_ALL = "smenaday_reminder"

    suspend fun scheduleAll(context: Context) {
        val appContext = context.applicationContext
        val db = AppDatabase.getInstance(appContext)
        val workManager = WorkManager.getInstance(appContext)

        // Отмена в WorkManager асинхронная: дожидаемся её завершения, чтобы
        // новая постановка не гонялась с ещё не отменёнными задачами.
        runCatching { workManager.cancelAllWorkByTag(TAG_ALL).await() }

        val profile = activeProfileFlow(db.profileDao(), UiSettingsRepository(appContext))
            .first() ?: return
        val reminders = db.reminderDao().getByProfileId(profile.id).first()
        val now = LocalDateTime.now()

        reminders.forEach { reminder ->
            if (!reminder.isEnabled) return@forEach
            val date = DateTimeConverters.utcMillisToLocalDate(reminder.dateUtc)
            val time: LocalTime = DateTimeConverters.parseTime(reminder.timeOfDay) ?: return@forEach
            val trigger = LocalDateTime.of(date, time)
            if (!trigger.isAfter(now)) return@forEach // прошедшее не планируем

            val delay = Duration.between(now, trigger)
            val request = OneTimeWorkRequestBuilder<ReminderWorker>()
                .addTag(TAG_ALL)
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

    internal fun workName(reminderId: Long) = "reminder_$reminderId"
}
