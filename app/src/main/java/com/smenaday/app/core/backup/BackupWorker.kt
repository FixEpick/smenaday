package com.smenaday.app.core.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Фоновая задача бэкапа: сериализует всю БД в JSON
 * и сохраняет файл в Downloads/SmenaDay/Backups/ через MediaStore.
 * При ошибке — retry (WorkManager сам повторит с backoff).
 */
class BackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return if (BackupManager.performBackup(applicationContext)) {
            Result.success()
        } else {
            Result.retry()
        }
    }
}
