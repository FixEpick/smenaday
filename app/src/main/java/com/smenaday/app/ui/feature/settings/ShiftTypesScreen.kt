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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.util.categoryLabel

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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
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
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(20.dp)
            )
        }
    }
}

private fun parseColor(hex: String): Color? =
    runCatching { Color(hex.toColorInt()) }.getOrNull()
