package com.smenaday.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.ui.util.categoryLabel

/**
 * Визуальный конструктор цикла: ряд дней, у каждого — категория.
 * Тап по дню — выбор категории, «+» — добавить день, «×» — удалить день.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CycleBuilder(
    days: List<ShiftCategory>,
    onDaysChange: (List<ShiftCategory>) -> Unit,
    modifier: Modifier = Modifier,
    /** false — чипы только для просмотра (шаблон), без редактирования. */
    enabled: Boolean = true
) {
    var editingIndex by remember { mutableIntStateOf(-1) }
    // true — открыт диалог выбора типа для нового дня (кнопка «+ День»)
    var addingNew by remember { mutableStateOf(false) }

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        days.forEachIndexed { index, category ->
            CycleDayChip(
                index = index,
                category = category,
                editable = enabled,
                onClick = { if (enabled) editingIndex = index },
                onRemove = {
                    if (days.size > 1) {
                        onDaysChange(days.toMutableList().also { it.removeAt(index) })
                    }
                }
            )
        }
        if (enabled) {
            // Кнопка добавления дня: сначала спрашиваем тип дня
            AddDayCard(onClick = { addingNew = true })
        }
    }

    if (editingIndex in days.indices) {
        CategoryPickerDialog(
            current = days[editingIndex],
            onSelect = { cat ->
                onDaysChange(days.toMutableList().also { it[editingIndex] = cat })
                editingIndex = -1
            },
            onDismiss = { editingIndex = -1 }
        )
    }

    // Новый день добавляется сразу с выбранным типом (без лишнего клика)
    if (addingNew) {
        CategoryPickerDialog(
            current = null,
            onSelect = { cat ->
                onDaysChange(days + cat)
                addingNew = false
            },
            onDismiss = { addingNew = false }
        )
    }
}

@Composable
private fun AddDayCard(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_day))
            Text(
                stringResource(R.string.add_day),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun CycleDayChip(
    index: Int,
    category: ShiftCategory,
    editable: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val color = ShiftColors.forCategory(category)
    Card(
        onClick = onClick,
        enabled = editable,
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.18f)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(color)
                )
                if (editable) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.size(20.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.remove_day),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.day_n, index + 1),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                categoryLabel(category),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = color,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun CategoryPickerDialog(
    current: ShiftCategory?,
    onSelect: (ShiftCategory) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.day_type)) },
        text = {
            Column {
                ShiftCategory.entries.forEach { category ->
                    val color = ShiftColors.forCategory(category)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(category) }
                            .padding(vertical = 4.dp)
                    ) {
                        RadioButton(selected = category == current, onClick = { onSelect(category) })
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                        Text(
                            categoryLabel(category),
                            modifier = Modifier.padding(start = 8.dp),
                            color = color
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
