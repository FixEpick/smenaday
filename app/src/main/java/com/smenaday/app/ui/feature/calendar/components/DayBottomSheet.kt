package com.smenaday.app.ui.feature.calendar.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.ui.feature.calendar.CalendarViewModel
import com.smenaday.app.ui.feature.calendar.DaySheetState
import com.smenaday.app.ui.util.categoryLabel
import com.smenaday.app.ui.util.clearFocusOnTap
import com.smenaday.app.ui.util.showTimePickerDialog
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MAX_NOTES = 3

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayBottomSheet(
    state: DaySheetState,
    shiftTypes: List<ShiftType>,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val date = state.date
    var showNoteDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showCopyDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        SheetContent(
            state = state,
            shiftTypes = shiftTypes,
            date = date,
            viewModel = viewModel,
            onDismiss = onDismiss,
            onNoteAdd = { showNoteDialog = true },
            onReminderAdd = { showReminderDialog = true },
            onCopyClick = { showCopyDialog = true }
        )
    }

    if (showNoteDialog) {
        NoteDialogHost(date, viewModel) { showNoteDialog = false }
    }
    if (showReminderDialog) {
        ReminderDialogHost(date, viewModel) { showReminderDialog = false }
    }
    if (showCopyDialog) {
        CopyDayDialog(
            sourceDate = date,
            onCopy = { target, from, to ->
                viewModel.onCopyDay(date, target, from, to)
                showCopyDialog = false
            },
            onDismiss = { showCopyDialog = false }
        )
    }
}

/** Содержимое шторки дня: шапка, слоты, заметки, напоминания и нижние кнопки. */
@Composable
private fun SheetContent(
    state: DaySheetState,
    shiftTypes: List<ShiftType>,
    date: LocalDate,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit,
    onNoteAdd: () -> Unit,
    onReminderAdd: () -> Unit,
    onCopyClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.95f)
            .imePadding()
            .clearFocusOnTap()
            .padding(horizontal = 16.dp)
    ) {
        val scrollState = rememberScrollState()
        LaunchedEffect(date) { scrollState.scrollTo(0) }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(bottom = 16.dp)
        ) {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(animationSpec = tween(300)) +
                    slideInVertically(animationSpec = tween(300)) { it / 4 }
            ) {
                Column {
                    SheetHeader(state, date)
                    SlotsSection(state, shiftTypes, date, viewModel)
                    NotesSection(state, viewModel, onNoteAdd)
                    RemindersSection(state, viewModel, onReminderAdd)
                }
            }
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        OutlinedButton(
            onClick = onCopyClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.copy_day_action),
                textAlign = TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        SheetBottomButtons(state, date, viewModel, onDismiss)
    }
}

@Composable
private fun SheetHeader(state: DaySheetState, date: LocalDate) {
    Text(
        text = formatDateRu(date, LocalConfiguration.current.locales[0]),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = stringResource(
            R.string.current_type,
            state.plan.primary?.category?.let { categoryLabel(it) } ?: "—"
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
private fun SlotsSection(
    state: DaySheetState,
    shiftTypes: List<ShiftType>,
    date: LocalDate,
    viewModel: CalendarViewModel
) {
    Text(stringResource(R.string.day_slots), style = MaterialTheme.typography.titleSmall)
    state.slots.forEachIndexed { index, slot ->
        if (index > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        DaySlotEditor(
            index = index,
            slot = slot,
            date = date,
            shiftTypes = shiftTypes,
            currencySymbol = state.currencySymbol,
            viewModel = viewModel
        )
    }
    TextButton(onClick = { viewModel.onAddSlot(date) }) {
        Icon(Icons.Default.Add, contentDescription = null)
        Text(stringResource(R.string.day_slot_add))
    }
}

@Composable
private fun NotesSection(
    state: DaySheetState,
    viewModel: CalendarViewModel,
    onAddClick: () -> Unit
) {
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
        TextButton(onClick = onAddClick) {
            Icon(Icons.Default.Add, contentDescription = null)
            Text(stringResource(R.string.add_note))
        }
    }
}

@Composable
private fun RemindersSection(
    state: DaySheetState,
    viewModel: CalendarViewModel,
    onAddClick: () -> Unit
) {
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
                color = if (reminder.isEnabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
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
    TextButton(onClick = onAddClick) {
        Icon(Icons.Default.Add, contentDescription = null)
        Text(stringResource(R.string.add_reminder))
    }
}

@Composable
private fun SheetBottomButtons(
    state: DaySheetState,
    date: LocalDate,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (state.hasEntries) {
            OutlinedButton(
                onClick = { viewModel.onResetToCycleClicked(date) },
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.reset_to_cycle), textAlign = TextAlign.Center)
            }
        }
        Button(onClick = onDismiss, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.done))
        }
    }
}

@Composable
private fun NoteDialogHost(
    date: LocalDate,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    var yearly by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_note)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.clearFocusOnTap()
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.note_hint)) },
                    singleLine = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = yearly, onCheckedChange = { yearly = it })
                    Text(
                        text = stringResource(R.string.note_yearly_recurring),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (text.isNotBlank()) {
                    viewModel.onNoteAdded(date, text.trim(), yearly)
                }
                onDismiss()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun ReminderDialogHost(
    date: LocalDate,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var message by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("08:00") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_reminder)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.clearFocusOnTap()
            ) {
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.reminder_hint)) },
                    singleLine = true
                )
                OutlinedButton(onClick = {
                    showTimePickerDialog(context, time) { time = it }
                }) {
                    Text(stringResource(R.string.reminder_time_btn, time))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                viewModel.onReminderAdded(date, time, message)
                onDismiss()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

private fun formatDateRu(date: LocalDate, locale: Locale): String =
    date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale))
