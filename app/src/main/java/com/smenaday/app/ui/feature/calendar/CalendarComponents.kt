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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.smenaday.app.R
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.util.DurationFormatter
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.ui.util.categoryLabel
import com.smenaday.app.ui.util.monthTitle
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
                    modifier = Modifier.padding(bottom = 8.dp)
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
                            style = MaterialTheme.typography.bodyLarge
                        )
                        if (isMain) {
                            Text(
                                text = stringResource(R.string.profile_main),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!isMain) {
                        Switch(
                            checked = overlayProfileId == profile.id,
                            onCheckedChange = { onToggle(profile.id, it) }
                        )
                        Text(
                            text = stringResource(R.string.show_in_calendar),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp)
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

/** Сетка одного месяца: дни недели + ячейки. */
@Composable
internal fun MonthGrid(
    yearMonth: YearMonth,
    cache: CalendarCache,
    overlay: CalendarCache?,
    viewModel: CalendarViewModel
) {
    val cells = remember(cache, overlay, yearMonth) {
        viewModel.buildMonthDaysCached(yearMonth, cache, overlay)
    }
    val haptic = LocalHapticFeedback.current
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        WeekdayHeader()
        cells.chunked(7).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.forEach { cell ->
                    Box(modifier = Modifier.weight(1f)) {
                        DayCellView(
                            cell = cell,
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
        }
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
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        labels.forEach { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
internal fun ShiftInfo(
    label: String,
    shift: EffectiveDay?,
    isRunning: Boolean = false,
    remaining: String? = null
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = shiftValue(shift, isRunning),
            style = MaterialTheme.typography.bodyMedium
        )
        if (remaining != null) {
            Text(
                text = remaining,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** "День (11:05 - 20:00)", "Идёт" для текущей смены или "нет смены" — без дублирования label. */
@Composable
internal fun shiftValue(eff: EffectiveDay?, isRunning: Boolean = false): String =
    when {
        eff == null || !eff.isWorking -> stringResource(R.string.no_shift)
        isRunning -> stringResource(R.string.shift_running)
        else -> {
            val start = eff.startTime?.let(DateTimeConverters::formatTime) ?: "--:--"
            val end = eff.endTime?.let(DateTimeConverters::formatTime) ?: "--:--"
            "${categoryLabel(eff.category)} ($start - $end)"
        }
    }

/** «через 1 д. 6 ч. 56 мин.» / «осталось 3 ч.» до момента [target] (null — не показываем). */
@Composable
internal fun remainingText(target: java.time.LocalDateTime?, now: java.time.LocalDateTime, prefixRes: Int): String? {
    if (target == null) return null
    val minutes = java.time.Duration.between(now, target).toMinutes()
    return stringResource(prefixRes, DurationFormatter.format(LocalContext.current, minutes))
}

@Composable
private fun DayCellView(cell: DayCell, onClick: () -> Unit) {
    val categoryColor = cell.colorHex?.let { hex ->
        runCatching { Color(hex.toColorInt()) }.getOrNull()
    } ?: cell.effective?.let {
        ShiftColors.forCategory(it.category)
    }
    val background = when {
        !cell.inCurrentMonth -> Color.Transparent
        cell.isToday -> MaterialTheme.colorScheme.primaryContainer
        cell.effective != null && cell.effective.isWorking && categoryColor != null ->
            categoryColor.copy(alpha = 0.30f)
        cell.effective?.category == ShiftCategory.OFF ->
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        cell.effective != null && cell.effective.category != ShiftCategory.DAY ->
            ShiftColors.forCategory(cell.effective.category).copy(alpha = 0.18f)
        cell.isWeekend -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        else -> Color.Transparent
    }
    // Для цветных ячеек смен контраст текста считаем по яркости
    // итогового фона (важно при динамических цветах в тёмной теме)
    val isColoredShift = cell.inCurrentMonth &&
        cell.effective?.isWorking == true && categoryColor != null
    val cellLuminance = if (isColoredShift) {
        background.compositeOver(MaterialTheme.colorScheme.surface).luminance()
    } else 0f
    val textColor = when {
        cell.isToday -> MaterialTheme.colorScheme.onPrimaryContainer
        !cell.inCurrentMonth -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
        isColoredShift -> if (cellLuminance > 0.45f) Color.Black else Color.White
        cell.isWeekend -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .border(
                width = if (cell.isToday) 1.5.dp else 0.dp,
                color = if (cell.isToday) MaterialTheme.colorScheme.primary
                else Color.Transparent,
                shape = RoundedCornerShape(8.dp)
            )
            .then(
                if (cell.inCurrentMonth) {
                    Modifier
                        .clickable(onClick = onClick)
                        .testTag("calendar_day_cell")
                } else Modifier
            )
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = cell.dayOfMonth.toString(),
                fontSize = 14.sp,
                fontWeight = if (cell.isToday) FontWeight.Bold else FontWeight.Normal,
                color = textColor
            )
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
