package com.smenaday.app.core.datastore

import android.content.Context
import android.util.Log

private const val TAG = "LanguageMirror"

/** Низкоуровневое хранилище сырого кода языка для загрузочного зеркала. */
internal interface LanguageMirrorStorage {
    fun readRaw(): String?
    fun writeRaw(value: String): Boolean
}

/** Кодирование значения языка в строку и обратно. */
internal object LanguageMirrorCodec {
    fun encode(language: AppLanguage): String = language.name

    fun decode(raw: String?): AppLanguage =
        AppLanguage.entries.firstOrNull { it.name == raw } ?: AppLanguage.SYSTEM
}

private class SharedPreferencesLanguageMirrorStorage(context: Context) : LanguageMirrorStorage {
    private val appContext = context.applicationContext ?: context
    private val prefs by lazy {
        appContext.getSharedPreferences(LanguageMirror.FILE_NAME, Context.MODE_PRIVATE)
    }

    override fun readRaw(): String? = prefs.getString(LanguageMirror.KEY_LANGUAGE, null)

    override fun writeRaw(value: String): Boolean =
        prefs.edit().putString(LanguageMirror.KEY_LANGUAGE, value).commit()
}

/**
 * Синхронное загрузочное зеркало выбранного языка.
 *
 * Хранит только код языка (SYSTEM/RU/EN) и используется исключительно для
 * определения локали до первого кадра Activity. Источник истины — DataStore.
 */
class LanguageMirror internal constructor(
    private val storage: LanguageMirrorStorage,
    private val onFailure: (String, Throwable?) -> Unit = { _, _ -> },
) {
    constructor(context: Context) : this(
        SharedPreferencesLanguageMirrorStorage(context),
        { message, error -> Log.w(TAG, message, error) },
    )

    /** Отсутствующее, некорректное значение или ошибка чтения дают SYSTEM. */
    @Suppress("TooGenericExceptionCaught")
    fun read(): AppLanguage = try {
        LanguageMirrorCodec.decode(storage.readRaw())
    } catch (e: RuntimeException) {
        onFailure("Не удалось прочитать загрузочное зеркало языка", e)
        AppLanguage.SYSTEM
    }

    /** Возвращает true, только если значение достоверно записано. */
    @Suppress("TooGenericExceptionCaught")
    fun write(language: AppLanguage): Boolean = try {
        storage.writeRaw(LanguageMirrorCodec.encode(language))
    } catch (e: RuntimeException) {
        onFailure("Не удалось записать загрузочное зеркало языка", e)
        false
    }

    /** Совпадает ли сохранённое сырое значение с каноническим кодом [language]. */
    @Suppress("TooGenericExceptionCaught")
    fun matches(language: AppLanguage): Boolean = try {
        storage.readRaw() == LanguageMirrorCodec.encode(language)
    } catch (e: RuntimeException) {
        onFailure("Не удалось сверить загрузочное зеркало языка", e)
        false
    }

    companion object {
        const val FILE_NAME = "language_mirror"
        const val KEY_LANGUAGE = "language_code"
    }
}
