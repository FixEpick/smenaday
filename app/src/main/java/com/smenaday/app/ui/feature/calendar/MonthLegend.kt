package com.smenaday.app.ui.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.domain.WORKING_CATEGORIES
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.ui.theme.ShiftColorArgb
import com.smenaday.app.ui.util.categoryLabel

/** Размер цветной точки легенды. */
private val LEGEND_DOT_SIZE = 8.dp

/** Маска непрозрачности: цвет точки легенды всегда 0xFFRRGGBB. */
private val OPAQUE_MASK = 0xFF000000.toInt()

/** Допустимая длина hex-строки без решётки: RRGGBB или AARRGGBB. */
private const val HEX_LEN_SHORT = 6
private const val HEX_LEN_FULL = 8
private const val HEX_RADIX = 16

/** Допустимые символы hex-цвета. */
private const val HEX_DIGITS = "0123456789abcdefABCDEF"

/**
 * Запись легенды месяца: непрозрачный цвет точки ([argb] всегда с alpha = 0xFF),
 * тип смены (если найден) и количество таких смен в текущем месяце.
 */
internal data class LegendRecord(
    val category: ShiftCategory,
    val argb: Int,
    val shiftType: ShiftType?,
    val count: Int
)

/**
 * Компактная легенда месяца: только те типы, что реально встречаются в сетке
 * этого месяца, с количеством смен. «Выходной», отпуск, больничный, учёба,
 * декрет и отгул не показываем — они читаются по самой сетке.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MonthLegend(cells: List<DayCell>, shiftTypes: List<ShiftType>) {
    val records = remember(cells, shiftTypes) { legendRecords(cells, shiftTypes) }
    if (records.isEmpty()) return
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        records.forEach { record ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(LEGEND_DOT_SIZE)
                        .clip(CircleShape)
                        .background(Color(record.argb))
                )
                Text(
                    text = stringResource(
                        R.string.legend_entry,
                        legendLabel(record),
                        record.count
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Группирует ячейки текущего месяца по типу смены и считает количество смен.
 * Учитываются только рабочие категории (День, Ночь, Подработка); дни вне
 * текущего месяца и типы с нулевым количеством в легенду не попадают.
 */
internal fun legendRecords(cells: List<DayCell>, shiftTypes: List<ShiftType>): List<LegendRecord> {
    val grouped = LinkedHashMap<String, LegendRecord>()
    cells.forEach { cell ->
        val eff = cell.effective ?: return@forEach
        if (!cell.inCurrentMonth || eff.category !in WORKING_CATEGORIES) return@forEach
        val type = eff.shiftTypeId?.let { id -> shiftTypes.firstOrNull { it.id == id } }
        val key = type?.let { "t${it.id}" } ?: "c${eff.category.name}"
        val prev = grouped[key]
        grouped[key] = if (prev != null) {
            prev.copy(count = prev.count + 1)
        } else {
            LegendRecord(
                category = eff.category,
                argb = legendArgb(type?.color, eff.category),
                shiftType = type,
                count = 1
            )
        }
    }
    return grouped.values.filter { it.count > 0 }.sortedBy { it.category.ordinal }
}

/**
 * Цвет точки легенды: цвет типа смены, а если он пуст, некорректен или
 * прозрачен — цвет категории из [ShiftColorArgb]. Результат всегда непрозрачный.
 */
internal fun legendArgb(hex: String?, category: ShiftCategory): Int {
    val parsed = hex
        ?.let { parseHexColor(it) }
        ?.takeIf { it ushr 24 != 0 }
    return (parsed ?: ShiftColorArgb.forCategory(category)) or OPAQUE_MASK
}

/** Разбирает «#RRGGBB» / «#AARRGGBB» без Android-рантайма; null — если это не цвет. */
internal fun parseHexColor(hex: String): Int? {
    val raw = hex.trim().removePrefix("#")
    val validLength = raw.length == HEX_LEN_SHORT || raw.length == HEX_LEN_FULL
    val value = if (validLength && raw.all { it in HEX_DIGITS }) {
        raw.toLongOrNull(HEX_RADIX)
    } else {
        null
    }
    return when {
        value == null -> null
        raw.length == HEX_LEN_SHORT -> value.toInt() or OPAQUE_MASK
        else -> value.toInt()
    }
}

/** Подпись легенды: пользовательское имя типа смены или название категории. */
@Composable
private fun legendLabel(record: LegendRecord): String =
    record.shiftType?.displayName?.takeIf { it.isNotBlank() }
        ?: categoryLabel(record.category)
