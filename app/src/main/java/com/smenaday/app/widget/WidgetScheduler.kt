package com.smenaday.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Планировщик обновлений виджетов.
 * - Периодика: каждые 30 мин (KEEP — не дублируется).
 * - По требованию: при изменении данных в приложении (REPLACE — схлопывает серию).
 * - Точный тик: каждые ~10 мин, пока до смены ≤30 мин или смена идёт
 *   (inexact alarm — точность не критична, разрешение не требуется).
 */
object WidgetScheduler {

    private const val PERIODIC_WORK = "smenaday_widget_periodic"
    private const val NOW_WORK = "smenaday_widget_now"
    internal const val TICK_ACTION = "com.smenaday.app.action.WIDGET_TICK"
    internal const val DAILY_ACTION = "com.smenaday.app.action.WIDGET_DAILY"
    private const val TICK_REQUEST_CODE = 42
    private const val DAILY_REQUEST_CODE = 43
    private const val NEAR_WINDOW_MINUTES = 30L
    private const val TICK_INTERVAL_MINUTES = 10L

    /** Небольшая задержка после полуночи: гарантирует, что LocalDate уже новая. */
    private const val MIDNIGHT_OFFSET_SECONDS = 5L

    /** Периодическое обновление каждые 30 минут (вызывать при старте приложения/буте). */
    fun ensurePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<WidgetUpdateWorker>(
            30, TimeUnit.MINUTES
        ).build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /** Немедленное обновление после изменения данных (смены/настройки). */
    fun scheduleNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<WidgetUpdateWorker>().build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            NOW_WORK,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /**
     * Планирует/отменяет тик-обновления маленького виджета:
     * активны, пока now ∈ [start-30мин, end) ближайшей рабочей смены.
     * Вызывается из Worker'а и из тик-ресивера (suspend).
     */
    suspend fun scheduleNearShiftTick(context: Context) {
        val appContext = context.applicationContext
        val boundary = WidgetDataLoader.nextShiftBoundary(appContext)
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = tickPendingIntent(appContext)

        if (boundary == null) {
            alarmManager.cancel(pendingIntent)
            return
        }
        val (start, end) = boundary
        val now = LocalDateTime.now()
        val windowStart = start.minusMinutes(NEAR_WINDOW_MINUTES)

        if (now.isBefore(windowStart) || !now.isBefore(end)) {
            // До окна далеко или смена уже закончилась — тик не нужен
            alarmManager.cancel(pendingIntent)
            return
        }

        val triggerAt = now.plusMinutes(TICK_INTERVAL_MINUTES)
        val triggerAtMs = triggerAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMs,
                pendingIntent
            )
        }.onFailure {
            android.util.Log.e("WidgetScheduler", "setAndAllowWhileIdle failed", it)
        }
    }

    /**
     * Ежедневное обновление виджета сразу после полуночи: WorkManager
     * в Doze может не запуститься ночью, а «сегодня» должно смениться.
     * Inexact alarm — точность до нескольких минут здесь допустима.
     */
    fun scheduleDailyRefresh(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val triggerAtMs = nextMidnightMillis(
            LocalDateTime.now(), ZoneId.systemDefault()
        )
        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMs,
                dailyPendingIntent(appContext)
            )
        }.onFailure {
            android.util.Log.e("WidgetScheduler", "scheduleDailyRefresh failed", it)
        }
    }

    /** Ближайшая полночь (плюс [MIDNIGHT_OFFSET_SECONDS]) строго после [now]. */
    internal fun nextMidnightMillis(now: LocalDateTime, zone: ZoneId): Long =
        now.toLocalDate().plusDays(1).atStartOfDay(zone)
            .plusSeconds(MIDNIGHT_OFFSET_SECONDS)
            .toInstant().toEpochMilli()

    internal fun dailyPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context.applicationContext,
            DAILY_REQUEST_CODE,
            Intent(context.applicationContext, WidgetAlarmReceiver::class.java)
                .setAction(DAILY_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    internal fun tickPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context.applicationContext,
            TICK_REQUEST_CODE,
            Intent(context.applicationContext, WidgetAlarmReceiver::class.java)
                .setAction(TICK_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
