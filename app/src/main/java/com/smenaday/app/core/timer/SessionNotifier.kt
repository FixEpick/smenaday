package com.smenaday.app.core.timer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.smenaday.app.R
import com.smenaday.app.core.alarm.NotificationHelper
import com.smenaday.app.core.database.entity.ActiveSessionEntity
import com.smenaday.app.core.util.DurationFormatter
import java.time.Instant
import java.time.ZoneId
import java.util.Date

/**
 * Ongoing-уведомление активной смены с действиями «Пауза / Продолжить» и «Завершить».
 *
 * Foreground-сервис не используется намеренно: таймер живёт в БД, а живой счётчик
 * рисует сама система через `setUsesChronometer` — приложению не нужно просыпаться
 * каждую секунду. Уведомление обновляется только при смене состояния
 * (старт / пауза / продолжение / завершение).
 */
object SessionNotifier {

    private const val NOTIF_ID_SESSION = 1002
    private const val REQ_PAUSE_RESUME = 51
    private const val REQ_STOP = 52
    private const val TAG = "SessionNotifier"

    fun show(context: Context, session: ActiveSessionEntity) {
        NotificationHelper.ensureChannels(context)
        if (!NotificationHelper.notificationsGranted(context)) return

        val paused = session.pausedAt != null
        val builder = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_SESSION)
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setContentTitle(context.getString(R.string.notif_session_title))
            .setContentText(sessionText(context, session))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(NotificationHelper.openAppIntent(context))

        if (paused) {
            builder.addAction(
                0, context.getString(R.string.timer_resume),
                actionIntent(context, SessionActionReceiver.ACTION_RESUME, REQ_PAUSE_RESUME)
            )
        } else {
            // Хронометр стартует с «начала минус завершённые паузы» — система тикает сама
            builder.setUsesChronometer(true)
                .setWhen(session.startedAt + session.pausedTotalMs.coerceAtLeast(0L))
            builder.addAction(
                0, context.getString(R.string.timer_pause),
                actionIntent(context, SessionActionReceiver.ACTION_PAUSE, REQ_PAUSE_RESUME)
            )
        }
        builder.addAction(
            0, context.getString(R.string.timer_stop),
            actionIntent(context, SessionActionReceiver.ACTION_STOP, REQ_STOP)
        )

        try {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_SESSION, builder.build())
        } catch (e: SecurityException) {
            android.util.Log.w(TAG, "session notification not shown", e)
        }
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIF_ID_SESSION)
    }

    private fun sessionText(context: Context, session: ActiveSessionEntity): String {
        val pausedAt = session.pausedAt
        if (pausedAt != null) {
            val elapsed = SessionCalculator.elapsedMs(
                session.startedAt, pausedAt, session.pausedTotalMs, System.currentTimeMillis()
            )
            return context.getString(
                R.string.notif_session_paused,
                DurationFormatter.formatShort(
                    context, SessionCalculator.toMinutes(elapsed).toLong()
                )
            )
        }
        val start = Instant.ofEpochMilli(session.startedAt).atZone(ZoneId.systemDefault())
        val time = DateFormat.getTimeFormat(context).format(Date.from(start.toInstant()))
        return context.getString(R.string.notif_session_since, time)
    }

    private fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, SessionActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
