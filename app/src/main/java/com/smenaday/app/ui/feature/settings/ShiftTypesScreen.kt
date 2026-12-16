package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ShiftTypeEntity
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
    onUpdate: (ShiftTypeEntity) -> Unit,
    /** Превью динамической цены смены от оклада за текущий месяц. */
    derivedPrice: DerivedSalaryPrice? = null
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
            derivedPrice = derivedPrice,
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
            Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
private fun EditShiftTypeDialog(
    type: ShiftTypeEntity,
    derivedPrice: DerivedSalaryPrice?,
    onDismiss: () -> Unit,
    onSave: (ShiftTypeEntity) -> Unit
) {
    val fallbackName = categoryLabel(type.category)
    var name by remember { mutableStateOf(type.displayName.ifBlank { fallbackName }) }
    var color by remember { mutableStateOf(parseColor(type.color) ?: Color.Gray) }
    var startTime by remember { mutableStateOf(type.defaultStartTime ?: "") }
    var endTime by remember { mutableStateOf(type.defaultEndTime ?: "") }
    var alarmMinutes by remember { mutableStateOf(type.alarmMinutesBefore.toString()) }
    var payAmount by remember {
        mutableStateOf(
            type.payAmount?.let {
                if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
            } ?: ""
        )
    }
    var salaryDerived by remember { mutableStateOf(type.isSalaryDerived) }
    var fullNightShift by remember { mutableStateOf(type.isFullNightShift) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_shift_type)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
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

                // Оплата: фиксированная сумма или динамическая цена от оклада
                ShiftTypePaySection(
                    payAmount = payAmount,
                    onPayAmountChange = { payAmount = it },
                    salaryDerived = salaryDerived,
                    onSalaryDerivedChange = { salaryDerived = it },
                    derivedPrice = derivedPrice
                )

                // Полная ночная смена
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = fullNightShift,
                        onCheckedChange = { fullNightShift = it }
                    )
                    Text(
                        text = stringResource(R.string.full_night_shift_label),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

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
                        alarmMinutesBefore = alarmMinutes.toIntOrNull() ?: type.alarmMinutesBefore,
                        payAmount = if (salaryDerived) {
                            type.payAmount
                        } else {
                            payAmount.toDoubleOrNull()
                        },
                        isSalaryDerived = salaryDerived,
                        isFullNightShift = fullNightShift
                    )
                )
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/** Блок оплаты: галочка «от оклада» + превью цены либо поле суммы. */
@Composable
private fun ShiftTypePaySection(
    payAmount: String,
    onPayAmountChange: (String) -> Unit,
    salaryDerived: Boolean,
    onSalaryDerivedChange: (Boolean) -> Unit,
    derivedPrice: DerivedSalaryPrice?
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = salaryDerived, onCheckedChange = onSalaryDerivedChange)
        Text(
            text = stringResource(R.string.salary_derived_label),
            style = MaterialTheme.typography.bodyMedium
        )
    }
    if (salaryDerived) {
        if (derivedPrice != null) {
            Text(
                text = stringResource(
                    R.string.derived_pay_preview,
                    formatMoney(derivedPrice.costPerShift, derivedPrice.currency),
                    pluralStringResource(
                        R.plurals.shifts_count,
                        derivedPrice.shifts,
                        derivedPrice.shifts
                    )
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            Text(
                text = stringResource(R.string.derived_pay_no_salary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        OutlinedTextField(
            value = payAmount,
            onValueChange = { onPayAmountChange(it.filter { c -> c.isDigit() || c == '.' }) },
            label = { Text(stringResource(R.string.amount)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Кружок выбранного цвета: сам цвет полностью виден + яркая контрастная обводка. */
@Composable
private fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 2.dp else 0.dp,
                color = if (selected) Color.White else Color.Transparent,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}

private fun parseColor(hex: String): Color? {
    return try {
        Color(hex.toColorInt())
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
