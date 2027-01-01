package com.smenaday.app.ui.feature.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ActiveSessionEntity
import com.smenaday.app.core.timer.SessionCalculator
import com.smenaday.app.core.util.DurationFormatter
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/** Период обновления счётчика отработанного времени. */
private const val ELAPSED_TICK_MS = 1_000L

/**
 * Управление таймером смены на карточке «Сегодня»:
 * «Старт» → «Пауза» / «Завершить» → «Продолжить» / «Завершить» + отработанное время.
 */
@Composable
internal fun ShiftTimerCard(
    session: ActiveSessionEntity?,
    canStart: Boolean,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (session == null) {
        // На дне без рабочей смены старт не предлагаем: нечего записывать в day_override
        if (canStart) {
            OutlinedButton(
                onClick = onStart,
                modifier = modifier.testTag("shift_timer_start")
            ) {
                Text(
                    text = stringResource(R.string.timer_start),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        return
    }
    val now by produceState(
        initialValue = System.currentTimeMillis(),
        key1 = session.startedAt,
        key2 = session.pausedAt
    ) {
        while (true) {
            value = System.currentTimeMillis()
            delay(ELAPSED_TICK_MS.milliseconds)
        }
    }
    val context = LocalContext.current
    val elapsedMs = SessionCalculator.elapsedMs(
        startedAt = session.startedAt,
        pausedAt = session.pausedAt,
        pausedTotalMs = session.pausedTotalMs,
        nowMs = now
    )
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ElapsedLine(
            elapsedText = DurationFormatter.formatShort(
                context, elapsedMs / SessionCalculator.MS_PER_MINUTE
            ),
            isPaused = session.pausedAt != null
        )
        TimerButtons(
            isPaused = session.pausedAt != null,
            onPause = onPause,
            onResume = onResume,
            onStop = onStop
        )
    }
}

@Composable
private fun ElapsedLine(elapsedText: String, isPaused: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.timer_elapsed_label, elapsedText),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (isPaused) {
            Text(
                text = stringResource(R.string.timer_paused),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TimerButtons(
    isPaused: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isPaused) {
            Button(
                onClick = onResume,
                modifier = Modifier
                    .weight(1f)
                    .testTag("shift_timer_resume")
            ) {
                Text(
                    text = stringResource(R.string.timer_resume),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            OutlinedButton(
                onClick = onPause,
                modifier = Modifier
                    .weight(1f)
                    .testTag("shift_timer_pause")
            ) {
                Text(
                    text = stringResource(R.string.timer_pause),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        FilledTonalButton(
            onClick = onStop,
            modifier = Modifier
                .weight(1f)
                .testTag("shift_timer_stop")
        ) {
            Text(
                text = stringResource(R.string.timer_stop),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
