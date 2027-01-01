package com.smenaday.app.core.datastore

import android.content.Context
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

private const val TAG = "AppLanguage"

/** Применяет язык к приложению существующим механизмом и пересоздаёт Activity. */
fun applyAppLanguage(language: AppLanguage) {
    val locales = when (language) {
        AppLanguage.SYSTEM -> LocaleListCompat.getEmptyLocaleList()
        AppLanguage.RU -> LocaleListCompat.forLanguageTags("ru")
        AppLanguage.EN -> LocaleListCompat.forLanguageTags("en")
    }
    AppCompatDelegate.setApplicationLocales(locales)
    // Страховка: если система не пересоздала Activity — пересоздаём вручную.
    LocaleReloader.onLanguageChanged?.invoke()
}

/** Создаёт единый контроллер языка с боевыми зависимостями. */
fun createAppLanguageController(
    context: Context,
    store: LanguageStore
): AppLanguageController = AppLanguageController(
    store = store,
    mirror = LanguageMirror(context),
    applyToApp = ::applyAppLanguage,
    onFailure = { message, error -> Log.w(TAG, message, error) }
)
