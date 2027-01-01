package com.smenaday.app.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smenaday.app.core.timer.TimeTrackRepository

/**
 * Выполняет быстрое действие виджета над таймером активного профиля:
 * start / stop через [TimeTrackRepository]. После действия просит
 * существующий [WidgetScheduler] обновить все экземпляры виджета.
 */
class WidgetSessionWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    @Suppress("TooGenericExceptionCaught")
    override suspend fun doWork(): Result {
        val appContext = applicationContext
        return try {
            val repository = TimeTrackRepository(appContext)
            when (inputData.getString(KEY_ACTION)) {
                SessionQuickActionCallback.ACTION_START -> repository.start()
                SessionQuickActionCallback.ACTION_STOP -> repository.stop()
                else -> Unit
            }
            // Подпись кнопки и часы должны обновиться сразу после действия
            WidgetScheduler.scheduleNow(appContext)
            Result.success()
        } catch (t: Throwable) {
            android.util.Log.e(TAG, "doWork failed", t)
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "smenaday_widget_session_action"
        const val KEY_ACTION = "widget_session_action"
        private const val TAG = "WidgetSessionWorker"
    }
}
