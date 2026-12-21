package com.smenaday.app.ui.feature.calendar

/**
 * Чистая (без Android-зависимостей) сборка текстов колонки «Сегодня / Далее»:
 * первая строка — «Сегодня — Ночь», вторая — «20:00–8:00 · через 8ч 48м».
 */
internal object ShiftInfoText {

    /** Части первой строки: подпись, разделитель и имя смены (или «нет смены»). */
    data class TitleParts(val label: String, val separator: String, val name: String)

    /** Первая строка колонки: подпись и имя смены через разделитель. */
    fun titleParts(label: String, name: String, separator: String): TitleParts =
        TitleParts(label = label, separator = separator, name = name)

    /**
     * Вторая строка колонки: время и таймер через разделитель.
     * null — показывать нечего (смены нет либо оба значения пустые).
     */
    fun metaLine(time: String?, remaining: String?, separator: String): String? {
        val parts = listOfNotNull(
            time?.takeIf { it.isNotBlank() },
            remaining?.takeIf { it.isNotBlank() }
        )
        return parts.takeIf { it.isNotEmpty() }?.joinToString(separator)
    }
}
