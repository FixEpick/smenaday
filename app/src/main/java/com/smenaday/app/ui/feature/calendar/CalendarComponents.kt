package com.smenaday.app.ui.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.smenaday.app.R
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.core.util.DurationFormatter
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.ui.util.categoryLabel
import com.smenaday.app.ui.util.monthTitle
import java.time.LocalDate
import java.time.YearMonth

/** Шторка со списком профилей и переключателем «Показывать в календаре». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfilesSheet(
    profiles: List<Profile>,
    mainProfileId: Long?,
    overlayProfileId: Long?,
    onToggle: (Long, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.profiles_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 8.dp)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cancel))
                }
            }
            profiles.forEach { profile ->
                val isMain = profile.id == mainProfileId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Подпись под именем: основной профиль или назначение переключателя.
                        // Отдельная колонка (а не текст справа) — иначе при крупном
                        // системном шрифте имя сжималось почти до нуля
                        Text(
                            text = stringResource(
                                if (isMain) R.string.profile_main else R.string.show_in_calendar
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!isMain) {
                        Switch(
                            checked = overlayProfileId == profile.id,
                            onCheckedChange = { onToggle(profile.id, it) }
                        )
                    }
                }
            }
        }
    }
}

/** Закреплённый заголовок месяца при скролле. */
@Composable
internal fun MonthHeader(yearMonth: YearMonth) {
    Text(
        text = monthTitle(yearMonth, LocalConfiguration.current.locales[0]),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

/** Зазор между ячейками: убирает «тёмные уголки» на стыке скруглённых ячеек. */
private val CELL_SPACING = 3.dp
private val CELL_SHAPE = RoundedCornerShape(10.dp)

/** Толщина обводки «сегодня»: яркая и заметная в обеих темах. */
private val TODAY_BORDER_WIDTH = 3.dp

/** Сетка одного месяца: дни недели + ячейки + легенда типов смен месяца. */
@Composable
internal fun MonthGrid(
    yearMonth: YearMonth,
    cache: CalendarCache,
    overlay: CalendarCache?,
    viewModel: CalendarViewModel,
    today: LocalDate = LocalDate.now()
) {
    val cells = remember(cache, overlay, yearMonth, today) {
        viewModel.buildMonthDaysCached(yearMonth, cache, overlay, today)
    }
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(CELL_SPACING)
    ) {
        WeekdayHeader()
        cells.chunked(7).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CELL_SPACING)
            ) {
                row.forEach { cell ->
                    DayCellView(
                        cell = cell,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (cell.inCurrentMonth) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.onDayClick(cell.date)
                            }
                        }
                    )
                }
            }
        }
        MonthLegend(cells = cells, shiftTypes = cache.shiftTypes)
    }
}

/** Строка дней недели Пн–Вс. */
@Composable
private fun WeekdayHeader() {
    val locale = LocalConfiguration.current.locales[0]
    val labels = remember(locale) {
        (1..7).map { day ->
            java.time.DayOfWeek.of(day)
                .getDisplayName(java.time.format.TextStyle.NARROW, locale)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(CELL_SPACING)
    ) {
        labels.forEach { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Автоуменьшение шрифта: строка колонки не переносится и не режется на узком экране. */
private val SHIFT_TITLE_AUTO_SIZE = TextAutoSize.StepBased(
    minFontSize = 8.sp,
    maxFontSize = 12.sp,
    stepSize = 1.sp
)
private val SHIFT_META_AUTO_SIZE = TextAutoSize.StepBased(
    minFontSize = 8.sp,
    maxFontSize = 11.sp,
    stepSize = 1.sp
)

/**
 * Колонка «Сегодня» / «Далее» максимум в две строки:
 * 1) «Сегодня — Ночь» / «Далее (22 дек.) — День» — подпись приглушённая, имя смены выделено;
 * 2) «20:00–8:00 · через 8ч 48м» — только для рабочей смены (нет смены — строки нет).
 */
@Composable
internal fun ShiftInfo(
    label: String,
    shift: EffectiveDay?,
    shiftTypes: List<ShiftType>,
    modifier: Modifier = Modifier,
    isRunning: Boolean = false,
    remaining: String? = null
) {
    val isWorking = shift?.isWorking == true
    val name = shiftName(shift, shiftTypes)
    val meta = ShiftInfoText.metaLine(
        time = shiftTimeRange(shift),
        remaining = remaining,
        separator = stringResource(R.string.shift_meta_sep)
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ShiftTitleLine(label = label, name = name, isWorking = isWorking, isRunning = isRunning)
        if (meta != null) {
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = SHIFT_META_AUTO_SIZE
            )
        }
    }
}

/** Первая строка колонки: «Сегодня — Ночь» / «Сегодня — нет смены». */
@Composable
private fun ShiftTitleLine(label: String, name: String, isWorking: Boolean, isRunning: Boolean) {
    val parts = ShiftInfoText.titleParts(
        label = label,
        name = name,
        separator = stringResource(R.string.shift_title_sep)
    )
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val nameColor = when {
        !isWorking -> MaterialTheme.colorScheme.onSurfaceVariant
        isRunning -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val nameWeight = if (isWorking) FontWeight.SemiBold else FontWeight.Normal
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = labelColor)) { append(parts.label) }
            append(parts.separator)
            withStyle(SpanStyle(color = nameColor, fontWeight = nameWeight)) {
                append(parts.name)
            }
        },
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = SHIFT_TITLE_AUTO_SIZE
    )
}

/** Название смены: пользовательское имя типа смены или категория. */
@Composable
private fun shiftName(shift: EffectiveDay?, shiftTypes: List<ShiftType>): String {
    if (shift == null) return stringResource(R.string.no_shift)
    val customName = shift.shiftTypeId?.let { id ->
        shiftTypes.firstOrNull { it.id == id }?.displayName?.takeIf { it.isNotBlank() }
    }
    return customName ?: categoryLabel(shift.category)
}

/** «11:05–20:00» для рабочей смены; null для выходных и дней без смены. */
@Composable
private fun shiftTimeRange(shift: EffectiveDay?): String? {
    if (shift == null || !shift.isWorking) return null
    val start = shift.startTime?.let(DateTimeConverters::formatTime)
    val end = shift.endTime?.let(DateTimeConverters::formatTime)
    return if (start != null && end != null) {
        stringResource(R.string.time_range_compact, start, end)
    } else {
        null
    }
}

/** Компактный таймер «через 20ч 48м» / «осталось 3ч 10м» (null — не показываем). */
@Composable
internal fun remainingText(target: java.time.LocalDateTime?, now: java.time.LocalDateTime, prefixRes: Int): String? {
    if (target == null) return null
    val minutes = java.time.Duration.between(now, target).toMinutes()
    return stringResource(prefixRes, DurationFormatter.formatShort(LocalContext.current, minutes))
}

@Composable
private fun DayCellView(cell: DayCell, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val categoryColor = cell.colorHex?.let { hex ->
        runCatching { Color(hex.toColorInt()) }.getOrNull()
    } ?: cell.effective?.let {
        ShiftColors.forCategory(it.category)
    }
    val background = when {
        !cell.inCurrentMonth -> Color.Transparent
        // «Сегодня» без своей заливки: фон как у обычного дня,
        // выделяется только яркой обводкой (см. ниже)
        cell.effective != null && cell.effective.isWorking && categoryColor != null ->
            categoryColor.copy(alpha = 0.32f)
        cell.effective?.category == ShiftCategory.OFF ->
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        cell.effective != null && cell.effective.category != ShiftCategory.DAY ->
            ShiftColors.forCategory(cell.effective.category).copy(alpha = 0.18f)
        cell.isWeekend -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        else -> Color.Transparent
    }
    // Для цветных ячеек смен контраст текста считаем по яркости
    // итогового фона (важно при динамических цветах и в обеих темах)
    val isColoredShift = cell.inCurrentMonth &&
        cell.effective?.isWorking == true && categoryColor != null
    val cellLuminance = if (isColoredShift) {
        background.compositeOver(MaterialTheme.colorScheme.surface).luminance()
    } else 0f
    val textColor = when {
        !cell.inCurrentMonth -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
        isColoredShift -> if (cellLuminance > 0.45f) Color.Black else Color.White
        cell.isWeekend -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(CELL_SHAPE)
            .background(background)
            // «Сегодня» — только яркая обводка поверх фона (после clip/background),
            // чтобы она не обрезалась и не перекрывалась выделением дня
            .then(
                if (cell.isToday) {
                    Modifier.border(
                        width = TODAY_BORDER_WIDTH,
                        color = MaterialTheme.colorScheme.primary,
                        shape = CELL_SHAPE
                    )
                } else Modifier
            )
            .then(
                if (cell.inCurrentMonth) {
                    Modifier
                        .clickable(onClick = onClick)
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
        // Бейдж количества слотов, если смен в дне больше одной
        if (cell.inCurrentMonth && cell.slotCount > 1) {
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
        // Полоска смены профиля-оверлея внизу ячейки
        cell.overlayColorHex?.let { hex ->
            val overlayColor = runCatching {
                Color(hex.toColorInt())
            }.getOrNull() ?: return@let
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .fillMaxWidth(0.55f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(overlayColor)
            )
        }
        // Иконки заметки/напоминания (правый верхний угол)
        if (cell.inCurrentMonth && (cell.hasNotes || cell.hasReminders)) {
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
    }
}
