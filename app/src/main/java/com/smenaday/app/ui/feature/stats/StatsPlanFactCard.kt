package com.smenaday.app.ui.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.domain.PlanFactCategory
import com.smenaday.app.core.domain.PlanFactStats
import com.smenaday.app.ui.theme.ShiftColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/** Блок статистики «План / Факт»: часы, рабочие дни, дельта и разбивка по категориям. */
@Composable
internal fun StatsPlanFactCard(
    planFact: PlanFactStats,
    modifier: Modifier = Modifier
) {
    val locale = LocalConfiguration.current.locales[0]
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.stats_plan_fact_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            PlanFactSummaryRow(
                planFact = planFact,
                locale = locale,
                modifier = Modifier.padding(top = 10.dp)
            )
            if (planFact.categories.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                planFact.categories.forEach { category ->
                    PlanFactCategoryRow(category = category, locale = locale)
                }
            }
        }
    }
}

@Composable
private fun PlanFactSummaryRow(
    planFact: PlanFactStats,
    locale: Locale,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PlanFactColumn(
            title = stringResource(R.string.stats_plan),
            hours = hoursText(planFact.planHours, locale),
            days = daysText(planFact.planDays.toString()),
            modifier = Modifier.weight(1f)
        )
        PlanFactColumn(
            title = stringResource(R.string.stats_fact),
            hours = hoursText(planFact.factHours, locale),
            days = daysText(planFact.factDays.toString()),
            modifier = Modifier.weight(1f)
        )
        PlanFactColumn(
            title = stringResource(R.string.stats_delta),
            hours = signedHoursText(planFact.deltaHours, locale),
            days = daysText(signedInt(planFact.deltaDays)),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PlanFactCategoryRow(category: PlanFactCategory, locale: Locale) {
    val planHours = hoursText(category.planHours, locale)
    val factHours = hoursText(category.factHours, locale)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(ShiftColors.forCategory(category.category))
        )
        Text(
            text = category.displayName.ifBlank { category.category.name },
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
        )
        Text(
            text = stringResource(
                R.string.stats_plan_fact_category_value,
                planHours,
                factHours
            ),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

@Composable
private fun PlanFactColumn(
    title: String,
    hours: String,
    days: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = hours,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = days,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun hoursText(hours: Double, locale: Locale): String =
    stringResource(R.string.stats_hours_format, formatCompactNumber(hours, locale))

@Composable
private fun signedHoursText(hours: Double, locale: Locale): String =
    stringResource(R.string.stats_hours_format, signedHours(hours, locale))

@Composable
private fun daysText(value: String): String =
    stringResource(R.string.stats_days_format, value)

private fun formatCompactNumber(value: Double, locale: Locale): String {
    val rounded = round(value * 10.0) / 10.0
    return if (rounded % 1.0 == 0.0) {
        rounded.toInt().toString()
    } else {
        String.format(locale, "%.1f", rounded)
    }
}

private fun signedHours(value: Double, locale: Locale): String {
    val rounded = round(value * 10.0) / 10.0
    if (rounded == 0.0) return "0"
    val number = formatCompactNumber(abs(rounded), locale)
    return (if (rounded > 0) "+" else "−") + number
}

private fun signedInt(value: Int): String = when {
    value > 0 -> "+$value"
    value < 0 -> "−${-value}"
    else -> "0"
}
