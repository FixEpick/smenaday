package com.smenaday.app.core.util

import android.content.Context
import com.smenaday.app.R

/**
 * Форматирование длительности в формате «Дни / Часы / Минуты»:
 * 1856 минут → «1 д. 6 ч. 56 мин.» (ru) или «1d 6h 56m» (en).
 * Нулевые компоненты опускаются; для нуля возвращается «0 мин.» / «0m».
 */
object DurationFormatter {

    fun format(context: Context, minutes: Long): String {
        val total = minutes.coerceAtLeast(0L)
        val days = total / MINUTES_IN_DAY
        val hours = (total % MINUTES_IN_DAY) / MINUTES_IN_HOUR
        val mins = total % MINUTES_IN_HOUR

        val parts = buildList {
            if (days > 0) add(context.getString(R.string.duration_days, days))
            if (hours > 0) add(context.getString(R.string.duration_hours, hours))
            if (mins > 0 || isEmpty()) add(context.getString(R.string.duration_minutes, mins))
        }
        return parts.joinToString(" ")
    }

    private const val MINUTES_IN_DAY = 24L * 60L
    private const val MINUTES_IN_HOUR = 60L
}
