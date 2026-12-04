package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.util.categoryLabel
import java.util.Locale

private val PRESET_COLORS = listOf(
    Color(0xFF2196F3), Color(0xFF9C27B0), Color(0xFF00BCD4), Color(0xFF9E9E9E),
    Color(0xFF4CAF50), Color(0xFFFF9800), Color(0xFF3F51B5), Color(0xFFE91E63),
    Color(0xFF795548), Color(0xFFF44336), Color(0xFF8BC34A), Color(0xFF607D8B)
)

@Composable
fun ShiftTypesContent(
    shiftTypes: List<ShiftTypeEntity>,
    onUpdate: (ShiftTypeEntity) -> Unit
) {
    var editing by remember { mutableStateOf<ShiftTypeEntity?>(null) }

    // Строгий логический порядок категорий
    val sorted = remember(shiftTypes) {
        val order = listOf(
            ShiftCategory.DAY, ShiftCategory.NIGHT, ShiftCategory.PART_TIME,
            ShiftCategory.OFF, ShiftCategory.VACATION, ShiftCategory.SICK,
            ShiftCategory.TIME_OFF, ShiftCategory.STUDY, ShiftCategory.MATERNITY
        )
        shiftTypes.sortedBy { order.indexOf(it.category).let { i -> if (i < 0) Int.MAX_VALUE else i } }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        sorted.forEach { type ->
            ShiftTypeRow(type = type, onClick = { editing = type })
        }
    }

    editing?.let { type ->
        EditShiftTypeDialog(
            type = type,
            onDismiss = { editing = null },
            onSave = {
                onUpdate(it)
                editing = null
            }
        )
    }
}

@Composable
private fun ShiftTypeRow(type: ShiftTypeEntity, onClick: () -> Unit) {
    val color = parseColor(type.color) ?: Color.Gray
    val fallbackName = categoryLabel(type.category)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    type.displayName.ifBlank { fallbackName },
                    style = MaterialTheme.typography.bodyLarge
                )
                val times = if (type.defaultStartTime != null && type.defaultEndTime != null) {
                    "${type.defaultStartTime} - ${type.defaultEndTime}"
                } else {
                    stringResource(R.string.no_time)
                }
                Text(
                    times,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditShiftTypeDialog(
    type: ShiftTypeEntity,
    onDismiss: () -> Unit,
    onSave: (ShiftTypeEntity) -> Unit
) {
    val fallbackName = categoryLabel(type.category)
    var name by remember { mutableStateOf(type.displayName.ifBlank { fallbackName }) }
    var color by remember { mutableStateOf(parseColor(type.color) ?: Color.Gray) }
    var startTime by remember { mutableStateOf(type.defaultStartTime ?: "") }
    var endTime by remember { mutableStateOf(type.defaultEndTime ?: "") }
    var payMethod by remember { mutableStateOf(type.payMethod) }
    var payAmount by remember { mutableStateOf(type.payAmount?.toString() ?: "") }
    var alarmMinutes by remember { mutableStateOf(type.alarmMinutesBefore.toString()) }
    var payMenuExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_shift_type)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.shift_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Цвет
                Text(stringResource(R.string.color), style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PRESET_COLORS.take(6).forEach { c ->
                        ColorDot(c, selected = c == color) { color = c }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PRESET_COLORS.drop(6).forEach { c ->
                        ColorDot(c, selected = c == color) { color = c }
                    }
                }

                // Время
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startTime,
                        onValueChange = { startTime = it.filter { c -> c.isDigit() || c == ':' }.take(5) },
                        label = { Text(stringResource(R.string.start_time)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endTime,
                        onValueChange = { endTime = it.filter { c -> c.isDigit() || c == ':' }.take(5) },
                        label = { Text(stringResource(R.string.end_time)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Способ оплаты
                ExposedDropdownMenuBox(
                    expanded = payMenuExpanded,
                    onExpandedChange = { payMenuExpanded = it }
                ) {
                    OutlinedTextField(
                        value = payMethodLabel(payMethod),
                        // payMethodLabel — @Composable ниже
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.pay_method)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(payMenuExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                    )
                    ExposedDropdownMenu(
                        expanded = payMenuExpanded,
                        onDismissRequest = { payMenuExpanded = false }
                    ) {
                        PayMethod.entries.forEach { method ->
                            DropdownMenuItem(
                                text = { Text(payMethodLabel(method)) }, // composable
                                onClick = {
                                    payMethod = method
                                    payMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = payAmount,
                    onValueChange = { payAmount = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text(stringResource(R.string.amount)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = alarmMinutes,
                    onValueChange = { alarmMinutes = it.filter { c -> c.isDigit() } },
                    label = { Text(stringResource(R.string.alarm_minutes_before)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    type.copy(
                        displayName = name.ifBlank { type.displayName },
                        color = "#${color.toHex()}",
                        defaultStartTime = startTime.ifBlank { null },
                        defaultEndTime = endTime.ifBlank { null },
                        payMethod = payMethod,
                        payAmount = payAmount.toDoubleOrNull(),
                        alarmMinutesBefore = alarmMinutes.toIntOrNull() ?: type.alarmMinutesBefore
                    )
                )
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick)
            .padding(if (selected) 2.dp else 0.dp)
            .then(
                if (selected) {
                    Modifier.background(
                        MaterialTheme.colorScheme.surface,
                        CircleShape
                    ).padding(4.dp)
                } else Modifier
            )
    )
}

private fun parseColor(hex: String): Color? {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (e: Exception) {
        null
    }
}

private fun Color.toHex(): String {
    val argb = (alpha * 255).toInt() shl 24 or
        (red * 255).toInt() shl 16 or
        (green * 255).toInt() shl 8 or
        (blue * 255).toInt()
    return String.format(Locale.US, "%08X", argb)
}

@Composable
private fun payMethodLabel(method: PayMethod): String = when (method) {
    PayMethod.HOURLY -> stringResource(R.string.pay_hourly)
    PayMethod.SALARY -> stringResource(R.string.pay_salary)
    PayMethod.FIXED_PER_SHIFT -> stringResource(R.string.pay_fixed)
    PayMethod.NONE -> stringResource(R.string.pay_none)
}
