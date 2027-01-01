package com.smenaday.app.ui.feature.calendar.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.domain.CopyDayTarget
import com.smenaday.app.core.domain.DayCopyHelper
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Какая граница диапазона сейчас выбирается в DatePicker. */
private enum class RangeBound { FROM, TO }

private val COPY_DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy")

private const val LAST_DAY_OFFSET = 6L

/**
 * Диалог «Копировать на…» из шторки дня.
 * Варианты: следующие 7 дней, текущая неделя (пн–вс), простой диапазон «с … по …».
 * [onCopy] получает режим и (для диапазона) границы from/to.
 */
@Composable
internal fun CopyDayDialog(
    sourceDate: LocalDate,
    onCopy: (CopyDayTarget, LocalDate?, LocalDate?) -> Unit,
    onDismiss: () -> Unit
) {
    var from by remember(sourceDate) { mutableStateOf(sourceDate) }
    var to by remember(sourceDate) { mutableStateOf(sourceDate.plusDays(LAST_DAY_OFFSET)) }
    var pickerBound by remember { mutableStateOf<RangeBound?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.copy_day_title)) },
        text = {
            CopyDayOptions(
                sourceDate = sourceDate,
                from = from,
                to = to,
                onCopy = onCopy,
                onPickFrom = { pickerBound = RangeBound.FROM },
                onPickTo = { pickerBound = RangeBound.TO }
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )

    pickerBound?.let { bound ->
        val initial = if (bound == RangeBound.FROM) from else to
        CopyDatePicker(
            initial = initial,
            onPicked = { picked ->
                if (bound == RangeBound.FROM) from = picked else to = picked
            },
            onDismiss = { pickerBound = null }
        )
    }
}

/** Содержимое диалога: готовые варианты (7 дней / неделя) + диапазон дат. */
@Composable
private fun CopyDayOptions(
    sourceDate: LocalDate,
    from: LocalDate,
    to: LocalDate,
    onCopy: (CopyDayTarget, LocalDate?, LocalDate?) -> Unit,
    onPickFrom: () -> Unit,
    onPickTo: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CopyOption(
            title = stringResource(R.string.copy_next_7_days),
            subtitle = stringResource(
                R.string.copy_days_count,
                DayCopyHelper.targetDates(sourceDate, CopyDayTarget.NEXT_7_DAYS).size
            ),
            onClick = { onCopy(CopyDayTarget.NEXT_7_DAYS, null, null) }
        )
        CopyOption(
            title = stringResource(R.string.copy_this_week),
            subtitle = stringResource(
                R.string.copy_days_count,
                DayCopyHelper.targetDates(sourceDate, CopyDayTarget.THIS_WEEK).size
            ),
            onClick = { onCopy(CopyDayTarget.THIS_WEEK, null, null) }
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        CopyRangeSection(
            sourceDate = sourceDate,
            from = from,
            to = to,
            onPickFrom = onPickFrom,
            onPickTo = onPickTo,
            onApply = { onCopy(CopyDayTarget.DATE_RANGE, from, to) }
        )
    }
}

/** Простой диапазон «с … по …»: две кнопки с системным выбором даты + «Применить». */
@Composable
private fun CopyRangeSection(
    sourceDate: LocalDate,
    from: LocalDate,
    to: LocalDate,
    onPickFrom: () -> Unit,
    onPickTo: () -> Unit,
    onApply: () -> Unit
) {
    val rangeTargets = DayCopyHelper.targetDates(
        source = sourceDate,
        target = CopyDayTarget.DATE_RANGE,
        from = from,
        to = to
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.copy_date_range),
            style = MaterialTheme.typography.titleSmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RangeBoundButton(
                text = stringResource(R.string.copy_range_from, from.format(COPY_DATE_FORMAT)),
                onClick = onPickFrom,
                modifier = Modifier.weight(1f)
            )
            RangeBoundButton(
                text = stringResource(R.string.copy_range_to, to.format(COPY_DATE_FORMAT)),
                onClick = onPickTo,
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            text = stringResource(R.string.copy_days_count, rangeTargets.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(
            onClick = onApply,
            enabled = rangeTargets.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.apply))
        }
    }
}

/** Кнопка границы диапазона: «С: 01.01.2027» / «По: 07.01.2027». */
@Composable
private fun RangeBoundButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(onClick = onClick, modifier = modifier) {
        Text(text = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Строка-вариант копирования: заголовок + расшифровка (количество дней). */
@Composable
private fun CopyOption(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Системный календарь Material3 для выбора одной границы диапазона. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CopyDatePicker(
    initial: LocalDate,
    onPicked: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { millis ->
                    onPicked(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                }
                onDismiss()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    ) {
        DatePicker(state = state)
    }
}
