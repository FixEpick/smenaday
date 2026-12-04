package com.smenaday.app.ui.feature.calendar

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smenaday.app.R
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.feature.calendar.components.DayBottomSheet
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.ui.util.categoryLabel
import com.smenaday.app.ui.util.monthTitle
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Лимиты скролла: 36 месяцев назад, 18 вперёд. */
private const val MONTHS_PAST = 36
private const val MONTHS_FUTURE = 18
private const val MONTH_COUNT = MONTHS_PAST + MONTHS_FUTURE + 1
private const val CURRENT_INDEX = MONTHS_PAST

/** Индекс sticky-заголовка текущего месяца (пара «заголовок + сетка» на месяц). */
private const val CURRENT_HEADER_INDEX = CURRENT_INDEX * 2

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarScreen(viewModel: CalendarViewModel, openDate: LocalDate? = null) {
    val uiState by viewModel.uiState.collectAsState()
    val cache by viewModel.cache.collectAsState()
    val sheetState by viewModel.daySheetState.collectAsState()
    val openDateRequest by viewModel.openDateRequest.collectAsState()

    val baseMonth = remember { YearMonth.now() }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    var initialScrollDone by remember { mutableStateOf(false) }

    // Системный диалог сохранения PDF
    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val month = uiState.month ?: YearMonth.now()
                val bytes = viewModel.exportMonthPdf(month)
                if (bytes != null) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                }
            }
        }
    }

    // Первичный скролл: восстановить сохранённую позицию или текущий месяц
    LaunchedEffect(cache) {
        if (cache != null && !initialScrollDone) {
            initialScrollDone = true
            val saved = viewModel.savedScrollPosition
            if (saved != null) {
                listState.scrollToItem(saved.first, saved.second)
            } else {
                listState.scrollToItem(CURRENT_HEADER_INDEX)
            }
        }
    }

    // Deep link из виджета: передаём дату во ViewModel (один раз на композицию)
    LaunchedEffect(openDate) {
        openDate?.let { viewModel.requestOpenDate(it) }
    }

    // Обработка запроса: скролл к месяцу + открытие BottomSheet
    LaunchedEffect(openDateRequest, cache) {
        val date = openDateRequest
        if (date != null && cache != null) {
            val targetMonth = YearMonth.from(date)
            val monthIndex = MONTHS_PAST +
                (targetMonth.year - baseMonth.year) * 12 +
                (targetMonth.monthValue - baseMonth.monthValue)
            val clamped = monthIndex.coerceIn(0, MONTH_COUNT - 1)
            listState.scrollToItem(clamped * 2)
            viewModel.setCurrentMonth(targetMonth)
            viewModel.onDayClick(date)
            viewModel.consumeOpenDateRequest()
        }
    }

    // Сохранение позиции при уходе с экрана (переход в Статистику/Настройки)
    DisposableEffect(Unit) {
        onDispose {
            viewModel.saveScrollPosition(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Заголовок месяца + кнопка "Сегодня"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = uiState.month?.let {
                    monthTitle(it, LocalConfiguration.current.locales[0]) +
                        if (it == YearMonth.now()) {
                            " · " + LocalDate.now().format(
                                DateTimeFormatter.ofPattern("d MMM", LocalConfiguration.current.locales[0])
                            )
                        } else ""
                } ?: "",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                viewModel.selectToday()
                coroutineScope.launch { listState.animateScrollToItem(CURRENT_HEADER_INDEX) }
            }) {
                Text(stringResource(R.string.today))
            }
            IconButton(onClick = {
                val month = uiState.month ?: YearMonth.now()
                pdfLauncher.launch("smenaday-$month.pdf")
            }) {
                Icon(
                    imageVector = Icons.Filled.DateRange,
                    contentDescription = stringResource(R.string.export_pdf)
                )
            }
        }

        // Текущая и следующая смена
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ShiftInfo(
                    label = stringResource(R.string.today_prefix),
                    shift = uiState.currentShift
                )
                ShiftInfo(
                    label = stringResource(R.string.next_prefix),
                    shift = uiState.nextShift
                )
            }
        }

        if (uiState.isLoading || cache == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.loading))
            }
        } else {
            // Вертикальный список месяцев: -36 … +18 от текущего
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize()
            ) {
                repeat(MONTH_COUNT) { index ->
                    val yearMonth = baseMonth.plusMonths((index - MONTHS_PAST).toLong())
                    // Стабильный ключ: год * 12 + месяц (не зависит от позиции в списке)
                    val monthKey = yearMonth.year * 12 + yearMonth.monthValue
                    stickyHeader(key = "month_header_$monthKey") {
                        MonthHeader(yearMonth)
                    }
                    item(key = "month_grid_$monthKey") {
                        MonthGrid(
                            yearMonth = yearMonth,
                            cache = cache!!,
                            viewModel = viewModel
                        )
                    }
                }
            }
        }
    }

    // Bottom Sheet для выбранного дня
    sheetState?.let { state ->
        cache?.let { c ->
            DayBottomSheet(
                state = state,
                shiftTypes = c.shiftTypes,
                viewModel = viewModel,
                onDismiss = { viewModel.onSheetDismiss() }
            )
        }
    }
}

/** Закреплённый заголовок месяца при скролле. */
@Composable
private fun MonthHeader(yearMonth: YearMonth) {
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
private fun MonthGrid(
    yearMonth: YearMonth,
    cache: CalendarCache,
    viewModel: CalendarViewModel
) {
    val cells = remember(cache, yearMonth) {
        viewModel.buildMonthDaysCached(yearMonth, cache)
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        WeekdayHeader()
        cells.chunked(7).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.forEach { cell ->
                    Box(modifier = Modifier.weight(1f)) {
                        DayCellView(
                            cell = cell,
                            onClick = {
                                if (cell.inCurrentMonth) viewModel.onDayClick(cell.date)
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
private fun ShiftInfo(label: String, shift: EffectiveDay?) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = shiftValue(shift),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/** "День - 11:05 - 20:00" или "Нет смены" — без дублирования label. */
@Composable
private fun shiftValue(eff: EffectiveDay?): String {
    if (eff == null || !eff.isWorking) {
        return stringResource(R.string.no_shift)
    }
    val start = eff.startTime?.let(DateTimeConverters::formatTime) ?: "--:--"
    val end = eff.endTime?.let(DateTimeConverters::formatTime) ?: "--:--"
    return "${categoryLabel(eff.category)} - $start - $end"
}

@Composable
private fun DayCellView(cell: DayCell, onClick: () -> Unit) {
    val categoryColor = cell.colorHex?.let { hex ->
        runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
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
    val textColor = when {
        cell.isToday -> MaterialTheme.colorScheme.onPrimaryContainer
        !cell.inCurrentMonth -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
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
                if (cell.inCurrentMonth) Modifier.clickable(onClick = onClick)
                else Modifier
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
