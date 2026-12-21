package com.smenaday.app.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.ui.util.showTimePickerDialog

/**
 * Кнопка выбора времени: показывает «Текущее: HH:mm» и по нажатию открывает
 * системный TimePickerDialog (часы + минуты, 24-часовой формат).
 *
 * @param label подпись («Начало», «Конец», «Время» и т.п.)
 * @param value текущее значение в формате "HH:mm" (пустое — показываем "--:--")
 * @param onValueChange вызывается с выбранным временем в формате "HH:mm"
 */
@Composable
fun TimeField(
    label: String,
    value: String?,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            showTimePickerDialog(
                context = context,
                initial = value,
                onPicked = onValueChange
            )
        },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = modifier
    ) {
        Text(
            text = stringResource(
                R.string.time_field_value,
                label,
                value?.takeIf { it.isNotBlank() } ?: "--:--"
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
