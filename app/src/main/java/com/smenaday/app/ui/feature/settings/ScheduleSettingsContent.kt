package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.components.CycleBuilder
import com.smenaday.app.ui.components.CycleStartPicker
import com.smenaday.app.ui.components.ScheduleStartSection
import com.smenaday.app.ui.feature.onboarding.SchedulePreset

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScheduleContent(
    cycleDays: List<ShiftCategory>,
    startIndex: Int,
    startDateUtc: Long,
    onSave: (List<ShiftCategory>, Int, Long) -> Unit
) {
    var days by remember(cycleDays) { mutableStateOf(cycleDays) }
    // «Свой цикл» выбран, если текущий цикл не совпадает ни с одним шаблоном
    var isCustom by remember(cycleDays) {
        mutableStateOf(
            cycleDays.isNotEmpty() && SchedulePreset.entries.none { preset ->
                preset != SchedulePreset.CUSTOM && preset.cycle == cycleDays
            }
        )
    }
    var startIdx by remember(startIndex, cycleDays) {
        mutableStateOf(startIndex.coerceIn(0, cycleDays.size.coerceAtLeast(1) - 1))
    }
    var scheduleStart by remember(startDateUtc) { mutableStateOf(startDateUtc) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // --- Карточка 1: шаблон и цикл ---
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.section_choose_template),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                SchedulePreset.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { preset ->
                            val selected = if (preset == SchedulePreset.CUSTOM) {
                                isCustom
                            } else {
                                !isCustom && days == preset.cycle
                            }
                            SchedulePresetCard(
                                preset = preset,
                                selected = selected,
                                onClick = {
                                    if (preset == SchedulePreset.CUSTOM) {
                                        isCustom = true
                                    } else {
                                        days = preset.cycle
                                        isCustom = false
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (row.size == 1) Box(modifier = Modifier.weight(1f))
                    }
                }

                HorizontalDivider()

                Text(
                    text = stringResource(R.string.section_cycle_setup),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                CycleBuilder(
                    days = days,
                    onDaysChange = {
                        days = it
                        isCustom = true
                    },
                    enabled = isCustom
                )
                if (!isCustom) {
                    Text(
                        text = stringResource(R.string.custom_cycle_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // --- Карточка 2: с какой даты начать график ---
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.section_schedule_start),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                ScheduleStartSection(
                    currentStartDateUtc = scheduleStart,
                    onChange = { scheduleStart = it }
                )
            }
        }

        // --- Карточка 3: какой сегодня день цикла ---
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.section_today_day),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                CycleStartPicker(
                    cycle = days,
                    selectedIndex = startIdx,
                    onSelect = { startIdx = it },
                    showLabel = false
                )
            }
        }

        Text(
            text = stringResource(R.string.overrides_kept_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        // --- Сохранение ---
        Button(
            onClick = { onSave(days, startIdx.coerceIn(0, days.size - 1), scheduleStart) },
            enabled = days.isNotEmpty(),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.save))
        }
    }
}

/** Компактная карточка шаблона цикла в едином стиле с онбордингом. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SchedulePresetCard(
    preset: SchedulePreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            contentColor = if (selected) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        ),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = presetLabel(preset),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun presetLabel(preset: SchedulePreset): String = when (preset) {
    SchedulePreset.ONE_ON_THREE_OFF -> stringResource(R.string.preset_1_3)
    SchedulePreset.TWO_ON_TWO_OFF -> stringResource(R.string.preset_2_2)
    SchedulePreset.THREE_ON_THREE_OFF -> stringResource(R.string.preset_3_3)
    SchedulePreset.DAY_NIGHT_TWO_OFF -> stringResource(R.string.preset_day_night)
    SchedulePreset.FIVE_ON_TWO_OFF -> stringResource(R.string.preset_5_2)
    SchedulePreset.CUSTOM -> stringResource(R.string.preset_custom)
}
