package com.smenaday.app.ui.feature.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smenaday.app.R
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.core.alarm.NotificationHelper
import com.smenaday.app.core.datastore.AppLanguage
import com.smenaday.app.core.datastore.ThemeMode
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.components.CycleBuilder
import com.smenaday.app.ui.feature.onboarding.SchedulePreset

private enum class SettingsPage { MAIN, SHIFT_TYPES, SCHEDULE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    var page by remember { mutableStateOf(SettingsPage.MAIN) }
    var showProfileDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (page) {
                            SettingsPage.MAIN -> stringResource(R.string.settings_title)
                            SettingsPage.SHIFT_TYPES -> stringResource(R.string.shift_types_title)
                            SettingsPage.SCHEDULE -> stringResource(R.string.schedule_settings)
                        }
                    )
                },
                navigationIcon = {
                    if (page != SettingsPage.MAIN) {
                        IconButton(onClick = { page = SettingsPage.MAIN }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (page) {
                SettingsPage.MAIN -> MainSettingsContent(
                    state = state,
                    viewModel = viewModel,
                    onShiftTypesClick = { page = SettingsPage.SHIFT_TYPES },
                    onScheduleClick = { page = SettingsPage.SCHEDULE },
                    onProfileClick = { showProfileDialog = true }
                )
                SettingsPage.SHIFT_TYPES -> ShiftTypesContent(
                    shiftTypes = state.shiftTypes,
                    onUpdate = viewModel::updateShiftType
                )
                SettingsPage.SCHEDULE -> ScheduleContent(
                    cycleDays = state.cycleDays,
                    onSave = {
                        viewModel.updateCycle(it)
                        page = SettingsPage.MAIN
                    }
                )
            }
        }
    }

    if (showProfileDialog) {
        ProfileNameDialog(
            currentName = state.profileName,
            onConfirm = {
                viewModel.updateProfileName(it)
                showProfileDialog = false
            },
            onDismiss = { showProfileDialog = false }
        )
    }
}

@Composable
private fun MainSettingsContent(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onShiftTypesClick: () -> Unit,
    onScheduleClick: () -> Unit,
    onProfileClick: () -> Unit
) {
    // Внешний вид
    SettingsSection(stringResource(R.string.section_appearance)) {
        ThemeSelector(
            selected = state.themeMode,
            onSelect = viewModel::setThemeMode
        )
        SettingSwitchRow(
            title = stringResource(R.string.dynamic_color),
            checked = state.dynamicColor,
            onCheckedChange = viewModel::setDynamicColor
        )
        LanguageSelector(
            selected = state.language,
            onSelect = viewModel::setLanguage
        )
    }

    // Профиль
    SettingsSection(stringResource(R.string.section_profile)) {
        SettingClickableRow(
            title = stringResource(R.string.profile_name),
            value = state.profileName.ifEmpty { stringResource(R.string.not_set) },
            onClick = onProfileClick
        )
    }

    // Смены
    SettingsSection(stringResource(R.string.section_shifts)) {
        SettingClickableRow(
            title = stringResource(R.string.shift_types),
            value = "",
            onClick = onShiftTypesClick
        )
        SettingClickableRow(
            title = stringResource(R.string.schedule_settings),
            value = "",
            onClick = onScheduleClick
        )
    }

    // Валюта и налоги
    SettingsSection(stringResource(R.string.section_currency_tax)) {
        CurrencyTaxEditor(
            currency = state.currencySymbol,
            taxPercent = state.taxPercent,
            onCurrencyChange = viewModel::updateCurrencySymbol,
            onTaxChange = viewModel::updateTaxPercent
        )
    }

    // Разрешения для будильников и уведомлений
    SettingsSection(stringResource(R.string.section_permissions)) {
        PermissionsCard()
    }

    // О приложении
    SettingsSection(stringResource(R.string.section_about)) {
        SettingInfoRow(
            title = stringResource(R.string.version),
            value = state.versionName
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(4.dp)) { content() }
        }
    }
}

@Composable
private fun ThemeSelector(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(modifier = Modifier.padding(12.dp)) {
        Text(stringResource(R.string.theme), style = MaterialTheme.typography.bodyLarge)
        ThemeMode.entries.forEach { mode ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(mode) }
                    .padding(vertical = 4.dp)
            ) {
                RadioButton(selected = mode == selected, onClick = { onSelect(mode) })
                Text(
                    when (mode) {
                        ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                        ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                        ThemeMode.DARK -> stringResource(R.string.theme_dark)
                    }
                )
            }
        }
    }
}

@Composable
private fun LanguageSelector(selected: AppLanguage, onSelect: (AppLanguage) -> Unit) {
    Column(modifier = Modifier.padding(12.dp)) {
        Text(stringResource(R.string.language), style = MaterialTheme.typography.bodyLarge)
        AppLanguage.entries.forEach { lang ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(lang) }
                    .padding(vertical = 4.dp)
            ) {
                RadioButton(selected = lang == selected, onClick = { onSelect(lang) })
                Text(
                    when (lang) {
                        AppLanguage.SYSTEM -> stringResource(R.string.lang_system)
                        AppLanguage.RU -> stringResource(R.string.lang_ru)
                        AppLanguage.EN -> stringResource(R.string.lang_en)
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingClickableRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (value.isNotEmpty()) {
                Text(
                    value,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
        )
    }
}

@Composable
private fun SettingInfoRow(title: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f))
        Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CurrencyTaxEditor(
    currency: String,
    taxPercent: String,
    onCurrencyChange: (String) -> Unit,
    onTaxChange: (String) -> Unit
) {
    var currencyText by remember(currency) { mutableStateOf(currency) }
    var taxText by remember(taxPercent) { mutableStateOf(taxPercent) }

    Column(modifier = Modifier.padding(12.dp)) {
        OutlinedTextField(
            value = currencyText,
            onValueChange = {
                currencyText = it
                if (it.length <= 4) onCurrencyChange(it)
            },
            label = { Text(stringResource(R.string.currency_symbol)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = taxText,
            onValueChange = {
                taxText = it.filter { c -> c.isDigit() || c == '.' }
                onTaxChange(taxText)
            },
            label = { Text(stringResource(R.string.tax_percent)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        )
    }
}

@Composable
private fun PermissionsCard() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var exactGranted by remember {
        mutableStateOf(AlarmScheduler.canScheduleExactAlarms(context))
    }
    var notifGranted by remember {
        mutableStateOf(NotificationHelper.notificationsGranted(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exactGranted = AlarmScheduler.canScheduleExactAlarms(context)
                notifGranted = NotificationHelper.notificationsGranted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notifGranted = granted }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            PermissionRow(
                title = stringResource(R.string.perm_exact_alarms),
                granted = exactGranted,
                onAllow = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                }
            )
            PermissionRow(
                title = stringResource(R.string.perm_notifications),
                granted = notifGranted,
                onAllow = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun PermissionRow(title: String, granted: Boolean, onAllow: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = if (granted) stringResource(R.string.perm_granted)
                else stringResource(R.string.perm_not_granted),
                style = MaterialTheme.typography.bodySmall,
                color = if (granted) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error
            )
        }
        if (!granted) {
            TextButton(onClick = onAllow) {
                Text(stringResource(R.string.perm_allow))
            }
        }
    }
}

@Composable
private fun ScheduleContent(
    cycleDays: List<ShiftCategory>,
    onSave: (List<ShiftCategory>) -> Unit
) {
    var days by remember(cycleDays) { mutableStateOf(cycleDays) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.current_cycle),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
                // Быстрые пресеты
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SchedulePreset.entries.filter { it != SchedulePreset.CUSTOM }.forEach { preset ->
                        val selected = days == preset.cycle
                        androidx.compose.material3.FilterChip(
                            selected = selected,
                            onClick = { days = preset.cycle },
                            label = { Text(presetLabel(preset)) }
                        )
                    }
                }
                CycleBuilder(days = days, onDaysChange = { days = it })
                Text(
                    text = stringResource(R.string.overrides_kept_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        Button(
            onClick = { onSave(days) },
            enabled = days.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.save))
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

@Composable
private fun ProfileNameDialog(
    currentName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_name)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
