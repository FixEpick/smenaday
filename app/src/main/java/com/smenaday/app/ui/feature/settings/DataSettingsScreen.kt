package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.backup.BackupSettings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Экран «Данные»: резервные копии, перенос/синхронизация и экспорт.
 * Все действия — через колбэки родительского экрана (лаунчеры файлов/QR).
 */
@Composable
fun DataContent(
    backupSettings: BackupSettings,
    viewModel: SettingsViewModel,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit,
    onScanQrClick: () -> Unit,
    onShareQrClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onSyncSendClick: () -> Unit,
    onIcsExportClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Резервные копии
        DataSection(stringResource(R.string.section_backups)) {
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
        }

        // Перенос и синхронизация
        DataSection(stringResource(R.string.section_transfer)) {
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
            SettingClickableRow(
                title = stringResource(R.string.sync_send),
                subtitle = stringResource(R.string.sync_send_sub),
                value = "",
                onClick = onSyncSendClick
            )
        }

        // Экспорт
        DataSection(stringResource(R.string.section_export)) {
            SettingClickableRow(
                title = stringResource(R.string.export_ics),
                subtitle = stringResource(R.string.export_ics_sub),
                value = "",
                onClick = onIcsExportClick
            )
        }
    }
}

@Composable
private fun DataSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 2.dp)
        )
        androidx.compose.material3.Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(2.dp)) { content() }
        }
    }
}
