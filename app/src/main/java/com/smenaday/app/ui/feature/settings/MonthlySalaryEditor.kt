package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.util.categoryLabel
import com.smenaday.app.ui.util.formatMoney

@Composable
internal fun MonthlySalaryEditor(
    shiftTypes: List<ShiftTypeEntity>,
    currency: String,
    derivedPrice: DerivedSalaryPrice? = null,
    salaryText: String,
    selectedIds: Set<Long>,
    onSalaryChange: (String) -> Unit,
    onToggleType: (Long) -> Unit,
    onUpdateType: (ShiftTypeEntity) -> Unit,
    viewModel: SettingsViewModel
) {
    val eligible = remember(shiftTypes) { salarySortedTypes(shiftTypes) }
    val eligibleIds = remember(eligible) { eligible.map { it.id }.toSet() }

    // Превью: N смен и цена одной в текущем месяце (по несохранённым значениям)
    var preview by remember { mutableStateOf<SettingsViewModel.SalaryPreview?>(null) }
    LaunchedEffect(salaryText, selectedIds) {
        preview = viewModel.salaryPreview(
            salaryText.filter { it.isDigit() }.toDoubleOrNull() ?: 0.0,
            selectedIds
        )
    }

    // Смены «сверх оклада»: подработка, снятые с оклада рабочие,
    // оплачиваемые нерабочие дни — но строго без «Выходного» (OFF)
    val extraTypes = shiftTypes.filter { type ->
        type.category != ShiftCategory.OFF &&
            (type.id !in eligibleIds || type.id !in selectedIds)
    }
    var editingExtra by remember { mutableStateOf<ShiftTypeEntity?>(null) }

    Column(modifier = Modifier.padding(top = 8.dp)) {
        SalaryField(
            value = salaryText,
            onValueChange = onSalaryChange,
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            stringResource(R.string.salary_types_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )

        // Вертикальный список смен с чекбоксами
        Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
            eligible.forEachIndexed { index, type ->
                val name = type.displayName.ifBlank { categoryLabel(type.category) }
                val time = listOfNotNull(type.defaultStartTime, type.defaultEndTime)
                    .joinToString(" – ")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleType(type.id) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(parseColorSafe(type.color))
                    )
                    Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            time.ifEmpty { stringResource(R.string.no_time) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Checkbox(
                        checked = type.id in selectedIds,
                        onCheckedChange = { onToggleType(type.id) }
                    )
                }
                if (index < eligible.lastIndex) {
                    HorizontalDivider()
                }
            }
        }

        // Смены сверх оклада — своя ставка для каждой
        if (extraTypes.isNotEmpty()) {
            Text(
                stringResource(R.string.extra_shifts_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp)
            )
            Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                extraTypes.forEachIndexed { index, type ->
                    val name = type.displayName.ifBlank { categoryLabel(type.category) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingExtra = type }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(parseColorSafe(type.color))
                        )
                        Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                rateText(type, currency, derivedPrice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (index < extraTypes.lastIndex) {
                        HorizontalDivider()
                    }
                }
            }
        }

        // Информационная карточка с динамическим пересчётом
        preview?.let { p ->
            if (p.salary > 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(12.dp)
                ) {
                    Text(
                        text = stringResource(
                            R.string.finance_preview_line,
                            p.shifts,
                            formatMoney(p.costPerShift, currency)
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = stringResource(R.string.finance_preview_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }

    // Тот же редактор типа смены, что и в «Типах смен»
    editingExtra?.let { type ->
        EditShiftTypeDialog(
            type = type,
            derivedPrice = derivedPrice,
            onDismiss = { editingExtra = null },
            onSave = {
                onUpdateType(it)
                editingExtra = null
            }
        )
    }
}

/** Поле «Оклад за месяц» с галочкой применения. */
@Composable
private fun SalaryField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    // true — значение зафиксировано (галочка серая), false — есть правки
    var applied by remember { mutableStateOf(true) }

    fun apply() {
        applied = true
        focusManager.clearFocus()
        keyboard?.hide()
    }

    OutlinedTextField(
        value = value,
        onValueChange = {
            applied = false
            onValueChange(it.filter { c -> c.isDigit() })
        },
        label = { Text(stringResource(R.string.monthly_salary_label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { apply() }),
        trailingIcon = { ApplyCheckIcon(!applied, ::apply) },
        modifier = modifier
    )
}
