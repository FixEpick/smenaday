package com.smenaday.app.ui.feature.calendar.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.domain.WORKING_CATEGORIES
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.Note
import com.smenaday.app.core.model.domain.Reminder
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.ui.feature.calendar.CalendarViewModel
import com.smenaday.app.ui.feature.calendar.DaySheetState
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.ui.util.categoryLabel
import com.smenaday.app.ui.util.clearFocusOnTap
import com.smenaday.app.ui.util.formatMoney
import com.smenaday.app.ui.util.showTimePickerDialog
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MAX_NOTES = 3

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DayBottomSheet(
    state: DaySheetState,
    shiftTypes: List<ShiftType>,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val date = state.date

    // Локальное UI-состояние, синхронизируемое с потоком БД
    var selectedCategory by remember(state.effective?.category) {
        mutableStateOf(state.effective?.category)
    }
    var customTimeEnabled by remember(state.override?.customStartTime) {
        mutableStateOf(state.override?.customStartTime != null)
    }
    var customStart by remember(state.override?.customStartTime) {
        mutableStateOf(state.override?.customStartTime)
    }
    var customEnd by remember(state.override?.customEndTime) {
        mutableStateOf(state.override?.customEndTime)
    }
    var alarmByRule by remember(state.override?.manualAlarmTime) {
        mutableStateOf(state.override?.manualAlarmTime == null)
    }
    var newNoteText by remember { mutableStateOf("") }
    var newNoteYearly by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var reminderMessage by remember { mutableStateOf("") }
    var reminderTime by remember { mutableStateOf("08:00") }

    val selectedShiftType = shiftTypes.firstOrNull { it.category == selectedCategory }
    val isWorking = selectedCategory in WORKING_CATEGORIES
    val defaultStart = selectedShiftType?.defaultStartTime
    val defaultEnd = selectedShiftType?.defaultEndTime
    val shownStart = if (customTimeEnabled) customStart else defaultStart
    val shownEnd = if (customTimeEnabled) customEnd else defaultEnd

    // «Сбросить к циклу» — когда день переопределён и отличается от шаблона
    val hasManualOverride = state.override != null && (
        state.overrideCategory != state.cycleCategory ||
            state.override?.customStartTime != null ||
            state.override?.customEndTime != null ||
            state.override?.manualAlarmTime != null ||
            state.override?.customPayAmount != null
        )

    fun pickTime(initial: String?, onPicked: (String) -> Unit) {
        showTimePickerDialog(context, initial, onPicked = onPicked)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.95f)
                .imePadding()
                // Шторка — отдельное окно: тап по пустому месту
                // снимает фокус с поля ввода и скрывает клавиатуру
                .clearFocusOnTap()
                .padding(horizontal = 16.dp)
        ) {
            val sheetScrollState = rememberScrollState()
            // Сброс скролла в начало при открытии шторки на другую дату
            LaunchedEffect(date) {
                sheetScrollState.scrollTo(0)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(sheetScrollState)
                    .padding(bottom = 16.dp)
            ) {
            // Появление контента шторки: fade + slide up
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)) +
                    slideInVertically(animationSpec = tween(300)) { it / 4 }
            ) {
            Column {
            // Заголовок
            Text(
                text = formatDateRu(date, LocalConfiguration.current.locales[0]),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(
                    R.string.current_type,
                    state.effective?.category?.let { categoryLabel(it) } ?: "—"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Выбор типа смены — чипы с переносом на новую строку
            Text(stringResource(R.string.day_type), style = MaterialTheme.typography.titleSmall)
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ShiftCategory.entries.forEach { category ->
                    val selected = category == selectedCategory
                    val color = ShiftColors.forCategory(category)
                    FilterChip(
                        selected = selected,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectedCategory = category
                            viewModel.onShiftSelected(date, category)
                        },
                        label = { Text(categoryLabel(category)) },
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

            // Время смены (только для рабочих типов)
            if (isWorking) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.time_label, shownStart ?: "--:--", shownEnd ?: "--:--"))
                        Text(
                            text = if (customTimeEnabled) stringResource(R.string.custom_time) else stringResource(R.string.by_default),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.custom_time), style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = customTimeEnabled,
                            onCheckedChange = { enabled ->
                                customTimeEnabled = enabled
                                if (enabled) {
                                    // Подставляем время по умолчанию, чтобы кнопки
                                    // сразу показывали реальное время, а не "--:--"
                                    val start = customStart ?: defaultStart
                                    val end = customEnd ?: defaultEnd
                                    customStart = start
                                    customEnd = end
                                    if (start != null || end != null) {
                                        viewModel.onTimeCustomized(date, start, end)
                                    }
                                } else {
                                    viewModel.onTimeCustomized(date, null, null)
                                }
                            }
                        )
                    }
                }
                if (customTimeEnabled) {
                    // FlowRow: при крупном шрифте вторая кнопка переносится на новую строку
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedButton(onClick = {
                            pickTime(customStart ?: defaultStart) { t ->
                                customStart = t
                                viewModel.onTimeCustomized(date, t, customEnd ?: defaultEnd)
                            }
                        }) { Text(stringResource(R.string.start_btn, customStart ?: "--:--")) }
                        OutlinedButton(onClick = {
                            pickTime(customEnd ?: defaultEnd) { t ->
                                customEnd = t
                                viewModel.onTimeCustomized(date, customStart ?: defaultStart, t)
                            }
                        }) { Text(stringResource(R.string.end_btn, customEnd ?: "--:--")) }
                    }
                }
            }

            // Своя оплата за этот день (для рабочих смен; пусто — ставка типа)
            if (isWorking) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                var customPayText by remember(state.override?.customPayAmount, date) {
                    mutableStateOf(
                        state.override?.customPayAmount?.let {
                            if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
                        } ?: ""
                    )
                }
                // Подсказка о ставке по умолчанию — в placeholder поля ввода
                val defaultPayMoney = selectedShiftType?.let { type ->
                    val amount = type.payAmount
                    if (type.isSalaryDerived || amount == null || amount <= 0.0) null
                    else formatMoney(amount, state.currencySymbol)
                }
                val defaultPayText = when {
                    defaultPayMoney == null -> null
                    selectedShiftType.payMethod == PayMethod.HOURLY ->
                        stringResource(R.string.rate_per_hour, defaultPayMoney)
                    else -> defaultPayMoney
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.custom_pay_label),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.override?.customPayAmount != null) {
                        TextButton(onClick = {
                            customPayText = ""
                            viewModel.onCustomPaySet(date, null)
                        }) {
                            Text(stringResource(R.string.remove))
                        }
                    }
                }
                OutlinedTextField(
                    value = customPayText,
                    onValueChange = {
                        customPayText = it.filter { c -> c.isDigit() || c == '.' }
                    },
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
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onDone = {
                            viewModel.onCustomPaySet(date, customPayText.toDoubleOrNull())
                        }
                    ),
                    trailingIcon = {
                        IconButton(onClick = {
                            viewModel.onCustomPaySet(date, customPayText.toDoubleOrNull())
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

            // Перерыв в этот день (для рабочих смен)
            if (isWorking) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                var breakText by remember(state.override?.breakMinutes, date) {
                    mutableStateOf(state.override?.breakMinutes?.toString() ?: "")
                }
                val defaultBreak = selectedShiftType?.defaultBreakMinutes ?: 0
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.break_minutes),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.override?.breakMinutes != null) {
                        TextButton(onClick = {
                            breakText = ""
                            viewModel.onBreakMinutesSet(date, null)
                        }) {
                            Text(stringResource(R.string.remove))
                        }
                    }
                }
                OutlinedTextField(
                    value = breakText,
                    onValueChange = {
                        breakText = it.filter { c -> c.isDigit() }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = {
                        Text(stringResource(R.string.break_minutes_placeholder, defaultBreak))
                    },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                        onDone = {
                            viewModel.onBreakMinutesSet(date, breakText.toIntOrNull())
                        }
                    ),
                    trailingIcon = {
                        IconButton(onClick = {
                            viewModel.onBreakMinutesSet(date, breakText.toIntOrNull())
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

            // Будильник
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.alarm))
                    Text(
                        text = if (alarmByRule) stringResource(R.string.alarm_by_rule, selectedShiftType?.alarmMinutesBefore ?: 60)
                        else stringResource(R.string.alarm_custom, state.override?.manualAlarmTime ?: "--:--"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.by_rule), style = MaterialTheme.typography.bodySmall)
                    Switch(
                        checked = alarmByRule,
                        onCheckedChange = { byRule ->
                            alarmByRule = byRule
                            if (byRule) {
                                viewModel.onAlarmSet(date, null)
                            } else {
                                // Подставляем расчётное время будильника по правилу,
                                // чтобы пользователю не выбирать час с нуля
                                val start = shownStart?.let {
                                    DateTimeConverters.parseTime(it)
                                }
                                val minutesBefore =
                                    selectedShiftType?.alarmMinutesBefore ?: 60
                                val prefill = start
                                    ?.minusMinutes(minutesBefore.toLong())
                                    ?.format(
                                        DateTimeFormatter.ofPattern("HH:mm", Locale.US)
                                    )
                                viewModel.onAlarmSet(
                                    date,
                                    prefill ?: state.override?.manualAlarmTime
                                )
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
                        pickTime(state.override?.manualAlarmTime) { t ->
                            viewModel.onAlarmSet(date, t)
                        }
                    }) { Text(stringResource(R.string.alarm_time_btn, state.override?.manualAlarmTime ?: "--:--")) }
                    if (state.override?.manualAlarmTime != null) {
                        TextButton(onClick = { viewModel.onAlarmSet(date, null) }) {
                            Text(stringResource(R.string.remove))
                        }
                    }
                }
            }

            // Заметки (до 3): список + диалог добавления
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(stringResource(R.string.notes), style = MaterialTheme.typography.titleSmall)
            state.notes.forEach { note ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        note.text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.onNoteDeleted(note) }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete_note))
                    }
                }
            }
            if (state.notes.size < MAX_NOTES) {
                TextButton(onClick = { showNoteDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text(stringResource(R.string.add_note))
                }
            }

            // Напоминания
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(stringResource(R.string.reminders), style = MaterialTheme.typography.titleSmall)
            state.reminders.forEach { reminder ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        reminder.timeOfDay,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        reminder.message,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                        color = if (reminder.isEnabled) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Switch(
                        checked = reminder.isEnabled,
                        onCheckedChange = { viewModel.onReminderToggled(reminder, it) }
                    )
                    IconButton(onClick = { viewModel.onReminderDeleted(reminder) }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete_note))
                    }
                }
            }
            TextButton(onClick = { showReminderDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text(stringResource(R.string.add_reminder))
            }
            }
            }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Кнопки внизу
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasManualOverride) {
                    OutlinedButton(
                        onClick = { viewModel.onResetToCycleClicked(date) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(R.string.reset_to_cycle),
                            textAlign = TextAlign.Center
                        )
                    }
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.done)) }
            }
        }
    }

    if (showNoteDialog) {
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text(stringResource(R.string.add_note)) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.clearFocusOnTap()
                ) {
                    OutlinedTextField(
                        value = newNoteText,
                        onValueChange = { newNoteText = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.note_hint)) },
                        singleLine = true
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = newNoteYearly,
                            onCheckedChange = { newNoteYearly = it }
                        )
                        Text(
                            text = stringResource(R.string.note_yearly_recurring),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newNoteText.isNotBlank()) {
                        viewModel.onNoteAdded(date, newNoteText.trim(), newNoteYearly)
                        newNoteText = ""
                        newNoteYearly = false
                    }
                    showNoteDialog = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showReminderDialog) {
        AlertDialog(
            onDismissRequest = { showReminderDialog = false },
            title = { Text(stringResource(R.string.add_reminder)) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.clearFocusOnTap()
                ) {
                    OutlinedTextField(
                        value = reminderMessage,
                        onValueChange = { reminderMessage = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.reminder_hint)) },
                        singleLine = true
                    )
                    OutlinedButton(onClick = {
                        pickTime(reminderTime) { reminderTime = it }
                    }) {
                        Text(stringResource(R.string.reminder_time_btn, reminderTime))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.onReminderAdded(date, reminderTime, reminderMessage)
                    reminderMessage = ""
                    reminderTime = "08:00"
                    showReminderDialog = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showReminderDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

private fun formatDateRu(date: LocalDate, locale: Locale): String =
    date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale))
