package com.smenaday.app.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf

/**
 * Быстрое действие виджета: «Старт» / «Завершить».
 * Сам ActionCallback только ставит задачу в WorkManager — тяжёлая работа
 * с БД выполняется в [WidgetSessionWorker] (активный профиль, TimeTrackRepository).
 */
class SessionQuickActionCallback : ActionCallback {

    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val action = parameters[PARAM_ACTION] ?: ACTION_START
        val request = OneTimeWorkRequestBuilder<WidgetSessionWorker>()
            .setInputData(workDataOf(WidgetSessionWorker.KEY_ACTION to action))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            WidgetSessionWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    companion object {
        val PARAM_ACTION = ActionParameters.Key<String>(WidgetSessionWorker.KEY_ACTION)
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
    }
}
