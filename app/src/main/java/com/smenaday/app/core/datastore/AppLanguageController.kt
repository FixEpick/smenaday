package com.smenaday.app.core.datastore

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/** Источник истины языка. */
interface LanguageStore {
    val language: Flow<AppLanguage>
    suspend fun setLanguage(language: AppLanguage)
}

enum class LanguageWriteResult {
    SUCCESS,
    DATA_STORE_FAILED,
    MIRROR_FAILED
}

/**
 * Единый путь изменения и сверки языка.
 *
 * Порядок записи: сначала DataStore (источник истины), затем синхронное зеркало.
 * При ошибке записи в DataStore зеркало не меняется. При ошибке записи зеркала
 * DataStore остаётся источником истины, а зеркало восстанавливается при
 * следующей сверке после старта. Зеркало никогда не пишет в DataStore.
 */
class AppLanguageController(
    private val store: LanguageStore,
    private val mirror: LanguageMirror,
    private val applyToApp: (AppLanguage) -> Unit = {},
    private val onFailure: (String, Throwable?) -> Unit = { _, _ -> },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mutex: Mutex = sharedMutex,
) {
    /**
     * Меняет язык: DataStore → зеркало → применение локали.
     * Локаль применяется только после успешной записи обоих хранилищ.
     */
    suspend fun setLanguage(language: AppLanguage): LanguageWriteResult = mutex.withLock {
        val result = withContext(ioDispatcher) {
            try {
                store.setLanguage(language)
            } catch (e: IOException) {
                onFailure("Не удалось записать язык в DataStore", e)
                return@withContext LanguageWriteResult.DATA_STORE_FAILED
            }
            if (!mirror.write(language)) {
                onFailure("Не удалось записать язык в загрузочное зеркало", null)
                return@withContext LanguageWriteResult.MIRROR_FAILED
            }
            LanguageWriteResult.SUCCESS
        }
        if (result == LanguageWriteResult.SUCCESS) {
            applyToApp(language)
        }
        result
    }

    /**
     * Сверка после старта. DataStore — источник истины:
     * расхождение исправляется записью в зеркало (обратно DataStore не пишется).
     * Возвращает true, если применён язык, отличный от [appliedLanguage].
     */
    suspend fun reconcile(appliedLanguage: AppLanguage): Boolean = mutex.withLock {
        val storedLanguage: AppLanguage? = withContext(ioDispatcher) {
            val language = try {
                store.language.first()
            } catch (e: IOException) {
                onFailure("Не удалось прочитать язык из DataStore", e)
                return@withContext null
            }
            if (!mirror.matches(language) && !mirror.write(language)) {
                onFailure("Не удалось восстановить загрузочное зеркало языка", null)
                return@withContext null
            }
            language
        }
        if (storedLanguage == null) return@withLock false
        if (storedLanguage == appliedLanguage) return@withLock false
        applyToApp(storedLanguage)
        true
    }

    companion object {
        private val sharedMutex = Mutex()
    }
}
