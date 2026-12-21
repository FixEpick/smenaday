package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.datastore.AppLanguage
import com.smenaday.app.core.datastore.ThemeMode

// Единые размеры строк и отступов настроек, чтобы все разделы выглядели одинаково.
// Высоты подобраны так, чтобы блоки были компактнее, но touch-target оставался ≥ 40 dp.
private val ROW_MIN_HEIGHT = 40.dp
private val ROW_H_PADDING = 16.dp
private val ROW_V_PADDING = 2.dp
private val ROW_ICON_SIZE = 20.dp
private val INFO_BUTTON_SIZE = 32.dp
private val ARROW_SIZE = 20.dp
private val SELECTOR_V_PADDING = 2.dp
private val SELECTOR_LABEL_GAP = 2.dp
private val SEGMENTED_V_PADDING = 2.dp
private val SECTION_V_PADDING = 1.dp

@Composable
internal fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = ROW_H_PADDING, bottom = 4.dp)
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(vertical = SECTION_V_PADDING)) { content() }
        }
    }
}

@Composable
internal fun ThemeSelector(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(modifier = Modifier.padding(horizontal = ROW_H_PADDING, vertical = SELECTOR_V_PADDING)) {
        Text(stringResource(R.string.theme), style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = SELECTOR_LABEL_GAP)
        ) {
            ThemeMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = mode == selected,
                    onClick = { onSelect(mode) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = ThemeMode.entries.size
                    ),
                    // Без крупной галочки — состояние читается по заливке, а кнопки компактнее.
                    icon = {},
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = SEGMENTED_V_PADDING)
                ) {
                    Text(
                        when (mode) {
                            ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                            ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                            ThemeMode.DARK -> stringResource(R.string.theme_dark)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun LanguageSelector(selected: AppLanguage, onSelect: (AppLanguage) -> Unit) {
    // Порядок кнопок: Системный | Русский | English
    val order = listOf(AppLanguage.SYSTEM, AppLanguage.RU, AppLanguage.EN)
    Column(modifier = Modifier.padding(horizontal = ROW_H_PADDING, vertical = SELECTOR_V_PADDING)) {
        Text(stringResource(R.string.language), style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = SELECTOR_LABEL_GAP)
        ) {
            order.forEachIndexed { index, lang ->
                SegmentedButton(
                    selected = lang == selected,
                    onClick = { onSelect(lang) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = order.size
                    ),
                    icon = {},
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = SEGMENTED_V_PADDING)
                ) {
                    Text(
                        when (lang) {
                            AppLanguage.SYSTEM -> stringResource(R.string.lang_system)
                            AppLanguage.RU -> stringResource(R.string.lang_ru)
                            AppLanguage.EN -> stringResource(R.string.lang_en)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    /** Текст справки: если задан — рядом со свитчем появляется иконка ⓘ с диалогом. */
    infoText: String? = null
) {
    var showInfo by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ROW_MIN_HEIGHT)
            .padding(horizontal = ROW_H_PADDING, vertical = ROW_V_PADDING),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (infoText != null) {
            IconButton(
                onClick = { showInfo = true },
                modifier = Modifier.size(INFO_BUTTON_SIZE)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = stringResource(R.string.more_info),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(ROW_ICON_SIZE)
                )
            }
        }
        Spacer(Modifier.size(4.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
    if (showInfo && infoText != null) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(title) },
            text = { Text(infoText) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) {
                    Text(stringResource(R.string.done))
                }
            }
        )
    }
}

@Composable
fun SettingClickableRow(
    title: String,
    subtitle: String? = null,
    value: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .defaultMinSize(minHeight = ROW_MIN_HEIGHT)
            .padding(horizontal = ROW_H_PADDING, vertical = ROW_V_PADDING),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(end = 12.dp)
                    .size(ROW_ICON_SIZE)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (value.isNotEmpty()) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .widthIn(max = 160.dp)
            )
        }
        if (trailing != null) {
            trailing()
            Spacer(Modifier.size(4.dp))
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(ARROW_SIZE),
            tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
        )
    }
}

@Composable
fun SettingInfoRow(title: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ROW_MIN_HEIGHT)
            .padding(horizontal = ROW_H_PADDING, vertical = ROW_V_PADDING),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}
