package com.smenaday.app.ui.util

import android.app.TimePickerDialog
import android.content.Context
import com.smenaday.app.core.domain.DateTimeConverters
import java.time.LocalTime
import java.util.Locale

/** Время по умолчанию для диалога, если текущее значение не задано. */
private val DEFAULT_PICKER_TIME = LocalTime.of(8, 0)

/**
 * Системный диалог выбора времени (часы + минуты, 24-часовой формат).
 * Результат отдаётся строкой "HH:mm" — в том же формате, в котором
 * время хранится в БД и передаётся во ViewModel.
 *
 * @param initial текущее значение ("HH:mm") или null — тогда берётся [fallback].
 */
fun showTimePickerDialog(
    context: Context,
    initial: String?,
    fallback: LocalTime = DEFAULT_PICKER_TIME,
    onPicked: (String) -> Unit
) {
    val parsed = DateTimeConverters.parseTime(initial) ?: fallback
    TimePickerDialog(
        context,
        { _, hour, minute -> onPicked(formatTime(hour, minute)) },
        parsed.hour,
        parsed.minute,
        true
    ).show()
}

/** Форматирует часы/минуты в "HH:mm". */
fun formatTime(hour: Int, minute: Int): String =
    String.format(Locale.US, "%02d:%02d", hour, minute)
