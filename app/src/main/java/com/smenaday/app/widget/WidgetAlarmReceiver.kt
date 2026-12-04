package com.smenaday.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Тик-обновление виджетов в окне ≤30 минут до смены / во время смены.
 * После каждого тика перепланирует следующий, пока окно актуально.
 */
class WidgetAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != WidgetScheduler.TICK_ACTION) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                updateAllWidgets(context)
                WidgetScheduler.scheduleNearShiftTick(context)
            } catch (t: Throwable) {
                android.util.Log.e("WidgetAlarmReceiver", "tick failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
