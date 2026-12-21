package com.smenaday.app.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Фоновое обновление виджетов: пересчёт кэша статистики,
 * обновление всех экземпляров и планирование тик-обновлений.
 */
class WidgetUpdateWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val appContext = applicationContext
            WidgetDataLoader.refreshStatsCache(appContext)
            updateAllWidgets(appContext)
            WidgetScheduler.scheduleNearShiftTick(appContext)
            WidgetScheduler.scheduleDailyRefresh(appContext)
            Result.success()
        } catch (t: Throwable) {
            android.util.Log.e("WidgetUpdateWorker", "doWork failed", t)
            Result.retry()
        }
    }
}
