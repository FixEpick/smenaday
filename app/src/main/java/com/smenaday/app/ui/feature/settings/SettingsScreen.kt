package com.smenaday.app.ui.feature.settings

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smenaday.app.R
import com.smenaday.app.core.backup.BackupSettings
import com.smenaday.app.core.export.ImportMode
import com.smenaday.app.core.export.ImportResult
import com.smenaday.app.core.export.ProfileTransfer
import com.smenaday.app.core.sync.SyncManager

enum class SettingsPage { MAIN, SHIFT_TYPES, SCHEDULE, FINANCE, DATA, PERMISSIONS, HELP, ABOUT, PROFILES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = viewModel(),
    /** Текущая вложенная страница (состояние поднято в MainScreen для «Назад»). */
    page: SettingsPage = SettingsPage.MAIN,
    onPageChange: (SettingsPage) -> Unit = {},
    /** Первичная настройка финансов после онбординга. */
    firstRun: Boolean = false,
    /** Выход из настроек целиком (возврат на вкладку календаря). */
    onExit: (() -> Unit)? = null,
    /** Защита от выхода с несохранёнными правками экрана «Финансы и оплата». */
    financeGuard: FinanceLeaveGuard? = null
) {
    val state by viewModel.uiState.collectAsState()
    val backupSettings by viewModel.backupSettings.collectAsState()
    val qrState by viewModel.qrState.collectAsState()
    val importConflict by viewModel.importConflict.collectAsState()
    val importEvent by viewModel.importEvent.collectAsState()
    val restoreEvent by viewModel.restoreEvent.collectAsState()
    // Первичная настройка финансов после онбординга: «Сохранить» → выход в календарь
    val firstRunFinance = firstRun && onExit != null
    var showProfileDialog by remember { mutableStateOf(false) }
    var showQrDialog by remember { mutableStateOf(false) }
    var showSyncSendDialog by remember { mutableStateOf(false) }
    var showSyncErrorDialog by remember { mutableStateOf(false) }
    /** JSON полного бэкапа, ожидающий подтверждения восстановления. */
    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Строки для toast'ов в колбэках (вне composable-контекста)
    val strExportSuccess = stringResource(R.string.export_success)
    val strExportFailed = stringResource(R.string.export_failed)
    val strQrScanFailed = stringResource(R.string.qr_scan_failed)
    val strQrScanUnrecognized = stringResource(R.string.qr_scan_unrecognized)
    val strQrScanBadFormat = stringResource(R.string.qr_scan_bad_format)
    val strScannerUnavailable = stringResource(R.string.qr_scan_unavailable)
    val strCameraPermissionDenied = stringResource(R.string.qr_scan_no_permission)
    val strImportSuccess = stringResource(R.string.import_success)
    val strImportSuccessReplaced = stringResource(R.string.import_success_replaced)
    val strImportFailedPrefix = stringResource(R.string.import_failed, "")
    val strRestoreSuccess = stringResource(R.string.restore_success)
    val strRestoreFailedPrefix = stringResource(R.string.restore_failed, "")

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
                    if (ok) strExportSuccess else strExportFailed,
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

    fun toast(message: String, long: Boolean = false) {
        android.widget.Toast.makeText(
            context,
            message,
            if (long) android.widget.Toast.LENGTH_LONG else android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    // Результат сканирования: http(s) → Wi-Fi синхронизация,
    // JSON/сжатый payload → импорт профиля, остальное → ошибка формата.
    fun handleScanResult(raw: String?) {
        when {
            raw == null -> toast(strQrScanUnrecognized)
            raw.startsWith("http://") || raw.startsWith("https://") -> scope.launch {
                val json = SyncManager.fetchProfile(raw)
                if (json != null) {
                    viewModel.onImportText(json)
                } else {
                    showSyncErrorDialog = true
                }
            }
            raw.startsWith("{") -> viewModel.onImportText(raw)
            else -> {
                val json = ProfileTransfer.decodeQrPayload(raw)
                if (json != null) {
                    viewModel.onImportText(json)
                } else {
                    toast(strQrScanBadFormat, long = true)
                }
            }
        }
    }

    // Запуск сканера: без Play Services/камеры не падаем, а показываем toast
    fun startQrScanner() {
        val activity = context as? Activity
        if (activity == null) {
            toast(strQrScanFailed)
            return
        }
        launchQrScanner(
            activity = activity,
            onRawValue = { raw -> handleScanResult(raw) },
            onFailure = { toast(strScannerUnavailable, long = true) }
        )
    }

    // Разрешение на камеру спрашиваем до инициализации сканера
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startQrScanner() else toast(strCameraPermissionDenied, long = true)
    }

    fun onScanQrClick() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startQrScanner()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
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
                    if (ok) strExportSuccess else strExportFailed,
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
                is ImportResult.Success ->
                    if (res.replaced) strImportSuccessReplaced else strImportSuccess
                is ImportResult.Failure -> strImportFailedPrefix + res.message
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
                is ImportResult.Success -> strRestoreSuccess
                is ImportResult.Failure -> strRestoreFailedPrefix + res.message
                is ImportResult.Conflict -> null
            }
            if (msg != null) {
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            }
            viewModel.consumeRestoreEvent()
        }
    }

    // При входе в «Данные» пересчитываем, влезает ли профиль в QR-код
    LaunchedEffect(page) {
        if (page == SettingsPage.DATA) viewModel.refreshQrState()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        // Явный непрозрачный фон: при Crossfade вкладок экраны не просвечивают друг сквозь друга
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0),
                title = {
                    Text(
                        text = when (page) {
                            SettingsPage.MAIN -> stringResource(R.string.settings_title)
                            SettingsPage.SHIFT_TYPES -> stringResource(R.string.shift_types_title)
                            SettingsPage.SCHEDULE -> stringResource(R.string.schedule_settings)
                            SettingsPage.FINANCE -> stringResource(R.string.finance_title)
                            SettingsPage.DATA -> stringResource(R.string.data_title)
                            SettingsPage.PERMISSIONS -> stringResource(R.string.permissions_title)
                            SettingsPage.HELP -> stringResource(R.string.help_title)
                            SettingsPage.ABOUT -> stringResource(R.string.about_title)
                            SettingsPage.PROFILES -> stringResource(R.string.profiles_title)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    if (page != SettingsPage.MAIN) {
                        IconButton(onClick = { onPageChange(SettingsPage.MAIN) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                }
            )
        }
    ) { padding ->
        // Сброс позиции скролла в самое начало при открытии любого подэкрана
        val scrollState = rememberScrollState()
        LaunchedEffect(page) {
            scrollState.scrollTo(0)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (page) {
                SettingsPage.MAIN -> MainSettingsContent(
                    state = state,
                    backupSettings = backupSettings,
                    viewModel = viewModel,
                    onShiftTypesClick = { onPageChange(SettingsPage.SHIFT_TYPES) },
                    onScheduleClick = { onPageChange(SettingsPage.SCHEDULE) },
                    onFinanceClick = { onPageChange(SettingsPage.FINANCE) },
                    onDataClick = { onPageChange(SettingsPage.DATA) },
                    onPermissionsClick = { onPageChange(SettingsPage.PERMISSIONS) },
                    onProfilesClick = { onPageChange(SettingsPage.PROFILES) },
                    onHelpClick = { onPageChange(SettingsPage.HELP) },
                    onAboutClick = { onPageChange(SettingsPage.ABOUT) }
                )
                SettingsPage.PROFILES -> ProfilesContent(viewModel = viewModel)
                SettingsPage.SHIFT_TYPES -> ShiftTypesContent(
                    shiftTypes = state.shiftTypes,
                    onUpdate = viewModel::updateShiftType,
                    derivedPrice = state.derivedSalaryPrice
                )
                SettingsPage.SCHEDULE -> ScheduleContent(
                    cycleDays = state.cycleDays,
                    startIndex = state.cycleStartIndex,
                    startDateUtc = state.scheduleStartDateUtc,
                    onSave = { cycle, startIndex, startDateUtc ->
                        viewModel.updateCycle(cycle, startIndex, startDateUtc)
                        onPageChange(SettingsPage.MAIN)
                    }
                )
                SettingsPage.FINANCE -> FinanceContent(
                    state = state,
                    viewModel = viewModel,
                    leaveGuard = financeGuard,
                    onSaved = {
                        if (firstRunFinance) onExit?.invoke()
                        else onPageChange(SettingsPage.MAIN)
                    }
                )
                SettingsPage.DATA -> DataContent(
                    backupSettings = backupSettings,
                    viewModel = viewModel,
                    qrTooLarge = qrState == QrPayloadState.TOO_LARGE,
                    onExportClick = { exportLauncher.launch("smenaday-profile.json") },
                    onImportClick = {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onScanQrClick = { onScanQrClick() },
                    onShareQrClick = { showQrDialog = true },
                    onRestoreClick = {
                        restoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onSyncSendClick = { showSyncSendDialog = true },
                    onIcsExportClick = {
                        val ym = java.time.YearMonth.now()
                        icsLauncher.launch("smenaday_${ym.year}_${ym.monthValue.toString().padStart(2, '0')}.ics")
                    }
                )
                SettingsPage.PERMISSIONS -> PermissionsContent()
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
    onFinanceClick: () -> Unit,
    onDataClick: () -> Unit,
    onPermissionsClick: () -> Unit,
    onProfilesClick: () -> Unit,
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
            onCheckedChange = viewModel::setDynamicColor,
            infoText = stringResource(R.string.dynamic_color_hint)
        )
        LanguageSelector(
            selected = state.language,
            onSelect = viewModel::setLanguage
        )
    }

    // Профиль
    SettingsSection(stringResource(R.string.section_profile)) {
        SettingClickableRow(
            title = stringResource(R.string.profiles_title),
            value = state.profileName.ifEmpty { stringResource(R.string.not_set) },
            onClick = onProfilesClick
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
        SettingClickableRow(
            title = stringResource(R.string.finance_title),
            subtitle = stringResource(R.string.finance_sub),
            value = "",
            onClick = onFinanceClick
        )
    }

    // Данные и разрешения — отдельные экраны
    SettingsSection(stringResource(R.string.section_system)) {
        SettingClickableRow(
            title = stringResource(R.string.data_title),
            subtitle = stringResource(R.string.data_sub),
            value = "",
            onClick = onDataClick
        )
        SettingClickableRow(
            title = stringResource(R.string.permissions_title),
            subtitle = stringResource(R.string.permissions_sub),
            value = "",
            onClick = onPermissionsClick,
            trailing = { PermissionsStatusIcon() }
        )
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
            onClick = onAboutClick
        )
    }
}
