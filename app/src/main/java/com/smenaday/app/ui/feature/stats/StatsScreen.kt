package com.smenaday.app.ui.feature.stats

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.ui.util.monthNameOblique
import com.smenaday.app.ui.util.monthTitle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun StatsScreen(viewModel: StatsViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Экспорт годового отчёта в PDF
    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = viewModel.exportYearPdf(state.year)
                val ok = bytes != null && runCatching {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(bytes)
                    } != null
                }.getOrDefault(false)
                Toast.makeText(
                    context,
                    context.getString(
                        if (ok) R.string.export_success else R.string.export_failed
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Переключатель периода
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { viewModel.previousMonth() }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Предыдущий месяц")
            }
            Text(
                text = if (state.mode == StatsMode.YEAR) {
                    state.year.toString()
                } else {
                    state.month?.let { monthTitle(it, LocalConfiguration.current.locales[0]) } ?: " "
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            IconButton(onClick = { viewModel.nextMonth() }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Следующий месяц")
            }
        }

        // Режим Месяц/Год + кнопка PDF (только в режиме года)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(2.dp)
            ) {
                ChartModeButton(
                    label = stringResource(R.string.stats_mode_month),
                    selected = state.mode == StatsMode.MONTH
                ) { viewModel.setMode(StatsMode.MONTH) }
                ChartModeButton(
                    label = stringResource(R.string.stats_mode_year),
                    selected = state.mode == StatsMode.YEAR
                ) { viewModel.setMode(StatsMode.YEAR) }
            }
            if (state.mode == StatsMode.YEAR) {
                androidx.compose.material3.TextButton(
                    onClick = {
                        pdfLauncher.launch("smenaday_year_${state.year}.pdf")
                    },
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Text(stringResource(R.string.download_pdf))
                }
            }
        }

        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Загрузка...")
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Главная карточка: На руки / Грязными / НДФЛ
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.net_pay),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = formatMoney(state.netPay, state.currency),
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.gross_pay), style = MaterialTheme.typography.bodySmall)
                                Text(
                                    formatMoney(state.grossPay, state.currency),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.tax), style = MaterialTheme.typography.bodySmall)
                                Text(
                                    formatMoney(state.tax, state.currency),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // Сетка показателей
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(
                        title = stringResource(R.string.hours),
                        value = "${state.totalHours.toInt()}",
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        title = stringResource(R.string.night_hours),
                        value = "${state.nightHours.toInt()}",
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        title = stringResource(R.string.overtime),
                        value = "${state.overtimeHours.toInt()}",
                        highlight = state.overtimeHours > 0,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Разбивка по типам смен
            if (state.categories.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.by_shift_type),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(state.categories) { cat ->
                    CategoryRow(cat, state.currency)
                }
            }

            // Прогноз (только месячный режим)
            if (state.mode == StatsMode.MONTH) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Text(
                            text = stringResource(
                                R.string.forecast_text,
                                state.forecastMonth?.let {
                                    monthNameOblique(it, LocalConfiguration.current.locales[0])
                                } ?: "",
                                state.forecastHours.toInt(),
                                formatMoney(state.forecastNetPay, state.currency)
                            ),
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }

            // Гистограмма: смены/заработок за последние 6 месяцев
            if (state.monthlyShifts.isNotEmpty()) {
                item {
                    MonthlyShiftsChart(state.monthlyShifts, state.month)
                }
            }
        }
    }
}

/** Столбчатая диаграмма по месяцам: смены или заработок. */
@Composable
private fun MonthlyShiftsChart(
    bars: List<MonthBar>,
    selectedMonth: java.time.YearMonth?
) {
    val locale = LocalConfiguration.current.locales[0]
    var moneyMode by remember { mutableStateOf(false) }

    fun barValue(bar: MonthBar): Double =
        if (moneyMode) bar.netPay else bar.shifts.toDouble()

    fun barLabel(bar: MonthBar): String =
        if (moneyMode) compactMoney(bar.netPay, locale) else bar.shifts.toString()

    val maxValue = bars.maxOfOrNull { barValue(it) }?.coerceAtLeast(1.0) ?: 1.0
    // Автопрокрутка к последнему (текущему) месяцу при открытии
    val listState = rememberLazyListState()
    LaunchedEffect(bars.size) {
        if (bars.isNotEmpty()) {
            listState.animateScrollToItem(bars.lastIndex)
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(
                        if (moneyMode) R.string.earnings_by_month else R.string.shifts_by_month
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                // Компактный переключатель режима
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(2.dp)
                ) {
                    ChartModeButton(
                        label = stringResource(R.string.chart_mode_shifts),
                        selected = !moneyMode
                    ) {
                        moneyMode = false
                    }
                    ChartModeButton(
                        label = stringResource(R.string.chart_mode_money),
                        selected = moneyMode
                    ) {
                        moneyMode = true
                    }
                }
            }
            // Горизонтальная прокрутка: ровно 6 столбцов на экране + градиент-подсказка справа
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                val itemWidth = maxWidth / 6
                Box(modifier = Modifier.fillMaxWidth()) {
                    LazyRow(
                        state = listState,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(bars) { bar ->
                            val value = barValue(bar)
                            Column(
                                modifier = Modifier.width(itemWidth),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = barLabel(bar),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val barHeight = if (value > 0) {
                                    (value * 96 / maxValue).toInt().coerceAtLeast(8)
                                } else {
                                    4
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(barHeight.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            if (bar.month == selectedMonth) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                            }
                                        )
                                )
                                Text(
                                    text = bar.month.month
                                        .getDisplayName(TextStyle.SHORT, locale)
                                        .replace(".", ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                    // Лёгкая тень у правого края — подсказка, что график свайпается
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(28.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, MaterialTheme.colorScheme.surface)
                                )
                            )
                    )
                }
            }
        }
    }
}

/** Компактная кнопка переключателя режима графика. */
@Composable
private fun ChartModeButton(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** Компактная сумма для подписи над столбиком: "171 тыс." / "850". */
private fun compactMoney(value: Double, locale: Locale): String {
    return if (value >= 1000) {
        val suffix = if (locale.language == "ru") "тыс." else "k"
        "${(value / 1000).roundToInt()} $suffix"
    } else {
        value.toInt().toString()
    }
}

@Composable
private fun StatTile(
    title: String,
    value: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) {
                androidx.compose.ui.graphics.Color(0xFFFFE0B2)
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall)
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = if (highlight) {
                    androidx.compose.ui.graphics.Color(0xFFE65100)
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

@Composable
private fun CategoryRow(cat: CategoryStats, currency: String) {
    val color = ShiftColors.forCategory(cat.category)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .padding(end = 12.dp)
                .size(12.dp)
                .clip(CircleShape)
                .background(color)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(categoryLabel(cat.category), style = MaterialTheme.typography.bodyLarge)
            // categoryLabel — @Composable ниже
            Text(
                "${cat.shifts} ${stringResource(R.string.shifts_short)} ${cat.hours.toInt()} ${stringResource(R.string.hours_short)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            formatMoney(cat.pay, currency),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium
        )
    }
}

private fun formatMoney(value: Double, currency: String): String {
    val rounded = kotlin.math.round(value).toLong()
    val formatted = String.format(Locale.getDefault(), "%,d", rounded).replace(',', ' ')
    return "$formatted $currency"
}

@Composable
private fun categoryLabel(category: ShiftCategory): String = when (category) {
    ShiftCategory.DAY -> stringResource(R.string.cat_day)
    ShiftCategory.NIGHT -> stringResource(R.string.cat_night)
    ShiftCategory.PART_TIME -> stringResource(R.string.cat_part_time)
    ShiftCategory.OFF -> stringResource(R.string.cat_off)
    ShiftCategory.VACATION -> stringResource(R.string.cat_vacation)
    ShiftCategory.SICK -> stringResource(R.string.cat_sick)
    ShiftCategory.STUDY -> stringResource(R.string.cat_study)
    ShiftCategory.MATERNITY -> stringResource(R.string.cat_maternity)
    ShiftCategory.TIME_OFF -> stringResource(R.string.cat_time_off)
}
