package com.smenaday.app.ui.feature.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.graphics.toColorInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.ui.util.categoryLabel
import java.util.Locale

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

/** Категории, участвующие в расчёте оклада: только День и Ночь. */
private val SALARY_CATEGORIES = setOf(ShiftCategory.DAY, ShiftCategory.NIGHT)

/** Смены для выбора в оклад: рабочие (День/Ночь) со временем — первыми. */
private fun salarySortedTypes(types: List<ShiftTypeEntity>): List<ShiftTypeEntity> =
    types.filter { it.category in SALARY_CATEGORIES }
        .sortedWith(
            compareByDescending<ShiftTypeEntity> {
                it.defaultStartTime != null && it.defaultEndTime != null
            }
        )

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

@Composable
private fun MonthlySalaryEditor(
    shiftTypes: List<ShiftTypeEntity>,
    currency: String,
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
        Card(modifier = Modifier.fillMaxWidth()) {
            Column {
                eligible.forEachIndexed { index, type ->
                    val name = type.displayName.ifBlank { categoryLabel(type.category) }
                    val time = listOfNotNull(type.defaultStartTime, type.defaultEndTime)
                        .joinToString(" – ")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleType(type.id) }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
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
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    }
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
            Card(modifier = Modifier.fillMaxWidth()) {
                Column {
                    extraTypes.forEachIndexed { index, type ->
                        val name = type.displayName.ifBlank { categoryLabel(type.category) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editingExtra = type }
                                .padding(horizontal = 12.dp, vertical = 4.dp),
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
                        if (index < extraTypes.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                        }
                    }
                }
            }
        }

        // Информационная карточка с динамическим пересчётом
        preview?.let { p ->
            if (p.salary > 0) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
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
    }

    editingExtra?.let { type ->
        PayRateDialog(
            type = type,
            onDismiss = { editingExtra = null },
            onSave = {
                onUpdateType(it)
                editingExtra = null
            }
        )
    }
}

// ---------- Общее ----------

/** Галочка применения: серая — есть неприменённые правки, зелёная — значение принято. */
@Composable
private fun ApplyCheckIcon(dirty: Boolean, onApply: () -> Unit) {
    val appliedGreen = if (isSystemInDarkTheme()) {
        Color(0xFF81C784)
    } else {
        Color(0xFF2E7D32)
    }
    IconButton(onClick = onApply) {
        Icon(
            Icons.Default.Check,
            contentDescription = stringResource(
                if (dirty) R.string.apply else R.string.applied
            ),
            tint = if (dirty) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            } else {
                appliedGreen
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

@Composable
private fun CurrencyTaxEditor(
    currency: String,
    taxPercent: String,
    onCurrencyChange: (String) -> Unit,
    onTaxChange: (String) -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var currencyText by remember(currency) { mutableStateOf(currency) }
    var taxText by remember(taxPercent) { mutableStateOf(taxPercent) }
    var currencyApplied by remember { mutableStateOf(true) }
    var taxApplied by remember { mutableStateOf(true) }

    fun applyCurrency() {
        currencyApplied = true
        focusManager.clearFocus()
        keyboard?.hide()
    }

    fun applyTax() {
        taxApplied = true
        focusManager.clearFocus()
        keyboard?.hide()
    }

    Column(modifier = Modifier.padding(top = 8.dp)) {
        OutlinedTextField(
            value = currencyText,
            onValueChange = {
                currencyApplied = false
                currencyText = it
                if (it.length <= 4) onCurrencyChange(it)
            },
            label = { Text(stringResource(R.string.currency_symbol)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { applyCurrency() }),
            trailingIcon = { ApplyCheckIcon(!currencyApplied, ::applyCurrency) },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = taxText,
            onValueChange = {
                taxApplied = false
                taxText = it.filter { c -> c.isDigit() || c == '.' }
                onTaxChange(taxText)
            },
            label = { Text(stringResource(R.string.tax_percent)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { applyTax() }),
            trailingIcon = { ApplyCheckIcon(!taxApplied, ::applyTax) },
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

private fun parseColorSafe(hex: String): Color =
    runCatching { Color(hex.toColorInt()) }.getOrElse {
        Color.Gray
    }

/** Компактный формат денег: «4 000 ₽». */
@Composable
private fun formatMoney(value: Double, currency: String): String {
    val rounded = kotlin.math.round(value).toLong()
    val formatted = String.format(Locale("ru"), "%,d", rounded)
        .replace(',', ' ')
    return "$formatted $currency"
}
