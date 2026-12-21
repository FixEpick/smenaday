package com.smenaday.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.domain.DateTimeConverters
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private enum class StartDateOption { TODAY, MONTH_START, YEAR_START, CUSTOM }

/**
 * Секция «С какой даты начать график?» — радиокнопки
 * (сегодня / начало месяца / начало года / своя дата + DatePicker).
 * onChange вызывается с resolved UTC millis при каждом выборе.
 * currentStartDateUtc <= 0 трактуется как «сегодня».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleStartSection(
    currentStartDateUtc: Long,
    onChange: (Long) -> Unit
) {
    val today = LocalDate.now()
    fun utcOf(d: LocalDate) = DateTimeConverters.localDateToUtcMillis(d)

    val initialOption = when {
        currentStartDateUtc <= 0L -> StartDateOption.TODAY
        currentStartDateUtc == utcOf(today) -> StartDateOption.TODAY
        currentStartDateUtc == utcOf(today.withDayOfMonth(1)) -> StartDateOption.MONTH_START
        currentStartDateUtc == utcOf(today.withDayOfYear(1)) -> StartDateOption.YEAR_START
        else -> StartDateOption.CUSTOM
    }
    var option by remember(currentStartDateUtc) { mutableStateOf(initialOption) }
    var customDate by remember(currentStartDateUtc) {
        mutableStateOf(
            if (currentStartDateUtc > 0) {
                DateTimeConverters.utcMillisToLocalDate(currentStartDateUtc)
            } else {
                today
            }
        )
    }
    var showPicker by remember { mutableStateOf(false) }

    fun resolve(): Long = when (option) {
        StartDateOption.TODAY -> utcOf(today)
        StartDateOption.MONTH_START -> utcOf(today.withDayOfMonth(1))
        StartDateOption.YEAR_START -> utcOf(today.withDayOfYear(1))
        StartDateOption.CUSTOM -> utcOf(customDate)
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(
            StartDateOption.TODAY to R.string.start_date_today,
            StartDateOption.MONTH_START to R.string.start_date_month,
            StartDateOption.YEAR_START to R.string.start_date_year,
            StartDateOption.CUSTOM to R.string.start_date_custom
        ).forEach { (opt, labelRes) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (option == opt) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    )
                    .border(
                        width = if (option == opt) 2.dp else 1.dp,
                        color = if (option == opt) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable {
                        option = opt
                        onChange(resolve())
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                RadioButton(
                    selected = option == opt,
                    onClick = {
                        option = opt
                        onChange(resolve())
                    }
                )
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (option == opt) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
            }
        }

        if (option == StartDateOption.CUSTOM) {
            TextButton(onClick = { showPicker = true }) {
                Text(
                    stringResource(
                        R.string.start_date_pick,
                        customDate.dayOfMonth,
                        customDate.monthValue,
                        customDate.year
                    )
                )
            }
        }
    }

    if (showPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = customDate
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        customDate = Instant.ofEpochMilli(it)
                            .atZone(ZoneOffset.UTC).toLocalDate()
                        onChange(resolve())
                    }
                    showPicker = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}
