package com.smenaday.app.core.datastore

/**
 * Хук для принудительного пересоздания Activity после смены языка,
 * если системный механизм (setApplicationLocales) не сработал.
 */
object LocaleReloader {
    var onLanguageChanged: (() -> Unit)? = null
}
