package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.domain.WORKING_CATEGORIES
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.util.categoryLabel
import java.util.Locale

/**
 * Экран «Финансы и оплата»: валюта/НДФЛ, режим расчёта (ставки смен
 * или фиксированный оклад за месяц) и динамический пересчёт цены смены.
 */
@Composable
fun FinanceContent(
    state: SettingsUiState,
    viewModel: SettingsViewModel
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Блок 1: валюта и налоги
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    stringResource(R.string.section_currency_tax),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                CurrencyTaxEditor(
                    currency = state.currencySymbol,
                    taxPercent = state.taxPercent,
                    onCurrencyChange = viewModel::updateCurrencySymbol,
                    onTaxChange = viewModel::updateTaxPercent
                )
            }
        }

        // Блок 2: режим расчёта оплаты
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    stringResource(R.string.pay_mode_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    SegmentedButton(
                        selected = state.payMode == PayMode.BY_SHIFT,
                        onClick = { viewModel.updatePayMode(PayMode.BY_SHIFT) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) {
                        Text(stringResource(R.string.pay_mode_by_shift))
                    }
                    SegmentedButton(
                        selected = state.payMode == PayMode.MONTHLY_FIXED,
                        onClick = { viewModel.updatePayMode(PayMode.MONTHLY_FIXED) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) {
                        Text(stringResource(R.string.pay_mode_monthly))
                    }
                }

                when (state.payMode) {
                    PayMode.BY_SHIFT -> ShiftRatesList(
                        shiftTypes = state.shiftTypes,
                        currency = state.currencySymbol,
                        onUpdate = viewModel::updateShiftType
                    )
                    PayMode.MONTHLY_FIXED -> MonthlySalaryEditor(
                        state = state,
                        viewModel = viewModel
                    )
                }
            }
        }
    }
}

/** Рабочие типы смен со временем — кандидаты в расчёт оклада. */
private fun salaryEligibleTypes(types: List<ShiftTypeEntity>): List<ShiftTypeEntity> =
    types.filter {
        it.category in WORKING_CATEGORIES &&
            it.defaultStartTime != null && it.defaultEndTime != null
    }

// ---------- Вариант А: ставки по сменам ----------

@Composable
private fun ShiftRatesList(
    shiftTypes: List<ShiftTypeEntity>,
    currency: String,
    onUpdate: (ShiftTypeEntity) -> Unit
) {
    var editing by remember { mutableStateOf<ShiftTypeEntity?>(null) }

    Column(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            stringResource(R.string.shift_rates_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        shiftTypes.forEach { type ->
            val name = type.displayName.ifBlank { categoryLabel(type.category) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { editing = type }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        rateText(type, currency),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    editing?.let { type ->
        PayRateDialog(
            type = type,
            onDismiss = { editing = null },
            onSave = {
                onUpdate(it)
                editing = null
            }
        )
    }
}

/** «Часовая · 500 ₽/ч», «Фикс за смену · 4 000 ₽/смена», «Оклад», «Нет». */
@Composable
private fun rateText(type: ShiftTypeEntity, currency: String): String {
    val amount = type.payAmount
    val money = amount?.let { formatMoney(it, currency) } ?: return stringResource(R.string.no_pay)
    return when (type.payMethod) {
        PayMethod.HOURLY -> stringResource(R.string.pay_hourly) + " · " +
            stringResource(R.string.rate_per_hour, money)
        PayMethod.FIXED_PER_SHIFT -> stringResource(R.string.pay_fixed) + " · " +
            stringResource(R.string.rate_per_shift, money)
        PayMethod.SALARY -> stringResource(R.string.pay_salary)
        PayMethod.NONE -> stringResource(R.string.pay_none)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PayRateDialog(
    type: ShiftTypeEntity,
    onDismiss: () -> Unit,
    onSave: (ShiftTypeEntity) -> Unit
) {
    val fallbackName = categoryLabel(type.category)
    var payMethod by remember { mutableStateOf(type.payMethod) }
    var payAmount by remember { mutableStateOf(type.payAmount?.toString() ?: "") }
    var menuExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(type.displayName.ifBlank { fallbackName })
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExposedDropdownMenuBox(
                    expanded = menuExpanded,
                    onExpandedChange = { menuExpanded = it }
                ) {
                    OutlinedTextField(
                        value = payMethodLabel(payMethod),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.pay_method)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(menuExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                    )
                    ExposedDropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        PayMethod.entries.forEach { method ->
                            DropdownMenuItem(
                                text = { Text(payMethodLabel(method)) },
                                onClick = {
                                    payMethod = method
                                    menuExpanded = false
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
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    type.copy(
                        payMethod = payMethod,
                        payAmount = payAmount.toDoubleOrNull()
                    )
                )
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

// ---------- Вариант Б: фиксированный оклад ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthlySalaryEditor(
    state: SettingsUiState,
    viewModel: SettingsViewModel
) {
    val eligible = remember(state.shiftTypes) { salaryEligibleTypes(state.shiftTypes) }
    val eligibleIds = remember(eligible) { eligible.map { it.id }.toSet() }

    // Выбранные типы: сохранённый набор; если пуст — все подходящие (дефолт)
    val selectedIds = state.salaryShiftTypeIds.ifEmpty { eligibleIds }

    var salaryText by remember(state.monthlySalary) {
        mutableStateOf(state.monthlySalary)
    }

    // Превью: N смен и цена одной в текущем месяце
    var preview by remember { mutableStateOf<SettingsViewModel.SalaryPreview?>(null) }
    LaunchedEffect(state.payMode, state.monthlySalary, state.salaryShiftTypeIds) {
        preview = viewModel.salaryPreview()
    }

    Column(modifier = Modifier.padding(top = 8.dp)) {
        OutlinedTextField(
            value = salaryText,
            onValueChange = {
                salaryText = it.filter { c -> c.isDigit() }
                viewModel.updateMonthlySalary(it)
            },
            label = { Text(stringResource(R.string.monthly_salary_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            stringResource(R.string.salary_types_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            eligible.forEach { type ->
                val name = type.displayName.ifBlank { categoryLabel(type.category) }
                FilterChip(
                    selected = type.id in selectedIds,
                    onClick = {
                        // При первом клике базируемся на эффективному набору (дефолт = все)
                        val base = state.salaryShiftTypeIds.ifEmpty { eligibleIds }
                        val newSet = if (type.id in base) base - type.id else base + type.id
                        viewModel.updateSalaryShiftTypeIds(newSet)
                    },
                    label = { Text(name) }
                )
            }
        }

        // Информационная карточка с динамическим пересчётом
        preview?.let { p ->
            if (p.salary > 0) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = stringResource(
                                R.string.finance_preview_line,
                                p.shifts,
                                formatMoney(p.costPerShift, state.currencySymbol)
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
    }
}

// ---------- Общее ----------

@Composable
private fun CurrencyTaxEditor(
    currency: String,
    taxPercent: String,
    onCurrencyChange: (String) -> Unit,
    onTaxChange: (String) -> Unit
) {
    var currencyText by remember(currency) { mutableStateOf(currency) }
    var taxText by remember(taxPercent) { mutableStateOf(taxPercent) }

    Column(modifier = Modifier.padding(top = 8.dp)) {
        OutlinedTextField(
            value = currencyText,
            onValueChange = {
                currencyText = it
                if (it.length <= 4) onCurrencyChange(it)
            },
            label = { Text(stringResource(R.string.currency_symbol)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = taxText,
            onValueChange = {
                taxText = it.filter { c -> c.isDigit() || c == '.' }
                onTaxChange(taxText)
            },
            label = { Text(stringResource(R.string.tax_percent)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        )
    }
}

@Composable
private fun payMethodLabel(method: PayMethod): String = when (method) {
    PayMethod.HOURLY -> stringResource(R.string.pay_hourly)
    PayMethod.SALARY -> stringResource(R.string.pay_salary)
    PayMethod.FIXED_PER_SHIFT -> stringResource(R.string.pay_fixed)
    PayMethod.NONE -> stringResource(R.string.pay_none)
}

/** Компактный формат денег: «4 000 ₽». */
@Composable
private fun formatMoney(value: Double, currency: String): String {
    val rounded = kotlin.math.round(value).toLong()
    val formatted = String.format(Locale("ru"), "%,d", rounded)
        .replace(',', ' ')
    return "$formatted $currency"
}
