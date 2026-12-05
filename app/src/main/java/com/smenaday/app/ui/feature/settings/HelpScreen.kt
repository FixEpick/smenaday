package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smenaday.app.R

/** Экран «Помощь и инструкции»: карточки с ответами на частые вопросы. */
@Composable
fun HelpContent() {
    // Родительский контейнер настроек уже скроллится.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HelpCard(R.string.help_widget_q, R.string.help_widget_a)
        HelpCard(R.string.help_transfer_q, R.string.help_transfer_a)
        HelpCard(R.string.help_alarm_q, R.string.help_alarm_a)
        HelpCard(R.string.help_ics_q, R.string.help_ics_a)
        HelpCard(R.string.help_backup_q, R.string.help_backup_a)
        HelpCard(R.string.help_salary_q, R.string.help_salary_a)
        HelpCard(R.string.help_day_q, R.string.help_day_a)
        HelpCard(R.string.help_family_q, R.string.help_family_a)
    }
}

@Composable
private fun HelpCard(questionRes: Int, answerRes: Int) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = stringResource(questionRes),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(answerRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
