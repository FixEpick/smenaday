package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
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
import com.smenaday.app.core.domain.WORKING_CATEGORIES
import com.smenaday.app.ui.components.TimeField
import com.smenaday.app.ui.util.categoryLabel
import com.smenaday.app.ui.util.clearFocusOnTap
import com.smenaday.app.ui.util.formatMoney
import java.util.Locale

private const val COLOR_ROW_SIZE = 6

private val PRESET_COLORS = listOf(
    Color(0xFF2196F3), Color(0xFF9C27B0), Color(0xFF00BCD4), Color(0xFF9E9E9E),
    Color(0xFF4CAF50), Color(0xFFFF9800), Color(0xFF3F51B5), Color(0xFFE91E63),
    Color(0xFF795548), Color(0xFFF44336), Color(0xFF8BC34A), Color(0xFF607D8B)
)

/** Состояние редактора типа смены (сбрасывается при смене типа). */
@Stable
private class ShiftTypeEditorState(type: ShiftTypeEntity, fallbackName: String) {
    var name by mutableStateOf(type.displayName.ifBlank { fallbackName })
    var color by mutableStateOf(parseColor(type.color) ?: Color.Gray)
    var startTime by mutableStateOf(type.defaultStartTime ?: "")
    var endTime by mutableStateOf(type.defaultEndTime ?: "")
    var alarmMinutes by mutableStateOf(type.alarmMinutesBefore.toString())
    var payAmount by mutableStateOf(initialPayAmountText(type.payAmount))
    var salaryDerived by mutableStateOf(type.isSalaryDerived)
    var fullNightShift by mutableStateOf(type.isFullNightShift)
    var defaultBreakMinutes by mutableStateOf(if (type.defaultBreakMinutes > 0) type.defaultBreakMinutes.toString() else "")
}

/**
 * Единый редактор типа смены — используется и в «Типах смен», и в «Финансах
 * и оплате» (карандаш у смены). Единственный источник истины — [ShiftTypeEntity]:
 * способ оплаты, сумма, «цена от оклада за месяц» и «полная ночная смена»
 * хранятся только в типе смены.
 */
@Composable
internal fun EditShiftTypeDialog(
    type: ShiftTypeEntity,
    derivedPrice: DerivedSalaryPrice?,
    onDismiss: () -> Unit,
    onSave: (ShiftTypeEntity) -> Unit
) {
    val fallbackName = categoryLabel(type.category)
    val state = remember(type.id) { ShiftTypeEditorState(type, fallbackName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_shift_type)) },
        text = { ShiftTypeEditorBody(type, state, derivedPrice) },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    type.copy(
                        displayName = state.name.ifBlank { type.displayName },
                        color = "#${state.color.toHex()}",
                        defaultStartTime = state.startTime.ifBlank { null },
                        defaultEndTime = state.endTime.ifBlank { null },
                        alarmMinutesBefore = state.alarmMinutes.toIntOrNull()
                            ?: type.alarmMinutesBefore,
                        payAmount = if (state.salaryDerived) {
                            type.payAmount
                        } else {
                            state.payAmount.toDoubleOrNull()
                        },
                        isSalaryDerived = state.salaryDerived,
                        isFullNightShift = state.fullNightShift,
                        defaultBreakMinutes = state.defaultBreakMinutes.toIntOrNull() ?: 0
                    )
                )
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

/** Содержимое диалога: имя, цвет, время, оплата, «полная ночная», будильник. */
@Composable
private fun ShiftTypeEditorBody(
    type: ShiftTypeEntity,
    state: ShiftTypeEditorState,
    derivedPrice: DerivedSalaryPrice?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Диалог — отдельное окно: тап вне поля скрывает клавиатуру
            .clearFocusOnTap()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = state.name,
            onValueChange = { state.name = it },
            label = { Text(stringResource(R.string.shift_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        ShiftTypeColorSection(state)
        ShiftTypeTimeSection(state)
        ShiftTypePaySection(
            payAmount = state.payAmount,
            onPayAmountChange = { state.payAmount = it },
            salaryDerived = state.salaryDerived,
            onSalaryDerivedChange = { state.salaryDerived = it },
            derivedPrice = derivedPrice
        )
        // Перерыв по умолчанию (для рабочих категорий)
        if (type.category in WORKING_CATEGORIES) {
            OutlinedTextField(
                value = state.defaultBreakMinutes,
                onValueChange = { state.defaultBreakMinutes = it.filter { c -> c.isDigit() } },
                label = { Text(stringResource(R.string.default_break_minutes)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        }
        // Полная ночная смена — только для рабочих категорий
        if (type.category in WORKING_CATEGORIES) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = state.fullNightShift,
                    onCheckedChange = { state.fullNightShift = it }
                )
                Text(
                    text = stringResource(R.string.full_night_shift_label),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        OutlinedTextField(
            value = state.alarmMinutes,
            onValueChange = { state.alarmMinutes = it.filter { c -> c.isDigit() } },
            label = { Text(stringResource(R.string.alarm_minutes_before)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Палитра предустановленных цветов (два ряда по [COLOR_ROW_SIZE]). */
@Composable
private fun ShiftTypeColorSection(state: ShiftTypeEditorState) {
    Text(stringResource(R.string.color), style = MaterialTheme.typography.labelMedium)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PRESET_COLORS.take(COLOR_ROW_SIZE).forEach { c ->
            ColorDot(c, selected = c == state.color) { state.color = c }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PRESET_COLORS.drop(COLOR_ROW_SIZE).forEach { c ->
            ColorDot(c, selected = c == state.color) { state.color = c }
        }
    }
}

/** Время смены: системный TimePickerDialog (24 ч) + сброс времени. */
@Composable
private fun ShiftTypeTimeSection(state: ShiftTypeEditorState) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TimeField(
            label = stringResource(R.string.start_time),
            value = state.startTime,
            onValueChange = { state.startTime = it },
            modifier = Modifier.weight(1f)
        )
        TimeField(
            label = stringResource(R.string.end_time),
            value = state.endTime,
            onValueChange = { state.endTime = it },
            modifier = Modifier.weight(1f)
        )
    }
    if (state.startTime.isNotBlank() || state.endTime.isNotBlank()) {
        TextButton(onClick = {
            state.startTime = ""
            state.endTime = ""
        }) {
            Text(stringResource(R.string.clear_time))
        }
    }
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
                color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}

/** Сумма оплаты в виде строки без лишних нулей ("300", "300.5"). */
private fun initialPayAmountText(amount: Double?): String = when {
    amount == null -> ""
    amount % 1.0 == 0.0 -> amount.toLong().toString()
    else -> amount.toString()
}

private fun parseColor(hex: String): Color? = runCatching { Color(hex.toColorInt()) }.getOrNull()

private fun Color.toHex(): String {
    val argb = (alpha * 255).toInt() shl 24 or
        (red * 255).toInt() shl 16 or
        (green * 255).toInt() shl 8 or
        (blue * 255).toInt()
    return String.format(Locale.US, "%08X", argb)
}
