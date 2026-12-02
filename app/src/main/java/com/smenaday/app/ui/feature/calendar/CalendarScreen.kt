package com.smenaday.app.ui.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smenaday.app.R
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.ui.util.categoryLabel
import com.smenaday.app.ui.util.monthTitle
import kotlinx.coroutines.launch
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.feature.calendar.components.DayBottomSheet
import com.smenaday.app.ui.theme.ShiftColors
import java.time.DayOfWeek
import java.time.YearMonth
import java.util.Locale

private const val PAGER_CENTER = 1200
private const val PAGER_COUNT = 2400

@Composable
fun CalendarScreen(viewModel: CalendarViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val cache by viewModel.cache.collectAsState()
    val sheetState by viewModel.daySheetState.collectAsState()

    val baseMonth = remember { YearMonth.now() }
    val pagerState = rememberPagerState(initialPage = PAGER_CENTER) { PAGER_COUNT }

    val currentPage by androidx.compose.runtime.remember {
        androidx.compose.runtime.derivedStateOf { pagerState.currentPage }
    }
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(currentPage) {
        viewModel.setCurrentMonth(baseMonth.plusMonths((currentPage - PAGER_CENTER).toLong()))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Заголовок месяца + кнопка "Сегодня"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = uiState.month?.let { monthTitle(it, LocalConfiguration.current.locales[0]) } ?: " ",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                viewModel.selectToday()
                coroutineScope.launch { pagerState.animateScrollToPage(PAGER_CENTER) }
            }) {
                Text(stringResource(R.string.today))
            }
        }

        // Карточка "Сегодня / Далее"
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = shiftLine(stringResource(R.string.today_prefix), uiState.currentShift),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = shiftLine(stringResource(R.string.next_prefix), uiState.nextShift),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Дни недели
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            listOf(
                R.string.wd_mon, R.string.wd_tue, R.string.wd_wed, R.string.wd_thu,
                R.string.wd_fri, R.string.wd_sat, R.string.wd_sun
            ).forEach { d ->
                Text(
                    text = stringResource(d),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (uiState.isLoading || cache == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.loading))
            }
        } else {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                val yearMonth = baseMonth.plusMonths((page - PAGER_CENTER).toLong())
                val cells = remember(cache, yearMonth) {
                    viewModel.buildMonthDays(yearMonth, cache!!)
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(7),
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(cells) { cell ->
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

    // Bottom Sheet редактирования дня
    sheetState?.let { state ->
        DayBottomSheet(
            state = state,
            shiftTypes = cache?.shiftTypes.orEmpty(),
            viewModel = viewModel,
            onDismiss = { viewModel.onSheetDismiss() }
        )
    }
}

@Composable
private fun shiftLine(prefix: String, eff: EffectiveDay?): String {
    if (eff == null || !eff.isWorking) {
        return "$prefix: ${stringResource(R.string.no_shift)}"
    }
    val start = eff.startTime?.let(DateTimeConverters::formatTime) ?: "--:--"
    val end = eff.endTime?.let(DateTimeConverters::formatTime) ?: "--:--"
    return stringResource(R.string.shift_time_range, prefix, categoryLabel(eff.category), "$start - $end")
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
        categoryColor != null && cell.effective?.isWorking == true ->
            categoryColor.copy(alpha = 0.30f)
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
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(background)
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
            // Точка категории смены
            if (cell.inCurrentMonth && cell.effective != null) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(
                            if (cell.effective.isWorking) {
                                categoryColor ?: ShiftColors.forCategory(cell.effective.category)
                            } else {
                                (categoryColor ?: ShiftColors.forCategory(cell.effective.category))
                                    .copy(alpha = 0.6f)
                            }
                        )
                )
            }
        }
        // Точка заметки (правый верхний угол)
        if (cell.inCurrentMonth && cell.hasNotes) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .height(6.dp)
                    .width(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiary)
            )
        }
    }
}
