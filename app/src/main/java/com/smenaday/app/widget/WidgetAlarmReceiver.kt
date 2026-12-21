package com.smenaday.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Тик-обновление виджетов в окне ≤30 минут до смены / во время смены
 * и ежедневное обновление сразу после полуночи (смена «сегодня»).
 * После каждого тика перепланирует следующий, пока окно актуально.
 */
class WidgetAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val isDaily = intent.action == WidgetScheduler.DAILY_ACTION
        if (intent.action != WidgetScheduler.TICK_ACTION && !isDaily) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                if (isDaily) {
                    // Новая дата: кэш статистики мог остаться за прошлый месяц
                    WidgetDataLoader.refreshStatsCache(context)
                }
                updateAllWidgets(context)
                WidgetScheduler.scheduleNearShiftTick(context)
                if (isDaily) WidgetScheduler.scheduleDailyRefresh(context)
            } catch (t: Throwable) {
                android.util.Log.e("WidgetAlarmReceiver", "tick failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
