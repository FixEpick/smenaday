package com.smenaday.app.ui.feature.calendar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.smenaday.app.R
import com.smenaday.app.core.datastore.CalendarViewMode
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.DayPlan
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.domain.ShiftCalculator
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.ui.util.categoryLabel
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

// Диапазон свайпа по неделям: примерно -3 года / +2 года от текущей недели.
private const val WEEKS_PAST = 160
private const val WEEKS_FUTURE = 96
private const val WEEKS_COUNT = WEEKS_PAST + WEEKS_FUTURE + 1

private const val DAYS_IN_WEEK = 7L
private const val WEEK_SELECTION_TINT_ALPHA = 0.12f
private const val WEEK_ROW_BG_ALPHA = 0.55f
private const val SLOT_BAR_HEIGHT_DP = 34
private const val WEEK_DAY_CELL_WIDTH_DP = 52

/** Понедельник недели, в которую входит [date]. */
internal fun weekStartOf(date: LocalDate): LocalDate =
    date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** День недели для ленты: план дня + данные для переиспользуемой DayCellView. */
internal data class WeekDay(
    val date: LocalDate,
    val plan: DayPlan,
    val colorHex: String?,
    val hasNotes: Boolean,
    val hasReminders: Boolean,
    val isToday: Boolean
)

/**
 * Семь дней с понедельника [weekStart]: план каждого дня считается тем же
 * [ShiftCalculator.getDayPlan], что и в месячной сетке.
 */
internal fun buildWeekDays(
    cache: CalendarCache,
    weekStart: LocalDate,
    today: LocalDate
): List<WeekDay> = (0 until DAYS_IN_WEEK.toInt()).map { offset ->
    val date = weekStart.plusDays(offset.toLong())
    val plan = ShiftCalculator.getDayPlan(
        profileId = cache.profile.id,
        date = date,
        pattern = cache.pattern,
        overrides = cache.overrides,
        shiftTypes = cache.shiftTypes
    )
    val primary = plan.primary
    WeekDay(
        date = date,
        plan = plan,
        colorHex = primary?.shiftTypeId?.let { id ->
            cache.shiftTypes.firstOrNull { it.id == id }?.color
        },
        hasNotes = !cache.notes[date].isNullOrEmpty(),
        hasReminders = date in cache.reminderDates,
        isToday = date == today
    )
}

/** Переключатель «Месяц | Неделя» в шапке календаря. */
@Composable
internal fun CalendarViewSwitcher(
    selected: CalendarViewMode,
    onSelect: (CalendarViewMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val modes = listOf(
        CalendarViewMode.MONTH to R.string.calendar_view_month,
        CalendarViewMode.WEEK to R.string.calendar_view_week
    )
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        modes.forEachIndexed { index, (mode, labelRes) ->
            SegmentedButton(
                selected = selected == mode,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                icon = {},
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(labelRes),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Недельный вид: лента пн–вс со слотами дня. Свайп и стрелки перелистывают
 * недели, тап открывает существующий DayBottomSheet, long-press включает
 * общий режим мультивыбора.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WeekCalendarContent(
    cache: CalendarCache,
    viewModel: CalendarViewModel,
    today: LocalDate,
    selectedDates: Set<LocalDate>,
    currentWeekStart: LocalDate,
    modifier: Modifier = Modifier
) {
    val baseWeek = remember(today) { weekStartOf(today) }
    val initialPage = remember(baseWeek) {
        pageForWeek(baseWeek, weekStartOf(currentWeekStart))
    }
    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { WEEKS_COUNT }
    )
    val coroutineScope = rememberCoroutineScope()
    val visibleWeekStart by remember(baseWeek, pagerState) {
        derivedStateOf { weekForPage(baseWeek, pagerState.currentPage) }
    }

    // Внешний запрос недели («Сегодня», deep link) перелистывает пейджер
    LaunchedEffect(currentWeekStart, baseWeek) {
        val target = pageForWeek(baseWeek, weekStartOf(currentWeekStart))
        if (target != pagerState.currentPage) pagerState.animateScrollToPage(target)
    }

    // Свайп/стрелки сообщают ViewModel текущую неделю,
    // чтобы «Сегодня» могла вернуть пользователя к текущей неделе
    LaunchedEffect(pagerState, baseWeek) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            viewModel.setCurrentWeek(weekForPage(baseWeek, page))
        }
    }

    Column(modifier = modifier) {
        WeekNavigationBar(
            weekStart = visibleWeekStart,
            onPrev = {
                coroutineScope.launch {
                    pagerState.animateScrollToPage(
                        (pagerState.currentPage - 1).coerceAtLeast(0)
                    )
                }
            },
            onNext = {
                coroutineScope.launch {
                    pagerState.animateScrollToPage(
                        (pagerState.currentPage + 1).coerceAtMost(WEEKS_COUNT - 1)
                    )
                }
            }
        )
        WeekPager(
            cache = cache,
            viewModel = viewModel,
            today = today,
            selectedDates = selectedDates,
            baseWeek = baseWeek,
            pagerState = pagerState
        )
    }
}

/** Горизонтальный пейджер недель: один экран = одна неделя пн–вс. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeekPager(
    cache: CalendarCache,
    viewModel: CalendarViewModel,
    today: LocalDate,
    selectedDates: Set<LocalDate>,
    baseWeek: LocalDate,
    pagerState: PagerState
) {
    val haptic = LocalHapticFeedback.current
    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize()
    ) { page ->
        val week = weekForPage(baseWeek, page)
        val days = remember(cache, week, today) {
            buildWeekDays(cache, week, today)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            days.forEach { day ->
                WeekDayRow(
                    day = day,
                    shiftTypes = cache.shiftTypes,
                    selected = day.date in selectedDates,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onDayClick(day.date)
                    },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.onDayLongClick(day.date)
                    }
                )
            }
        }
    }
}

/** Заголовок недели со стрелками влево/вправо. */
@Composable
private fun WeekNavigationBar(
    weekStart: LocalDate,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    val end = weekStart.plusDays(DAYS_IN_WEEK - 1)
    val range = stringResource(
        R.string.week_range,
        weekStart.format(DateTimeFormatter.ofPattern("d MMM", locale)),
        end.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onPrev) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.week_prev)
            )
        }
        Text(
            text = range,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onNext) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.week_next)
            )
        }
    }
}

/** Один день недели: переиспользуемая ячейка дня + список слотов. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeekDayRow(
    day: WeekDay,
    shiftTypes: List<ShiftType>,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val rowColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = WEEK_SELECTION_TINT_ALPHA)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = WEEK_ROW_BG_ALPHA)
    }
    val cell = DayCell(
        date = day.date,
        dayOfMonth = day.date.dayOfMonth,
        effective = day.plan.primary,
        isToday = day.isToday,
        isWeekend = day.date.dayOfWeek.value >= 6,
        inCurrentMonth = true,
        hasNotes = day.hasNotes,
        hasReminders = day.hasReminders,
        colorHex = day.colorHex,
        slotCount = day.plan.workingSlotCount
    )
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        color = rowColor,
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DayCellView(
                cell = cell,
                selected = selected,
                modifier = Modifier.width(WEEK_DAY_CELL_WIDTH_DP.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                day.plan.entries.forEachIndexed { index, slot ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }
                    WeekSlotLine(slot = slot, shiftTypes = shiftTypes)
                }
            }
        }
    }
}

/** Строка слота: цветная полоска, тип/название и время. */
@Composable
private fun WeekSlotLine(
    slot: EffectiveDay,
    shiftTypes: List<ShiftType>
) {
    val type = slot.shiftTypeId?.let { id -> shiftTypes.firstOrNull { it.id == id } }
    val categoryText = categoryLabel(slot.category)
    val customTitle = type?.displayName?.takeIf { it.isNotBlank() }
    val title = customTitle ?: categoryText
    val meta: String? = if (slot.isWorking) {
        val start = slot.startTime?.let(DateTimeConverters::formatTime)
        val end = slot.endTime?.let(DateTimeConverters::formatTime)
        if (start != null && end != null) {
            stringResource(R.string.time_range_compact, start, end)
        } else {
            categoryText
        }
    } else {
        customTitle?.let { categoryText }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(SLOT_BAR_HEIGHT_DP.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(slotColor(type, slot.category))
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (meta != null) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun slotColor(type: ShiftType?, category: ShiftCategory): Color =
    type?.color?.let { hex ->
        runCatching { Color(hex.toColorInt()) }.getOrNull()
    } ?: ShiftColors.forCategory(category)

private fun pageForWeek(baseWeek: LocalDate, targetWeek: LocalDate): Int {
    val offset = ChronoUnit.WEEKS.between(baseWeek, targetWeek).toInt()
    return (WEEKS_PAST + offset).coerceIn(0, WEEKS_COUNT - 1)
}

private fun weekForPage(baseWeek: LocalDate, page: Int): LocalDate =
    baseWeek.plusWeeks((page - WEEKS_PAST).toLong())
