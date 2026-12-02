package com.smenaday.app.ui.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.theme.ShiftColors
import com.smenaday.app.ui.util.monthNameOblique
import com.smenaday.app.ui.util.monthTitle
import java.util.Locale

@Composable
fun StatsScreen(viewModel: StatsViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        // Переключатель месяца
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { viewModel.previousMonth() }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Предыдущий месяц")
            }
            Text(
                text = state.month?.let { monthTitle(it, LocalConfiguration.current.locales[0]) } ?: " ",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            IconButton(onClick = { viewModel.nextMonth() }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Следующий месяц")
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

            // Прогноз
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
