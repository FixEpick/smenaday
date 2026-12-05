package com.smenaday.app.ui.feature.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smenaday.app.R
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.core.alarm.NotificationHelper
import com.smenaday.app.core.datastore.AppLanguage
import com.smenaday.app.core.datastore.ThemeMode
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.ui.util.categoryLabel
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.smenaday.app.core.backup.BackupSettings
import com.smenaday.app.core.export.ImportMode
import com.smenaday.app.core.export.ImportResult
import com.smenaday.app.core.export.ProfileTransfer
import com.smenaday.app.core.export.QrCodeGenerator
import com.smenaday.app.core.sync.SyncManager
import com.smenaday.app.core.sync.SyncSession
import com.smenaday.app.core.updater.UpdateChecker
import com.smenaday.app.ui.components.CycleBuilder
import com.smenaday.app.ui.components.CycleStartPicker
import com.smenaday.app.ui.components.ScheduleStartSection
import com.smenaday.app.ui.feature.onboarding.SchedulePreset

private enum class SettingsPage { MAIN, SHIFT_TYPES, SCHEDULE, HELP, ABOUT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val backupSettings by viewModel.backupSettings.collectAsState()
    val importConflict by viewModel.importConflict.collectAsState()
    val importEvent by viewModel.importEvent.collectAsState()
    val restoreEvent by viewModel.restoreEvent.collectAsState()
    var page by remember { mutableStateOf(SettingsPage.MAIN) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showSyncSendDialog by remember { mutableStateOf(false) }
    var showSyncErrorDialog by remember { mutableStateOf(false) }
    /** JSON полного бэкапа, ожидающий подтверждения восстановления. */
    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Экспорт: выбор файла -> пишем JSON
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = runCatching {
                    val json = viewModel.exportJson()
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(json.toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
                android.widget.Toast.makeText(
                    context,
                    context.getString(
                        if (ok) R.string.export_success else R.string.export_failed
                    ),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // Импорт: выбор файла -> читаем текст -> VM решает про конфликт
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    }
                }.getOrNull()
                if (text != null) viewModel.onImportText(text)
            }
        }
    }

    // Единый QR-сканер (Google Code Scanner): http(s) → Wi-Fi синхронизация,
    // JSON/сжатый payload → импорт профиля, остальное → ошибка формата.
    val scanQrLauncher: () -> Unit = {
        val activity = context as? Activity
        if (activity == null) {
            android.widget.Toast.makeText(
                context, context.getString(R.string.qr_scan_failed),
                android.widget.Toast.LENGTH_SHORT
            ).show()
        } else {
            GmsBarcodeScanning.getClient(activity)
                .startScan()
                .addOnSuccessListener { result ->
                    val raw = result.rawValue
                    when {
                        raw == null -> android.widget.Toast.makeText(
                            context, context.getString(R.string.qr_scan_unrecognized),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        raw.startsWith("http://") || raw.startsWith("https://") -> {
                            scope.launch {
                                val json = SyncManager.fetchProfile(raw)
                                if (json != null) {
                                    viewModel.onImportText(json)
                                } else {
                                    showSyncErrorDialog = true
                                }
                            }
                        }
                        raw.startsWith("{") -> viewModel.onImportText(raw)
                        else -> {
                            val json = ProfileTransfer.decodeQrPayload(raw)
                            if (json != null) {
                                viewModel.onImportText(json)
                            } else {
                                android.widget.Toast.makeText(
                                    context, context.getString(R.string.qr_scan_bad_format),
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }
                .addOnFailureListener { e ->
                    val canceled = (e as? ApiException)?.statusCode == CommonStatusCodes.CANCELED
                    if (!canceled) {
                        android.widget.Toast.makeText(
                            context, context.getString(R.string.qr_scan_unrecognized),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
        }
    }

    // Экспорт в календарь (.ics): выбор файла -> пишем ICS текущего месяца
    val icsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/calendar")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ics = viewModel.exportIcs(java.time.YearMonth.now())
                val ok = ics != null && runCatching {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(ics.toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
                android.widget.Toast.makeText(
                    context,
                    context.getString(
                        if (ok) R.string.export_success else R.string.export_failed
                    ),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // Восстановление из полного бэкапа: выбор файла -> диалог подтверждения
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    }
                }.getOrNull()
                if (text != null) pendingRestoreJson = text
            }
        }
    }

    // Результат импорта -> toast
    LaunchedEffect(importEvent) {
        importEvent?.let { event ->
            val res = event.result
            val msg = when (res) {
                is ImportResult.Success -> context.getString(
                    if (res.replaced) R.string.import_success_replaced
                    else R.string.import_success
                )
                is ImportResult.Failure -> context.getString(
                    R.string.import_failed, res.message
                )
                is ImportResult.Conflict -> null
            }
            if (msg != null) {
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            }
            viewModel.consumeImportEvent()
        }
    }

    // Результат восстановления -> toast
    LaunchedEffect(restoreEvent) {
        restoreEvent?.let { res ->
            val msg = when (res) {
                is ImportResult.Success -> context.getString(R.string.restore_success)
                is ImportResult.Failure -> context.getString(
                    R.string.restore_failed, res.message
                )
                is ImportResult.Conflict -> null
            }
            if (msg != null) {
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            }
            viewModel.consumeRestoreEvent()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0),
                title = {
                    Text(
                        when (page) {
                            SettingsPage.MAIN -> stringResource(R.string.settings_title)
                            SettingsPage.SHIFT_TYPES -> stringResource(R.string.shift_types_title)
                            SettingsPage.SCHEDULE -> stringResource(R.string.schedule_settings)
                            SettingsPage.HELP -> stringResource(R.string.help_title)
                            SettingsPage.ABOUT -> stringResource(R.string.about_title)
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
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (page) {
                SettingsPage.MAIN -> MainSettingsContent(
                    state = state,
                    backupSettings = backupSettings,
                    viewModel = viewModel,
                    onShiftTypesClick = { page = SettingsPage.SHIFT_TYPES },
                    onScheduleClick = { page = SettingsPage.SCHEDULE },
                    onProfileClick = { showProfileDialog = true },
                    onExportClick = { exportLauncher.launch("smenaday-profile.json") },
                    onImportClick = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onScanQrClick = scanQrLauncher,
                    onShareQrClick = { showQrDialog = true },
                    onRestoreClick = {
                        restoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onSyncSendClick = { showSyncSendDialog = true },
                    onIcsExportClick = {
                        val ym = java.time.YearMonth.now()
                        icsLauncher.launch("smenaday_${ym.year}_${ym.monthValue.toString().padStart(2, '0')}.ics")
                    },
                    onHelpClick = { page = SettingsPage.HELP },
                    onAboutClick = { page = SettingsPage.ABOUT }
                )
                SettingsPage.SHIFT_TYPES -> ShiftTypesContent(
                    shiftTypes = state.shiftTypes,
                    onUpdate = viewModel::updateShiftType
                )
                SettingsPage.SCHEDULE -> ScheduleContent(
                    cycleDays = state.cycleDays,
                    startIndex = state.cycleStartIndex,
                    startDateUtc = state.scheduleStartDateUtc,
                    onSave = { cycle, startIndex, startDateUtc ->
                        viewModel.updateCycle(cycle, startIndex, startDateUtc)
                        page = SettingsPage.MAIN
                    }
                )
                SettingsPage.HELP -> HelpContent()
                SettingsPage.ABOUT -> AboutContent()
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

    // Диалог конфликта импорта
    importConflict?.let { existingName ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelImportConflict() },
            title = { Text(stringResource(R.string.import_conflict_title)) },
            text = {
                Text(stringResource(R.string.import_conflict_message, existingName))
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.resolveImportConflict(ImportMode.UPDATE)
                }) {
                    Text(stringResource(R.string.import_update))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        viewModel.resolveImportConflict(ImportMode.ADD_AS_NEW)
                    }) {
                        Text(stringResource(R.string.import_add_new))
                    }
                    TextButton(onClick = { viewModel.cancelImportConflict() }) {
                        Text(stringResource(R.string.import_cancel))
                    }
                }
            }
        )
    }

    // Диалог подтверждения восстановления полного бэкапа
    pendingRestoreJson?.let { json ->
        AlertDialog(
            onDismissRequest = { pendingRestoreJson = null },
            title = { Text(stringResource(R.string.restore_confirm_title)) },
            text = { Text(stringResource(R.string.restore_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestoreJson = null
                    viewModel.onRestoreText(json)
                }) {
                    Text(stringResource(R.string.restore_confirm_yes))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreJson = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // QR-диалог
    if (showQrDialog) {
        QrShareDialog(
            viewModel = viewModel,
            onDismiss = { showQrDialog = false }
        )
    }

    // Диалог ошибки Wi-Fi синхронизации (таймаут подключения)
    if (showSyncErrorDialog) {
        AlertDialog(
            onDismissRequest = { showSyncErrorDialog = false },
            title = { Text(stringResource(R.string.sync_scan)) },
            text = { Text(stringResource(R.string.sync_connect_failed)) },
            confirmButton = {
                TextButton(onClick = { showSyncErrorDialog = false }) {
                    Text(stringResource(R.string.done))
                }
            }
        )
    }

    // Диалог Wi-Fi синхронизации (отправка профиля)
    if (showSyncSendDialog) {
        SyncSendDialog(onDismiss = { showSyncSendDialog = false })
    }
}

@Composable
private fun MainSettingsContent(
    state: SettingsUiState,
    backupSettings: BackupSettings,
    viewModel: SettingsViewModel,
    onShiftTypesClick: () -> Unit,
    onScheduleClick: () -> Unit,
    onProfileClick: () -> Unit,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit,
    onScanQrClick: () -> Unit,
    onShareQrClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onSyncSendClick: () -> Unit,
    onIcsExportClick: () -> Unit,
    onHelpClick: () -> Unit,
    onAboutClick: () -> Unit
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

    // Данные: экспорт / импорт / QR
    SettingsSection(stringResource(R.string.section_data)) {
        SettingClickableRow(
            title = stringResource(R.string.export_profile),
            subtitle = stringResource(R.string.export_profile_sub),
            value = "",
            onClick = onExportClick
        )
        SettingClickableRow(
            title = stringResource(R.string.import_profile),
            subtitle = stringResource(R.string.import_profile_sub),
            value = "",
            onClick = onImportClick
        )
        SettingClickableRow(
            title = stringResource(R.string.scan_qr),
            subtitle = stringResource(R.string.scan_qr_sub),
            value = "",
            onClick = onScanQrClick
        )
        SettingClickableRow(
            title = stringResource(R.string.share_qr),
            subtitle = stringResource(R.string.share_qr_sub),
            value = "",
            onClick = onShareQrClick
        )

        // Резервное копирование
        SettingSwitchRow(
            title = stringResource(R.string.auto_backup_weekly),
            subtitle = stringResource(R.string.auto_backup_weekly_sub),
            checked = backupSettings.autoEnabled,
            onCheckedChange = viewModel::setAutoBackup
        )
        SettingInfoRow(
            title = stringResource(R.string.last_backup),
            value = backupSettings.lastBackupAt?.let {
                SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(it))
            } ?: stringResource(R.string.backup_never)
        )
        SettingClickableRow(
            title = stringResource(R.string.backup_now),
            subtitle = stringResource(R.string.backup_now_sub),
            value = "",
            onClick = viewModel::backupNow
        )
        SettingClickableRow(
            title = stringResource(R.string.restore_backup),
            subtitle = stringResource(R.string.restore_backup_sub),
            value = "",
            onClick = onRestoreClick
        )
        SettingClickableRow(
            title = stringResource(R.string.sync_send),
            subtitle = stringResource(R.string.sync_send_sub),
            value = "",
            onClick = onSyncSendClick
        )
        SettingClickableRow(
            title = stringResource(R.string.export_ics),
            subtitle = stringResource(R.string.export_ics_sub),
            value = "",
            onClick = onIcsExportClick
        )
    }

    // Разрешения для будильников и уведомлений
    SettingsSection(stringResource(R.string.section_permissions)) {
        PermissionsCard()
    }

    // Помощь
    SettingsSection(stringResource(R.string.section_help)) {
        SettingClickableRow(
            title = stringResource(R.string.help_button),
            subtitle = stringResource(R.string.help_button_sub),
            value = "",
            onClick = onHelpClick
        )
    }

    // О приложении
    SettingsSection(stringResource(R.string.section_about)) {
        SettingClickableRow(
            title = stringResource(R.string.about_title),
            subtitle = stringResource(R.string.about_button_sub),
            value = "",
            icon = Icons.Default.Info,
            onClick = onAboutClick
        )
    }
}

/** Диалог с QR-кодом профиля. */
@Composable
private fun QrShareDialog(viewModel: SettingsViewModel, onDismiss: () -> Unit) {
    var payload by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        payload = viewModel.qrPayload()
        loaded = true
    }
    val bitmap = payload?.let { p ->
        remember(p) { QrCodeGenerator.generate(p) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.qr_title)) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    !loaded -> Text(stringResource(R.string.loading))
                    payload == null || bitmap == null ->
                        Text(stringResource(R.string.qr_too_large))
                    else -> {
                        Image(
                            bitmap = bitmap!!.asImageBitmap(),
                            contentDescription = stringResource(R.string.qr_title),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .padding(8.dp)
                        )
                        Text(
                            text = stringResource(R.string.qr_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.import_cancel)) }
        }
    )
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 2.dp)
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(2.dp)) { content() }
        }
    }
}

@Composable
private fun ThemeSelector(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(stringResource(R.string.theme), style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        ) {
            ThemeMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = mode == selected,
                    onClick = { onSelect(mode) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = ThemeMode.entries.size
                    )
                ) {
                    Text(
                        when (mode) {
                            ThemeMode.SYSTEM -> stringResource(R.string.theme_system)
                            ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                            ThemeMode.DARK -> stringResource(R.string.theme_dark)
                        },
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguageSelector(selected: AppLanguage, onSelect: (AppLanguage) -> Unit) {
    // Порядок кнопок: Системный | Русский | English
    val order = listOf(AppLanguage.SYSTEM, AppLanguage.RU, AppLanguage.EN)
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(stringResource(R.string.language), style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        ) {
            order.forEachIndexed { index, lang ->
                SegmentedButton(
                    selected = lang == selected,
                    onClick = { onSelect(lang) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = order.size
                    )
                ) {
                    Text(
                        when (lang) {
                            AppLanguage.SYSTEM -> stringResource(R.string.lang_system)
                            AppLanguage.RU -> stringResource(R.string.lang_ru)
                            AppLanguage.EN -> stringResource(R.string.lang_en)
                        },
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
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
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingClickableRow(
    title: String,
    subtitle: String? = null,
    value: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(end = 12.dp)
                    .size(22.dp)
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
            .padding(horizontal = 12.dp, vertical = 6.dp),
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

    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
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
    var batteryOptimized by remember {
        mutableStateOf(isBatteryOptimized(context))
    }
    var installGranted by remember {
        mutableStateOf(UpdateChecker.canInstallPackages(context))
    }
    var showBatteryHint by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exactGranted = AlarmScheduler.canScheduleExactAlarms(context)
                notifGranted = NotificationHelper.notificationsGranted(context)
                batteryOptimized = isBatteryOptimized(context)
                installGranted = UpdateChecker.canInstallPackages(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notifGranted = granted }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(8.dp)) {
            PermissionRow(
                title = stringResource(R.string.perm_exact_alarms),
                subtitle = stringResource(R.string.perm_exact_alarms_sub),
                granted = exactGranted,
                onAllow = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        try {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        } catch (e: android.content.ActivityNotFoundException) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        }
                    }
                }
            )
            PermissionRow(
                title = stringResource(R.string.perm_battery_optimization),
                subtitle = stringResource(R.string.perm_battery_optimization_sub),
                granted = !batteryOptimized,
                grantedLabel = stringResource(R.string.perm_battery_disabled),
                allowLabel = stringResource(R.string.perm_battery_disable),
                tonalAction = true,
                onAllow = {
                    // Прямой системный диалог (разрешение есть в манифесте).
                    // Если прошивка его не поддерживает — подсказывающий диалог.
                    try {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    } catch (e: android.content.ActivityNotFoundException) {
                        showBatteryHint = true
                    }
                }
            )
            PermissionRow(
                title = stringResource(R.string.perm_notifications),
                subtitle = stringResource(R.string.perm_notifications_sub),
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
            PermissionRow(
                title = stringResource(R.string.perm_install_updates),
                subtitle = stringResource(R.string.perm_install_updates_sub),
                granted = installGranted,
                onAllow = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        try {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        } catch (e: android.content.ActivityNotFoundException) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        }
                    }
                }
            )
        }
    }

    // Подсказка, если прямой диалог оптимизации батареи недоступен
    if (showBatteryHint) {
        AlertDialog(
            onDismissRequest = { showBatteryHint = false },
            title = { Text(stringResource(R.string.perm_battery_optimization)) },
            text = { Text(stringResource(R.string.perm_battery_hint)) },
            confirmButton = {
                TextButton(onClick = {
                    showBatteryHint = false
                    // Сначала страница нашего приложения, затем общий список
                    try {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    } catch (e: android.content.ActivityNotFoundException) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            )
                        }
                    }
                }) {
                    Text(stringResource(R.string.perm_battery_go_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatteryHint = false }) {
                    Text(stringResource(R.string.import_cancel))
                }
            }
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String? = null,
    granted: Boolean,
    onAllow: () -> Unit,
    grantedLabel: String? = null,
    allowLabel: String? = null,
    tonalAction: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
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
            Text(
                text = if (granted) grantedLabel ?: stringResource(R.string.perm_granted)
                else stringResource(R.string.perm_not_granted),
                style = MaterialTheme.typography.bodySmall,
                color = if (granted) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error
            )
        }
        if (!granted) {
            if (tonalAction) {
                FilledTonalButton(onClick = onAllow) {
                    Text(allowLabel ?: stringResource(R.string.perm_allow))
                }
            } else {
                TextButton(onClick = onAllow) {
                    Text(allowLabel ?: stringResource(R.string.perm_allow))
                }
            }
        }
    }
}

/** true — система может убивать приложение (оптимизация батареи ВКЛЮЧЕНА). */
private fun isBatteryOptimized(context: Context): Boolean {
    val pm = context.getSystemService(PowerManager::class.java) ?: return false
    return !pm.isIgnoringBatteryOptimizations(context.packageName)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleContent(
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

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // --- Секция 1: шаблон ---
        SectionHeader(stringResource(R.string.section_choose_template))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SchedulePreset.entries.forEach { preset ->
                val selected = if (preset == SchedulePreset.CUSTOM) {
                    isCustom
                } else {
                    !isCustom && days == preset.cycle
                }
                androidx.compose.material3.FilterChip(
                    selected = selected,
                    onClick = {
                        if (preset == SchedulePreset.CUSTOM) {
                            isCustom = true
                        } else {
                            days = preset.cycle
                            isCustom = false
                        }
                    },
                    label = { Text(presetLabel(preset)) }
                )
            }
        }

        // --- Секция 2: настройка цикла ---
        SectionHeader(stringResource(R.string.section_cycle_setup))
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

        // --- Секция 3: с какой даты начать график ---
        SectionHeader(stringResource(R.string.section_schedule_start))
        ScheduleStartSection(
            currentStartDateUtc = scheduleStart,
            onChange = { scheduleStart = it }
        )

        // --- Секция 4: какой сегодня день ---
        SectionHeader(stringResource(R.string.section_today_day))
        CycleStartPicker(
            cycle = days,
            selectedIndex = startIdx,
            onSelect = { startIdx = it },
            showLabel = false
        )

        Text(
            text = stringResource(R.string.overrides_kept_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // --- Секция 5: сохранение ---
        Button(
            onClick = { onSave(days, startIdx.coerceIn(0, days.size - 1), scheduleStart) },
            enabled = days.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.save))
        }
    }
}

/** Диалог отправки профиля по Wi-Fi: QR с http://IP:8080/PIN + статус сервера. */
@Composable
private fun SyncSendDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var session by remember { mutableStateOf<SyncSession?>(null) }
    var sent by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        session = SyncManager.startServer(context) { sent = true }
        if (session == null) failed = true
    }
    DisposableEffect(Unit) {
        onDispose { session?.stop() }
    }
    LaunchedEffect(sent) {
        if (sent) {
            android.widget.Toast.makeText(
                context, context.getString(R.string.sync_sent),
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_send_title)) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val url = session?.url
                if (url != null && !sent) {
                    val bitmap = remember(url) { QrCodeGenerator.generate(url, 512) }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Wi-Fi sync QR",
                            modifier = Modifier.size(220.dp)
                        )
                    }
                    Text(
                        text = url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Text(
                        text = stringResource(R.string.sync_dialog_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                    Text(
                        text = stringResource(R.string.sync_waiting),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                } else if (sent) {
                    Text(stringResource(R.string.sync_sent))
                } else if (failed) {
                    Text(
                        stringResource(R.string.sync_no_wifi),
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text(stringResource(R.string.loading))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.done))
            }
        }
    )
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary
    )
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
