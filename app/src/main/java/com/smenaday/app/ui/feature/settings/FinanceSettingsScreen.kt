package com.smenaday.app.ui.feature.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.ui.util.categoryLabel

/**
 * Экран «Финансы и оплата»: валюта/НДФЛ, режим расчёта (ставки смен
 * или фиксированный оклад за месяц) и динамический пересчёт цены смены.
 * Все правки — в локальном состоянии, сохраняются кнопкой «Сохранить».
 */
@Composable
fun FinanceContent(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val strSavedToast = stringResource(R.string.saved_toast)

    // Зелёная галочка подтверждения (учитывает тёмную тему)
    val checkGreen = if (isSystemInDarkTheme()) {
        Color(0xFF81C784)
    } else {
        Color(0xFF2E7D32)
    }

    // Локальное состояние редактирования
    var currencyText by remember(state.currencySymbol) { mutableStateOf(state.currencySymbol) }
    var taxText by remember(state.taxPercent) { mutableStateOf(state.taxPercent) }
    var payMode by remember(state.payMode) { mutableStateOf(state.payMode) }
    var salaryText by remember(state.monthlySalary) { mutableStateOf(state.monthlySalary) }
    var types by remember(state.shiftTypes) { mutableStateOf(state.shiftTypes) }
    // null — пользователь ещё не трогал выбор; иначе явный набор id
    var selectedIds by remember { mutableStateOf<Set<Long>?>(null) }

    // Кандидаты в оклад — только основные рабочие смены (День/Ночь)
    val eligibleIds = remember(types) {
        salarySortedTypes(types).map { it.id }.toSet()
    }
    // Дефолт в окладе — рабочие смены со временем (как раньше)
    val defaultIds = remember(types) {
        types.filter {
            it.category in SALARY_CATEGORIES &&
                it.defaultStartTime != null && it.defaultEndTime != null
        }.map { it.id }.toSet()
    }
    // Только актуальные кандидаты в оклад (отсекаем устаревшие id)
    val effectiveIds = (selectedIds
        ?: state.salaryShiftTypeIds.ifEmpty { defaultIds }) intersect eligibleIds

    fun updateType(updated: ShiftTypeEntity) {
        types = types.map { if (it.id == updated.id) updated else it }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTapGestures { focusManager.clearFocus() }
            },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Блок 1: валюта и налоги
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    stringResource(R.string.section_currency_tax),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                CurrencyTaxEditor(
                    currency = currencyText,
                    taxPercent = taxText,
                    onCurrencyChange = { currencyText = it },
                    onTaxChange = { taxText = it }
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
                        selected = payMode == PayMode.BY_SHIFT,
                        onClick = { payMode = PayMode.BY_SHIFT },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = {
                            if (payMode == PayMode.BY_SHIFT) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = checkGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    ) {
                        Text(stringResource(R.string.pay_mode_by_shift))
                    }
                    SegmentedButton(
                        selected = payMode == PayMode.MONTHLY_FIXED,
                        onClick = { payMode = PayMode.MONTHLY_FIXED },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = {
                            if (payMode == PayMode.MONTHLY_FIXED) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = checkGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    ) {
                        Text(stringResource(R.string.pay_mode_monthly))
                    }
                }

                when (payMode) {
                    PayMode.BY_SHIFT -> ShiftRatesList(
                        shiftTypes = types,
                        currency = currencyText.ifBlank { "₽" },
                        onUpdate = ::updateType
                    )
                    PayMode.MONTHLY_FIXED -> MonthlySalaryEditor(
                        shiftTypes = types,
                        currency = currencyText.ifBlank { "₽" },
                        salaryText = salaryText,
                        selectedIds = effectiveIds,
                        onSalaryChange = { salaryText = it },
                        onToggleType = { id ->
                            // Базируемся на эффективном наборе (дефолт = все подходящие)
                            val base = effectiveIds
                            selectedIds = if (id in base) base - id else base + id
                        },
                        onUpdateType = ::updateType,
                        viewModel = viewModel
                    )
                }
            }
        }

        // Кнопка «Сохранить»
        Button(
            onClick = {
                val changedTypes = types.filter { local ->
                    state.shiftTypes.firstOrNull { it.id == local.id } != local
                }
                viewModel.saveFinance(
                    currencySymbol = currencyText,
                    taxPercent = taxText,
                    payMode = payMode,
                    monthlySalary = salaryText,
                    salaryShiftTypeIds = effectiveIds,
                    updatedShiftTypes = changedTypes
                )
                Toast.makeText(
                    context,
                    strSavedToast,
                    Toast.LENGTH_SHORT
                ).show()
                onSaved()
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        ) {
            Text(stringResource(R.string.save))
        }
    }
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
                Icon(
                    Icons.Outlined.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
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
