package com.smenaday.app.core.util

import android.content.Context
import com.smenaday.app.R

/**
 * Форматирование длительности в формате «Дни / Часы / Минуты»:
 * 1856 минут → «1 д. 6 ч. 56 мин.» (ru) или «1d 6h 56m» (en).
 * Нулевые компоненты опускаются; для нуля возвращается «0 мин.» / «0m».
 */
object DurationFormatter {

    /** Компонент длительности в компактной записи. */
    enum class Part { DAYS, HOURS, MINUTES }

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

    /**
     * Компактная длительность для тесных мест (карточка «Сегодня / Далее»):
     * не более двух старших ненулевых компонентов — «1 д. 6 ч.» / «6 ч. 56 мин.».
     */
    fun formatCompact(context: Context, minutes: Long): String {
        val total = minutes.coerceAtLeast(0L)
        val days = total / MINUTES_IN_DAY
        val hours = (total % MINUTES_IN_DAY) / MINUTES_IN_HOUR
        val mins = total % MINUTES_IN_HOUR
        return when {
            days > 0 -> listOfNotNull(
                context.getString(R.string.duration_days, days),
                context.getString(R.string.duration_hours, hours).takeIf { hours > 0 }
            ).joinToString(" ")
            hours > 0 -> listOfNotNull(
                context.getString(R.string.duration_hours, hours),
                context.getString(R.string.duration_minutes, mins).takeIf { mins > 0 }
            ).joinToString(" ")
            else -> context.getString(R.string.duration_minutes, mins)
        }
    }

    /**
     * Самая короткая запись для узкой колонки карточки:
     * «20ч 48м» (ru) / «20h 48m» (en) — без пробела перед единицей и без точек.
     */
    fun formatShort(context: Context, minutes: Long): String =
        shortParts(minutes).joinToString(" ") { (part, value) ->
            context.getString(
                when (part) {
                    Part.DAYS -> R.string.duration_days_short
                    Part.HOURS -> R.string.duration_hours_short
                    Part.MINUTES -> R.string.duration_minutes_short
                },
                value
            )
        }

    /**
     * Чистая логика короткой записи (тестируется без Android-контекста):
     * не более двух старших ненулевых компонентов, для нуля — «0 минут».
     */
    fun shortParts(minutes: Long): List<Pair<Part, Long>> {
        val total = minutes.coerceAtLeast(0L)
        val days = total / MINUTES_IN_DAY
        val hours = (total % MINUTES_IN_DAY) / MINUTES_IN_HOUR
        val mins = total % MINUTES_IN_HOUR
        return when {
            days > 0 -> listOfNotNull(
                Part.DAYS to days,
                (Part.HOURS to hours).takeIf { hours > 0 }
            )
            hours > 0 -> listOfNotNull(
                Part.HOURS to hours,
                (Part.MINUTES to mins).takeIf { mins > 0 }
            )
            else -> listOf(Part.MINUTES to mins)
        }
    }

    private const val MINUTES_IN_DAY = 24L * 60L
    private const val MINUTES_IN_HOUR = 60L
}
