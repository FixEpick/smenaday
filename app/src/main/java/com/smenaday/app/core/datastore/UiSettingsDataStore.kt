package com.smenaday.app.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin

/**
 * Единственный экземпляр DataStore с настройками UI на процесс.
 *
 * Повреждённый файл заменяется пустыми настройками: приложение продолжает
 * запускаться, использует безопасные значения по умолчанию и может писать
 * настройки заново.
 */
internal object UiSettingsDataStore {

    private const val FILE_NAME = "ui_settings"

    private class Holder(
        val dataStore: DataStore<Preferences>,
        val scope: CoroutineScope,
    )

    @Volatile
    private var holder: Holder? = null

    fun get(context: Context): DataStore<Preferences> {
        holder?.let { return it.dataStore }
        val appContext = context.applicationContext ?: context
        return synchronized(this) {
            holder?.dataStore ?: createHolder(appContext).also { holder = it }.dataStore
        }
    }

    private fun createHolder(context: Context): Holder {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = scope,
            produceFile = { context.preferencesDataStoreFile(FILE_NAME) },
        )
        return Holder(dataStore, scope)
    }

    /** Только для тестов: сбрасывает кэш, чтобы DataStore перечитал файл с диска. */
    internal suspend fun resetForTests() {
        val previous = synchronized(this) {
            val current = holder
            holder = null
            current
        }
        previous?.scope?.coroutineContext?.get(Job)?.cancelAndJoin()
    }
}
