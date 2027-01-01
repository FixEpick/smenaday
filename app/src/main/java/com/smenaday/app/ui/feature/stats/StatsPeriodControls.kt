package com.smenaday.app.ui.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.domain.StatsPeriodType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Горизонтальный переключатель типа периода статистики. */
@Composable
internal fun StatsPeriodTypeSelector(
    selected: StatsPeriodType,
    onSelect: (StatsPeriodType) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .horizontalScroll(rememberScrollState())
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PeriodChip(
            label = stringResource(R.string.stats_mode_week),
            selected = selected == StatsPeriodType.WEEK
        ) { onSelect(StatsPeriodType.WEEK) }
        PeriodChip(
            label = stringResource(R.string.stats_mode_half1),
            selected = selected == StatsPeriodType.HALF_MONTH_1
        ) { onSelect(StatsPeriodType.HALF_MONTH_1) }
        PeriodChip(
            label = stringResource(R.string.stats_mode_half2),
            selected = selected == StatsPeriodType.HALF_MONTH_2
        ) { onSelect(StatsPeriodType.HALF_MONTH_2) }
        PeriodChip(
            label = stringResource(R.string.stats_mode_month),
            selected = selected == StatsPeriodType.MONTH
        ) { onSelect(StatsPeriodType.MONTH) }
        PeriodChip(
            label = stringResource(R.string.stats_mode_year),
            selected = selected == StatsPeriodType.YEAR
        ) { onSelect(StatsPeriodType.YEAR) }
        PeriodChip(
            label = stringResource(R.string.stats_mode_custom),
            selected = selected == StatsPeriodType.CUSTOM
        ) { onSelect(StatsPeriodType.CUSTOM) }
    }
}

@Composable
private fun PeriodChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

/** Строка выбора границ произвольного периода «С / По». */
@Composable
internal fun StatsCustomRangeRow(
    from: LocalDate?,
    to: LocalDate?,
    onPickFrom: () -> Unit,
    onPickTo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) {
        DateTimeFormatter.ofPattern("d MMM yyyy", locale)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = onPickFrom,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = stringResource(
                    R.string.stats_custom_from,
                    from?.format(formatter) ?: "—"
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        OutlinedButton(
            onClick = onPickTo,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = stringResource(
                    R.string.stats_custom_to,
                    to?.format(formatter) ?: "—"
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Системный календарь Material3 для выбора одной границы периода. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatsDatePickerDialog(
    initial: LocalDate,
    onPicked: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { millis ->
                    onPicked(
                        Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                    )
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
