package com.smenaday.app.ui.feature.stats

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smenaday.app.R
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import com.smenaday.app.core.export.PdfSharer
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.core.domain.StatsPeriodType
import com.smenaday.app.ui.util.dateRangeTitle
import com.smenaday.app.ui.util.formatMoney
import com.smenaday.app.ui.util.monthNameOblique
import com.smenaday.app.ui.util.monthTitle
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun StatsScreen(viewModel: StatsViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strExportSuccess = stringResource(R.string.export_success)
    val strExportFailed = stringResource(R.string.export_failed)
    var pdfExporting by remember { mutableStateOf(false) }
    // Подсказка по плиткам «Ночные»/«Переработка»
    var infoTile by remember { mutableStateOf<String?>(null) }
    var pickerTarget by remember { mutableStateOf<CustomBound?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    val canExportPdf = state.periodType == StatsPeriodType.MONTH ||
        state.periodType == StatsPeriodType.YEAR
    val pdfFileName = if (state.periodType == StatsPeriodType.YEAR) {
        "smenaday_year_${state.year}.pdf"
    } else {
        val m = state.month
        "smenaday_${m?.year}_${m?.monthValue?.toString()?.padStart(2, '0')}.pdf"
    }
    val periodTitle = when (state.periodType) {
        StatsPeriodType.YEAR -> state.year.toString()
        StatsPeriodType.MONTH -> state.month?.let { monthTitle(it, locale) } ?: " "
        else -> {
            val from = state.periodStart
            val to = state.periodEndInclusive
            if (from != null && to != null) dateRangeTitle(from, to, locale) else " "
        }
    }

    // Экспорт PDF: год — отчёт по месяцам, месяц — календарь месяца
    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = when (state.periodType) {
                    StatsPeriodType.YEAR -> viewModel.exportYearPdf(state.year)
                    StatsPeriodType.MONTH -> state.month?.let { viewModel.exportMonthPdf(it) }
                    else -> null
                }
                val ok = bytes != null && runCatching {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(bytes)
                    } != null
                }.getOrDefault(false)
                Toast.makeText(
                    context,
                    if (ok) strExportSuccess else strExportFailed,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Переключатель периода
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { viewModel.previousPeriod() }) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.stats_period_prev)
                )
            }
            Text(
                text = periodTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 12.sp,
                    maxFontSize = 22.sp,
                    stepSize = 1.sp
                ),
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            IconButton(onClick = { viewModel.nextPeriod() }) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(R.string.stats_period_next)
                )
            }
        }

        // Выбор типа периода: неделя, 1–15, 16–конец, месяц, год, свой диапазон
        StatsPeriodTypeSelector(
            selected = state.periodType,
            onSelect = viewModel::setPeriodType,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        if (state.periodType == StatsPeriodType.CUSTOM) {
            StatsCustomRangeRow(
                from = state.customFrom,
                to = state.customTo,
                onPickFrom = { pickerTarget = CustomBound.FROM },
                onPickTo = { pickerTarget = CustomBound.TO },
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // PDF доступен только для существующих экспортёров: месяц и год
        if (canExportPdf) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Быстрый шаринг: сгенерировать PDF и открыть меню «Поделиться»
                IconButton(
                    onClick = {
                        scope.launch {
                            pdfExporting = true
                            val bytes = when (state.periodType) {
                                StatsPeriodType.YEAR -> viewModel.exportYearPdf(state.year)
                                StatsPeriodType.MONTH ->
                                    state.month?.let { viewModel.exportMonthPdf(it) }
                                else -> null
                            }
                            pdfExporting = false
                            if (bytes != null) {
                                PdfSharer.share(context, bytes, pdfFileName)
                            }
                        }
                    },
                    enabled = !pdfExporting
                ) {
                    Icon(
                        Icons.Default.Share,
                        contentDescription = stringResource(R.string.share_pdf)
                    )
                }
                TextButton(
                    onClick = { pdfLauncher.launch(pdfFileName) },
                    enabled = !pdfExporting
                ) {
                    Text(
                        if (pdfExporting) stringResource(R.string.pdf_generating)
                        else stringResource(R.string.download_pdf),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.loading))
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Главная карточка: На руки / До вычета / НДФЛ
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
                            style = MaterialTheme.typography.headlineMedium,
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
                                Text(
                                    stringResource(R.string.tax) + " (${formatTaxPercent(state.taxPercent)}%)",
                                    style = MaterialTheme.typography.bodySmall
                                )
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

            // Сетка показателей: одинаковая высота плиток, даже если подпись
            // перенеслась в две строки при крупном шрифте
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(
                        title = stringResource(R.string.hours),
                        value = stringResource(R.string.hours_value, state.totalHours.toInt()),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    StatTile(
                        title = stringResource(R.string.night_hours),
                        value = stringResource(R.string.hours_value, state.nightHours.toInt()),
                        onClick = { infoTile = "night" },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    StatTile(
                        title = stringResource(R.string.overtime),
                        value = stringResource(R.string.hours_value, state.overtimeHours.toInt()),
                        highlight = state.overtimeHours > 0,
                        onClick = { infoTile = "overtime" },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }

            // План / факт: часы, рабочие дни, дельта и краткая разбивка по категориям
            item {
                StatsPlanFactCard(planFact = state.planFact)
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

            // Прогноз (только период «Месяц»)
            if (state.periodType == StatsPeriodType.MONTH) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = stringResource(R.string.forecast_prefix) + " " +
                                    (state.forecastMonth?.let {
                                        monthNameOblique(it, LocalConfiguration.current.locales[0])
                                    } ?: "") + ":",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "~ ${state.forecastHours.toInt()} ${stringResource(R.string.hours_short)}, ~ ${formatMoney(state.forecastNetPay, state.currency)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            // Гистограмма: смены/заработок за последние 6 месяцев
            if (state.monthlyShifts.isNotEmpty()) {
                item {
                    MonthlyShiftsChart(
                        bars = state.monthlyShifts,
                        selectedMonth = state.month,
                        onSelectMonth = viewModel::selectMonth
                    )
                }
            }
        }
    }

    // Подсказки по плиткам «Ночные» и «Переработка»
    infoTile?.let { tile ->
        AlertDialog(
            onDismissRequest = { infoTile = null },
            title = {
                Text(
                    stringResource(
                        if (tile == "night") R.string.night_hours else R.string.overtime
                    )
                )
            },
            text = {
                Text(
                    stringResource(
                        if (tile == "night") R.string.night_hours_hint
                        else R.string.overtime_hint
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { infoTile = null }) {
                    Text(stringResource(R.string.done))
                }
            }
        )
    }

    // Выбор границ произвольного периода
    pickerTarget?.let { target ->
        val initial = when (target) {
            CustomBound.FROM -> state.customFrom ?: state.periodStart ?: LocalDate.now()
            CustomBound.TO -> state.customTo ?: state.periodEndInclusive ?: LocalDate.now()
        }
        StatsDatePickerDialog(
            initial = initial,
            onPicked = { picked ->
                when (target) {
                    CustomBound.FROM -> viewModel.setCustomRange(
                        picked,
                        state.customTo ?: picked
                    )
                    CustomBound.TO -> viewModel.setCustomRange(
                        state.customFrom ?: picked,
                        picked
                    )
                }
            },
            onDismiss = { pickerTarget = null }
        )
    }
}

/** Какая граница произвольного периода выбирается в календаре. */
private enum class CustomBound { FROM, TO }

/** Столбчатая диаграмма по месяцам: смены или заработок. */
@Composable
private fun MonthlyShiftsChart(
    bars: List<MonthBar>,
    selectedMonth: java.time.YearMonth?,
    onSelectMonth: (java.time.YearMonth) -> Unit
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

    val cardColors = CardDefaults.cardColors()
    Card(modifier = Modifier.fillMaxWidth(), colors = cardColors) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(
                        if (moneyMode) R.string.earnings_by_month else R.string.shifts_by_month
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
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
                val spacing = 6.dp
                // Ровно 6 столбцов на экране; крайние выровнены по краям карточки
                val itemWidth = (maxWidth - spacing * 5) / 6
                Box(modifier = Modifier.fillMaxWidth()) {
                    LazyRow(
                        state = listState,
                        horizontalArrangement = Arrangement.spacedBy(spacing)
                    ) {
                        items(bars) { bar ->
                            val value = barValue(bar)
                            Column(
                                modifier = Modifier
                                    .width(itemWidth)
                                    // Клик по столбцу — переключить статистику на этот месяц
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSelectMonth(bar.month) }
                                    .padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    // Для нулевых месяцев подпись не рисуем —
                                    // иначе «0» наезжает на соседние столбики
                                    text = if (value > 0) barLabel(bar) else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    // Узкий столбец (6 на экран): при крупном шрифте
                                    // сумма уменьшается, а не обрезается
                                    autoSize = TextAutoSize.StepBased(
                                        minFontSize = 7.sp,
                                        maxFontSize = 11.sp,
                                        stepSize = 1.sp
                                    )
                                )
                                val targetHeight = if (value > 0) {
                                    (value * 96 / maxValue).toInt().coerceAtLeast(8)
                                } else {
                                    3
                                }
                                val barHeight by animateIntAsState(
                                    targetValue = targetHeight,
                                    animationSpec = tween(durationMillis = 400),
                                    label = "barHeight"
                                )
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
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                    // Лёгкая тень у правого края — подсказка, что график свайпается
                    // (только пока есть что скроллить вправо)
                    val canScrollForward by remember {
                        derivedStateOf { listState.canScrollForward }
                    }
                    if (canScrollForward) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(24.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color.Transparent, cardColors.containerColor)
                                    )
                                )
                        )
                    }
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
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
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
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    Card(
        modifier = modifier.then(
            if (onClick != null) Modifier.clickable { onClick() } else Modifier
        ),
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlight) MaterialTheme.colorScheme.onTertiaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (highlight) {
                    MaterialTheme.colorScheme.onTertiaryContainer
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
            Text(
                cat.displayName.ifBlank { categoryLabel(cat.category) },
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                rateLabel(cat, currency),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = pluralStringResource(
                    R.plurals.shifts_count,
                    cat.shifts,
                    cat.shifts
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            formatMoney(cat.pay, currency),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

/** Подпись ставки под названием смены: «1 000 ₽/смена», «150 ₽/ч», «Оклад», «Без оплаты». */
@Composable
private fun rateLabel(cat: CategoryStats, currency: String): String {
    // Динамическая цена за смену в режиме фиксированного оклада
    cat.payPerShift?.let {
        return stringResource(R.string.rate_per_shift, formatMoney(it, currency))
    }
    val amount = cat.payAmount
    return when (cat.payMethod) {
        PayMethod.HOURLY ->
            if (amount != null) stringResource(R.string.rate_per_hour, formatMoney(amount, currency))
            else stringResource(R.string.no_pay)
        PayMethod.FIXED_PER_SHIFT ->
            if (amount != null) stringResource(R.string.rate_per_shift, formatMoney(amount, currency))
            else stringResource(R.string.no_pay)
        PayMethod.SALARY -> stringResource(R.string.rate_salary)
        PayMethod.NONE, null -> stringResource(R.string.no_pay)
    }
}

/** Процент налога без лишних нулей: 13.0 → "13", 13.5 → "13.5". */
private fun formatTaxPercent(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString()
    else String.format(Locale.getDefault(), "%.1f", value)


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
