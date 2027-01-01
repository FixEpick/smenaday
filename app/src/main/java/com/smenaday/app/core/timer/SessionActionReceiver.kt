package com.smenaday.app.core.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Кнопки ongoing-уведомления: Пауза / Продолжить / Завершить. */
class SessionActionReceiver : BroadcastReceiver() {

    // BroadcastReceiver: любая ошибка не должна ронять процесс
    @Suppress("TooGenericExceptionCaught")
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val repository = TimeTrackRepository(appContext)
                when (action) {
                    ACTION_PAUSE -> repository.pause()
                    ACTION_RESUME -> repository.resume()
                    ACTION_STOP -> repository.stop()
                }
            } catch (t: Throwable) {
                android.util.Log.e("SessionActionReceiver", "action $action failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.smenaday.app.action.SESSION_PAUSE"
        const val ACTION_RESUME = "com.smenaday.app.action.SESSION_RESUME"
        const val ACTION_STOP = "com.smenaday.app.action.SESSION_STOP"
    }
}
