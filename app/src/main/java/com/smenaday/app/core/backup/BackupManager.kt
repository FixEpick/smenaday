package com.smenaday.app.core.backup

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.smenaday.app.core.export.ProfileTransfer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private val Context.backupDataStore: DataStore<Preferences> by preferencesDataStore(name = "backup_settings")

/** Настройки локального бэкапа. */
data class BackupSettings(
    val autoEnabled: Boolean = false,
    /** Время последнего успешного бэкапа (millis), null — ещё не было. */
    val lastBackupAt: Long? = null
)

/**
 * Локальное резервное копирование БД.
 * - периодическая задача WorkManager (раз в 7 дней), переживает перезагрузку;
 * - файл пишется через MediaStore в Downloads/SmenaDay/Backups/ (без разрешений на Android 10+);
 * - настройки (авто-бэкап, дата последнего бэкапа) — в DataStore.
 */
object BackupManager {

    private const val PERIODIC_WORK = "smenaday_backup_periodic"
    private const val ONE_TIME_WORK = "smenaday_backup_now"
    private const val RELATIVE_DIR = "Download/SmenaDay/Backups"

    private val KEY_AUTO = booleanPreferencesKey("auto_backup_enabled")
    private val KEY_LAST = longPreferencesKey("last_backup_at")

    /** Поток настроек бэкапа (для UI). */
    fun observe(context: Context): Flow<BackupSettings> =
        context.backupDataStore.data.map { prefs ->
            BackupSettings(
                autoEnabled = prefs[KEY_AUTO] ?: false,
                lastBackupAt = prefs[KEY_LAST]
            )
        }

    // ---------- Settings ----------

    suspend fun setAutoEnabled(context: Context, enabled: Boolean) {
        context.backupDataStore.edit { it[KEY_AUTO] = enabled }
        if (enabled) schedulePeriodic(context) else cancelPeriodic(context)
    }

    suspend fun isAutoEnabled(context: Context): Boolean =
        context.backupDataStore.data.first()[KEY_AUTO] ?: false

    suspend fun lastBackupAt(context: Context): Long? =
        context.backupDataStore.data.first()[KEY_LAST]

    // ---------- WorkManager ----------

    fun schedulePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<BackupWorker>(7, TimeUnit.DAYS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancelPeriodic(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK)
    }

    /** Мгновенный бэкап (кнопка «Сделать бэкап сейчас»). */
    fun runNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<BackupWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            ONE_TIME_WORK,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /** Вызывается из BackupWorker. true — файл записан. */
    suspend fun performBackup(context: Context): Boolean {
        return try {
            val bytes = ProfileTransfer.exportFullDatabaseBackup(context)
            saveToDownloads(context, bytes)
            context.backupDataStore.edit { it[KEY_LAST] = System.currentTimeMillis() }
            true
        } catch (t: Throwable) {
            android.util.Log.e("BackupManager", "backup failed", t)
            false
        }
    }

    // ---------- MediaStore ----------

    private fun saveToDownloads(context: Context, bytes: ByteArray) {
        val name = backupFileName()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, RELATIVE_DIR)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore insert failed")
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("openOutputStream failed")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            // API < 29: публичная папка Downloads недоступна без разрешения —
            // складываем в app-specific каталог Downloads.
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                "SmenaDay/Backups"
            )
            dir.mkdirs()
            File(dir, name).writeBytes(bytes)
        }
    }

    private fun backupFileName(): String {
        val stamp = SimpleDateFormat("yyyy_MM_dd", Locale.US).format(Date())
        return "smenaday_backup_$stamp.json"
    }
}
