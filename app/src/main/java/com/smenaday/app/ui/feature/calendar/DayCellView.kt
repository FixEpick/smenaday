package com.smenaday.app.ui.feature.calendar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.theme.ShiftColors

/** Форма ячейки дня. */
private val CELL_SHAPE = RoundedCornerShape(10.dp)

/** Толщина обводки «сегодня»: яркая и заметная в обеих темах. */
private val TODAY_BORDER_WIDTH = 3.dp

/** Толщина обводки выбранного дня (режим мультивыбора). */
private val SELECTED_BORDER_WIDTH = 2.dp

// Прозрачности/пороги вынесены в константы, чтобы не было магических чисел.
private const val SHIFT_BG_ALPHA = 0.32f
private const val OFF_BG_ALPHA = 0.35f
private const val OTHER_CATEGORY_BG_ALPHA = 0.18f
private const val WEEKEND_BG_ALPHA = 0.5f
private const val SELECTION_TINT_ALPHA = 0.28f
private const val DIM_TEXT_ALPHA = 0.35f
private const val WEEKEND_TEXT_ALPHA = 0.7f
private const val LUMINANCE_THRESHOLD = 0.45f
private const val OVERLAY_STRIP_WIDTH_FRACTION = 0.55f

/**
 * Одна ячейка дня месяца: число, цвет смены, бейдж числа слотов,
 * полоска оверлея, иконки заметок, обводка «сегодня» и выделение
 * в режиме мультивыбора.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DayCellView(
    cell: DayCell,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null
) {
    val background = dayCellBackground(cell)
    val textColor = dayCellTextColor(cell, background)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(CELL_SHAPE)
            .background(background)
            // Выделение в режиме мультивыбора — полупрозрачная заливка поверх фона дня
            .selectedTint(selected)
            // «Сегодня» / выбранный день — обводка поверх фона (после clip/background)
            .cellBorder(cell.isToday, selected)
            .then(
                if (cell.inCurrentMonth && onClick != null) {
                    Modifier
                        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                        .testTag("calendar_day_cell")
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = cell.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (cell.isToday) FontWeight.Bold else FontWeight.Normal,
                color = textColor,
                maxLines = 1
            )
        }
        SlotCountBadge(cell)
        CellOverlayStrip(cell.overlayColorHex)
        CellNoteIcons(cell)
    }
}

/** Фон ячейки дня: цвет смены/категории, выходной или прозрачный. */
@Composable
private fun dayCellBackground(cell: DayCell): Color {
    val categoryColor = cellCategoryColor(cell)
    return when {
        !cell.inCurrentMonth -> Color.Transparent
        // «Сегодня» без своей заливки: фон как у обычного дня,
        // выделяется только яркой обводкой (см. cellBorder)
        cell.effective != null && cell.effective.isWorking && categoryColor != null ->
            categoryColor.copy(alpha = SHIFT_BG_ALPHA)
        cell.effective?.category == ShiftCategory.OFF ->
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = OFF_BG_ALPHA)
        cell.effective != null && cell.effective.category != ShiftCategory.DAY ->
            ShiftColors.forCategory(cell.effective.category).copy(alpha = OTHER_CATEGORY_BG_ALPHA)
        cell.isWeekend -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = WEEKEND_BG_ALPHA)
        else -> Color.Transparent
    }
}

/** Цвет текста ячейки; для цветных смен контраст считаем по яркости фона. */
@Composable
private fun dayCellTextColor(cell: DayCell, background: Color): Color {
    val categoryColor = cellCategoryColor(cell)
    val isColoredShift = cell.inCurrentMonth &&
        cell.effective?.isWorking == true && categoryColor != null
    val cellLuminance = if (isColoredShift) {
        background.compositeOver(MaterialTheme.colorScheme.surface).luminance()
    } else 0f
    return when {
        !cell.inCurrentMonth -> MaterialTheme.colorScheme.onSurface.copy(alpha = DIM_TEXT_ALPHA)
        isColoredShift -> if (cellLuminance > LUMINANCE_THRESHOLD) Color.Black else Color.White
        cell.isWeekend -> MaterialTheme.colorScheme.onSurface.copy(alpha = WEEKEND_TEXT_ALPHA)
        else -> MaterialTheme.colorScheme.onSurface
    }
}

/** Цвет смены из настроек типа смены, иначе — цвет категории. */
private fun cellCategoryColor(cell: DayCell): Color? =
    cell.colorHex?.let { hex ->
        runCatching { Color(hex.toColorInt()) }.getOrNull()
    } ?: cell.effective?.let { ShiftColors.forCategory(it.category) }

/** Подсветка выбранного дня в режиме мультивыбора. */
@Composable
private fun Modifier.selectedTint(selected: Boolean): Modifier =
    if (selected) {
        background(MaterialTheme.colorScheme.primary.copy(alpha = SELECTION_TINT_ALPHA))
    } else {
        this
    }

/** Обводка ячейки: «сегодня» — толстая, выбранный день — обычная. */
@Composable
private fun Modifier.cellBorder(isToday: Boolean, selected: Boolean): Modifier = when {
    isToday -> border(
        width = TODAY_BORDER_WIDTH,
        color = MaterialTheme.colorScheme.primary,
        shape = CELL_SHAPE
    )
    selected -> border(
        width = SELECTED_BORDER_WIDTH,
        color = MaterialTheme.colorScheme.primary,
        shape = CELL_SHAPE
    )
    else -> this
}

/** Бейдж количества слотов, если смен в дне больше одной. */
@Composable
private fun BoxScope.SlotCountBadge(cell: DayCell) {
    if (!cell.inCurrentMonth || cell.slotCount <= 1) return
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(3.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 4.dp, vertical = 1.dp)
    ) {
        Text(
            text = cell.slotCount.toString(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 1
        )
    }
}

/** Полоска смены профиля-оверлея внизу ячейки. */
@Composable
private fun BoxScope.CellOverlayStrip(colorHex: String?) {
    if (colorHex == null) return
    val overlayColor = runCatching { Color(colorHex.toColorInt()) }.getOrNull() ?: return
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 3.dp)
            .fillMaxWidth(OVERLAY_STRIP_WIDTH_FRACTION)
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(overlayColor)
    )
}

/** Иконки заметки/напоминания (правый верхний угол). */
@Composable
private fun BoxScope.CellNoteIcons(cell: DayCell) {
    if (!cell.inCurrentMonth || (!cell.hasNotes && !cell.hasReminders)) return
    Row(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        if (cell.hasNotes) {
            Icon(
                imageVector = Icons.Filled.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(9.dp)
            )
        }
        if (cell.hasReminders) {
            Icon(
                imageVector = Icons.Filled.Notifications,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(9.dp)
            )
        }
    }
}
