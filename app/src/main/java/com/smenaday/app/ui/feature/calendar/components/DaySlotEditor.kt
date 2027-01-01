package com.smenaday.app.ui.feature.calendar.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.WORKING_CATEGORIES
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.ui.feature.calendar.CalendarViewModel
import com.smenaday.app.ui.feature.calendar.DaySlot
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.ui.util.categoryLabel
import com.smenaday.app.ui.util.formatMoney
import com.smenaday.app.ui.util.showTimePickerDialog
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val DEFAULT_ALARM_MINUTES = 60
private const val ALARM_TIME_PATTERN = "HH:mm"

/** Редактор одного слота дня: тип, время, оплата, перерыв, будильник. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DaySlotEditor(
    index: Int,
    slot: DaySlot,
    date: LocalDate,
    shiftTypes: List<ShiftType>,
    currencySymbol: String,
    viewModel: CalendarViewModel
) {
    val effective = slot.effective
    val entry = slot.entry
    val entryId = entry?.id
    val category = effective.category
    val selectedShiftType = shiftTypes.firstOrNull { it.category == category }
    val isWorking = category in WORKING_CATEGORIES
    val shownStart = effective.startTime?.let(DateTimeConverters::formatTime)
    val shownEnd = effective.endTime?.let(DateTimeConverters::formatTime)

    Column(Modifier.fillMaxWidth()) {
        SlotHeader(index = index, entryId = entryId, viewModel = viewModel)
        SlotCategoryChips(
            date = date,
            entryId = entryId,
            category = category,
            viewModel = viewModel
        )

        if (isWorking) {
            SlotTimeEditor(
                date = date,
                entryId = entryId,
                entryCustomStart = entry?.customStartTime,
                shownStart = shownStart,
                shownEnd = shownEnd,
                defaultStart = selectedShiftType?.defaultStartTime,
                defaultEnd = selectedShiftType?.defaultEndTime,
                viewModel = viewModel
            )
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            SlotCustomPayEditor(
                date = date,
                entryId = entryId,
                entryCustomPay = entry?.customPayAmount,
                selectedShiftType = selectedShiftType,
                currencySymbol = currencySymbol,
                viewModel = viewModel
            )
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            SlotBreakEditor(
                date = date,
                entryId = entryId,
                entryBreak = entry?.breakMinutes,
                defaultBreak = selectedShiftType?.defaultBreakMinutes ?: 0,
                viewModel = viewModel
            )
        }

        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        SlotAlarmEditor(
            date = date,
            entryId = entryId,
            manualAlarmTime = entry?.manualAlarmTime,
            shownStart = shownStart,
            selectedShiftType = selectedShiftType,
            viewModel = viewModel
        )
    }
}

@Composable
private fun SlotHeader(index: Int, entryId: Long?, viewModel: CalendarViewModel) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.day_slot_title, index + 1),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            if (entryId == null) {
                Text(
                    text = stringResource(R.string.day_slot_from_cycle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (entryId != null) {
            IconButton(onClick = { viewModel.onDeleteSlot(entryId) }) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = stringResource(R.string.day_slot_delete)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotCategoryChips(
    date: LocalDate,
    entryId: Long?,
    category: ShiftCategory,
    viewModel: CalendarViewModel
) {
    val haptic = LocalHapticFeedback.current
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ShiftCategory.entries.forEach { cat ->
            val selected = cat == category
            val color = ShiftColors.forCategory(cat)
            FilterChip(
                selected = selected,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.onSlotShiftSelected(date, entryId, cat)
                },
                label = { Text(categoryLabel(cat)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = color.copy(alpha = 0.22f),
                    selectedLabelColor = MaterialTheme.colorScheme.onSurface
                ),
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(if (selected) color else color.copy(alpha = 0.4f))
                    )
                }
            )
        }
    }
}

@Composable
private fun SlotTimeEditor(
    date: LocalDate,
    entryId: Long?,
    entryCustomStart: String?,
    shownStart: String?,
    shownEnd: String?,
    defaultStart: String?,
    defaultEnd: String?,
    viewModel: CalendarViewModel
) {
    val context = LocalContext.current
    var customTimeEnabled by remember(date, entryId, entryCustomStart) {
        mutableStateOf(entryCustomStart != null)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.time_label, shownStart ?: "--:--", shownEnd ?: "--:--"))
            Text(
                text = if (customTimeEnabled) {
                    stringResource(R.string.custom_time)
                } else {
                    stringResource(R.string.by_default)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.custom_time),
                style = MaterialTheme.typography.bodySmall
            )
            Switch(
                checked = customTimeEnabled,
                onCheckedChange = { enabled ->
                    customTimeEnabled = enabled
                    if (enabled) {
                        val start = entryCustomStart ?: shownStart ?: defaultStart
                        val end = shownEnd ?: defaultEnd
                        viewModel.onSlotTimeCustomized(date, entryId, start, end)
                    } else {
                        viewModel.onSlotTimeCustomized(date, entryId, null, null)
                    }
                }
            )
        }
    }
    if (customTimeEnabled) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OutlinedButton(onClick = {
                showTimePickerDialog(context, shownStart) { t ->
                    viewModel.onSlotTimeCustomized(date, entryId, t, shownEnd)
                }
            }) { Text(stringResource(R.string.start_btn, shownStart ?: "--:--")) }
            OutlinedButton(onClick = {
                showTimePickerDialog(context, shownEnd) { t ->
                    viewModel.onSlotTimeCustomized(date, entryId, shownStart, t)
                }
            }) { Text(stringResource(R.string.end_btn, shownEnd ?: "--:--")) }
        }
    }
}

@Composable
private fun SlotCustomPayEditor(
    date: LocalDate,
    entryId: Long?,
    entryCustomPay: Double?,
    selectedShiftType: ShiftType?,
    currencySymbol: String,
    viewModel: CalendarViewModel
) {
    var customPayText by remember(entryCustomPay, date, entryId) {
        mutableStateOf(entryCustomPay?.let(::formatPayInput) ?: "")
    }
    val defaultPayText = defaultPayHint(selectedShiftType, currencySymbol)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.custom_pay_label),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        if (entryCustomPay != null) {
            TextButton(onClick = {
                customPayText = ""
                viewModel.onSlotCustomPaySet(date, entryId, null)
            }) {
                Text(stringResource(R.string.remove))
            }
        }
    }
    OutlinedTextField(
        value = customPayText,
        onValueChange = { customPayText = it.filter { c -> c.isDigit() || c == '.' } },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = {
            Text(
                defaultPayText?.let {
                    stringResource(R.string.custom_pay_placeholder_default, it)
                } ?: stringResource(R.string.amount)
            )
        },
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Done
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
            onDone = { viewModel.onSlotCustomPaySet(date, entryId, customPayText.toDoubleOrNull()) }
        ),
        trailingIcon = {
            IconButton(onClick = {
                viewModel.onSlotCustomPaySet(date, entryId, customPayText.toDoubleOrNull())
            }) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = stringResource(R.string.apply),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    )
}

private fun formatPayInput(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

@Composable
private fun defaultPayHint(selectedShiftType: ShiftType?, currencySymbol: String): String? {
    val type = selectedShiftType
    val money = type?.takeIf { !it.isSalaryDerived }
        ?.payAmount?.takeIf { it > 0.0 }
        ?.let { formatMoney(it, currencySymbol) }
    return when {
        money == null -> null
        selectedShiftType.payMethod == PayMethod.HOURLY ->
            stringResource(R.string.rate_per_hour, money)
        else -> money
    }
}

@Composable
private fun SlotBreakEditor(
    date: LocalDate,
    entryId: Long?,
    entryBreak: Int?,
    defaultBreak: Int,
    viewModel: CalendarViewModel
) {
    var breakText by remember(entryBreak, date, entryId) {
        mutableStateOf(entryBreak?.toString() ?: "")
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.break_minutes),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        if (entryBreak != null) {
            TextButton(onClick = {
                breakText = ""
                viewModel.onSlotBreakMinutesSet(date, entryId, null)
            }) {
                Text(stringResource(R.string.remove))
            }
        }
    }
    OutlinedTextField(
        value = breakText,
        onValueChange = { breakText = it.filter { c -> c.isDigit() } },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = {
            Text(stringResource(R.string.break_minutes_placeholder, defaultBreak))
        },
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done
        ),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
            onDone = {
                viewModel.onSlotBreakMinutesSet(date, entryId, breakText.toIntOrNull())
            }
        ),
        trailingIcon = {
            IconButton(onClick = {
                viewModel.onSlotBreakMinutesSet(date, entryId, breakText.toIntOrNull())
            }) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = stringResource(R.string.apply),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    )
}

@Composable
private fun SlotAlarmEditor(
    date: LocalDate,
    entryId: Long?,
    manualAlarmTime: String?,
    shownStart: String?,
    selectedShiftType: ShiftType?,
    viewModel: CalendarViewModel
) {
    val context = LocalContext.current
    var alarmByRule by remember(date, entryId, manualAlarmTime) {
        mutableStateOf(manualAlarmTime == null)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.alarm))
            Text(
                text = alarmSummary(alarmByRule, manualAlarmTime, selectedShiftType),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.by_rule),
                style = MaterialTheme.typography.bodySmall
            )
            Switch(
                checked = alarmByRule,
                onCheckedChange = { byRule ->
                    alarmByRule = byRule
                    if (byRule) {
                        viewModel.onSlotAlarmSet(date, entryId, null)
                    } else {
                        val prefill = alarmPrefill(shownStart, selectedShiftType)
                        viewModel.onSlotAlarmSet(date, entryId, prefill ?: manualAlarmTime)
                    }
                }
            )
        }
    }
    if (!alarmByRule) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OutlinedButton(onClick = {
                showTimePickerDialog(context, manualAlarmTime) { t ->
                    viewModel.onSlotAlarmSet(date, entryId, t)
                }
            }) { Text(stringResource(R.string.alarm_time_btn, manualAlarmTime ?: "--:--")) }
            if (manualAlarmTime != null) {
                TextButton(onClick = { viewModel.onSlotAlarmSet(date, entryId, null) }) {
                    Text(stringResource(R.string.remove))
                }
            }
        }
    }
}

@Composable
private fun alarmSummary(
    alarmByRule: Boolean,
    manualAlarmTime: String?,
    selectedShiftType: ShiftType?
): String = if (alarmByRule) {
    stringResource(
        R.string.alarm_by_rule,
        selectedShiftType?.alarmMinutesBefore ?: DEFAULT_ALARM_MINUTES
    )
} else {
    stringResource(R.string.alarm_custom, manualAlarmTime ?: "--:--")
}

private fun alarmPrefill(shownStart: String?, selectedShiftType: ShiftType?): String? {
    val start = shownStart?.let(DateTimeConverters::parseTime) ?: return null
    val minutesBefore = selectedShiftType?.alarmMinutesBefore ?: DEFAULT_ALARM_MINUTES
    return start
        .minusMinutes(minutesBefore.toLong())
        .format(DateTimeFormatter.ofPattern(ALARM_TIME_PATTERN, Locale.US))
}
