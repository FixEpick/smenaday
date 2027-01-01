package com.smenaday.app.core.alarm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.smenaday.app.MainActivity
import com.smenaday.app.R
import com.smenaday.app.core.util.DurationFormatter

object NotificationHelper {

    const val CHANNEL_ALARMS = "shift_alarms"
    const val CHANNEL_REMINDERS = "reminders"

    /** Канал ongoing-уведомления таймера смены (без звука и без всплывания). */
    const val CHANNEL_SESSION = "shift_session"
    private const val NOTIF_ID_ALARM = 1001
    private const val NOTIF_ID_CLOCK_OUT = 1003
    private const val NOTIF_ID_REMINDER_BASE = 2000

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALARMS,
                context.getString(R.string.notif_channel_alarms),
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = context.getString(R.string.notif_channel_alarms_desc) }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_REMINDERS,
                context.getString(R.string.notif_channel_reminders),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = context.getString(R.string.notif_channel_reminders_desc) }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SESSION,
                context.getString(R.string.notif_channel_session),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = context.getString(R.string.notif_channel_session_desc) }
        )
    }

    internal fun openAppIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    /** Уведомление о скорой смене. [minutesToShift] <= 0 → «пора вставать». */
    fun showShiftAlarm(context: Context, minutesToShift: Int) {
        ensureChannels(context)
        if (!notificationsGranted(context)) return
        val text = if (minutesToShift > 0) {
            context.getString(
                R.string.alarm_soon,
                DurationFormatter.format(context, minutesToShift.toLong())
            )
        } else {
            context.getString(R.string.alarm_now)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ALARMS)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_ALARM, notification)
        } catch (e: SecurityException) {
            // Разрешение отозвано между проверкой и отправкой
        }
    }

    fun showReminder(context: Context, reminderId: Long, message: String) {
        ensureChannels(context)
        if (!notificationsGranted(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        try {
            NotificationManagerCompat.from(context)
                .notify((NOTIF_ID_REMINDER_BASE + reminderId).toInt(), notification)
        } catch (e: SecurityException) {
            // Разрешение отозвано между проверкой и отправкой
        }
    }

    /** Напоминание «смена идёт дольше плана» (алерт clock-out). */
    fun showClockOutReminder(context: Context) {
        ensureChannels(context)
        if (!notificationsGranted(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(context.getString(R.string.notif_clock_out_title))
            .setContentText(context.getString(R.string.notif_clock_out_text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_CLOCK_OUT, notification)
        } catch (e: SecurityException) {
            // Разрешение отозвано между проверкой и отправкой
        }
    }

    /**
     * Снимает уведомления будильника смены и напоминания clock-out.
     * После восстановления бэкапа они относятся к удалённым данным и неактуальны;
     * уведомление активной сессии (1002) снимается отдельно через SessionNotifier.cancel.
     */
    fun cancelShiftAlerts(context: Context) {
        val manager = NotificationManagerCompat.from(context.applicationContext)
        manager.cancel(NOTIF_ID_ALARM)
        manager.cancel(NOTIF_ID_CLOCK_OUT)
    }

    fun notificationsGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
