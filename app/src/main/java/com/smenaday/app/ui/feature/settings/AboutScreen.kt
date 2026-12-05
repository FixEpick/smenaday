package com.smenaday.app.ui.feature.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.smenaday.app.BuildConfig
import com.smenaday.app.R
import com.smenaday.app.core.updater.ApkDownloader
import com.smenaday.app.core.updater.UpdateCheckResult
import com.smenaday.app.core.updater.UpdateChecker
import kotlinx.coroutines.launch

/** Версия схемы БД — должна совпадать с @Database(version = ...) в AppDatabase. */
private const val DB_SCHEMA_VERSION = 2

/** Экран «О приложении»: версия, проверка обновлений, приватность, лицензии. */
@Composable
fun AboutContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    var checkResult by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var showPrivacy by remember { mutableStateOf(false) }
    val downloadState by ApkDownloader.state.collectAsState()
    var installLaunched by remember { mutableStateOf(false) }

    // Автоматически запускаем системный установщик после скачивания
    LaunchedEffect(downloadState) {
        val s = downloadState
        if (s is ApkDownloader.DownloadState.ReadyToInstall && !installLaunched) {
            installLaunched = true
            ApkDownloader.install(context, s.apkFile)
        } else if (s !is ApkDownloader.DownloadState.ReadyToInstall) {
            installLaunched = false
        }
    }

    // Родительский контейнер настроек уже скроллится —
    // собственный verticalScroll здесь даст бесконечную высоту и краш.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Шапка: название + версия
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "SmenaDay",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(
                        R.string.about_version_db,
                        BuildConfig.VERSION_NAME,
                        DB_SCHEMA_VERSION
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        // Проверка обновлений
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.about_updates_title),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = when {
                                checking -> stringResource(R.string.about_checking)
                                checkResult is UpdateCheckResult.Available ->
                                    stringResource(
                                        R.string.update_available,
                                        "v${(checkResult as UpdateCheckResult.Available).info.version}"
                                    )
                                checkResult is UpdateCheckResult.Error ->
                                    stringResource(
                                        R.string.update_check_error,
                                        (checkResult as UpdateCheckResult.Error).message
                                    )
                                checked -> stringResource(R.string.about_up_to_date)
                                else -> stringResource(R.string.about_updates_sub)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (checkResult is UpdateCheckResult.Available) {
                                MaterialTheme.colorScheme.primary
                            } else if (checkResult is UpdateCheckResult.Error) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    Button(
                        onClick = {
                            checking = true
                            checked = false
                            scope.launch {
                                checkResult = UpdateChecker.check(context, force = true)
                                checking = false
                                checked = true
                            }
                        },
                        enabled = !checking
                    ) {
                        Text(
                            if (checking) stringResource(R.string.about_checking)
                            else stringResource(R.string.about_check_updates)
                        )
                    }
                }
                (checkResult as? UpdateCheckResult.Available)?.let { result ->
                    val info = result.info
                    when (val ds = downloadState) {
                        is ApkDownloader.DownloadState.Downloading -> {
                            Column(modifier = Modifier.padding(top = 8.dp)) {
                                LinearProgressIndicator(
                                    progress = { ds.progress },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.update_progress_status,
                                            (ds.progress * 100).toInt(),
                                            formatBytes(ds.downloadedBytes),
                                            if (ds.totalBytes > 0) formatBytes(ds.totalBytes) else "—",
                                            formatBytes(ds.speedBytesPerSec)
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { ApkDownloader.cancel() }) {
                                        Text(stringResource(R.string.cancel))
                                    }
                                }
                            }
                        }
                        is ApkDownloader.DownloadState.ReadyToInstall -> {
                            Button(
                                onClick = { ApkDownloader.install(context, ds.apkFile) },
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                Text(stringResource(R.string.update_install))
                            }
                        }
                        is ApkDownloader.DownloadState.Error -> {
                            Text(
                                text = stringResource(R.string.update_download_failed, ds.message),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                            Button(
                                onClick = {
                                    if (UpdateChecker.canInstallPackages(context)) {
                                        ApkDownloader.download(
                                            context, info.apkUrl, info.apkSizeBytes
                                        )
                                    } else {
                                        openInstallPermissionSettings(context)
                                    }
                                },
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                Text(stringResource(R.string.update_now))
                            }
                        }
                        ApkDownloader.DownloadState.Idle -> {
                            Button(
                                onClick = {
                                    if (UpdateChecker.canInstallPackages(context)) {
                                        ApkDownloader.download(
                                            context, info.apkUrl, info.apkSizeBytes
                                        )
                                    } else {
                                        openInstallPermissionSettings(context)
                                    }
                                },
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                Text(stringResource(R.string.update_now))
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.update_play_protect_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }

        // Политика конфиденциальности
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showPrivacy = true }
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    stringResource(R.string.about_privacy),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    stringResource(R.string.about_privacy_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Лицензии
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    stringResource(R.string.about_licenses),
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    stringResource(R.string.about_licenses_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }

    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text(stringResource(R.string.about_privacy)) },
            text = {
                Text(
                    stringResource(R.string.about_privacy_text),
                    textAlign = TextAlign.Start
                )
            },
            confirmButton = {
                TextButton(onClick = { showPrivacy = false }) {
                    Text(stringResource(R.string.import_cancel))
                }
            }
        )
    }
}

/** Компактный формат размера: Б/КБ/МБ/ГБ или B/KB/MB/GB по локали. */
private fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "—"
    val ru = java.util.Locale.getDefault().language == "ru"
    val (kbS, mbS, gbS, bS) = if (ru) arrayOf("КБ", "МБ", "ГБ", "Б")
    else arrayOf("KB", "MB", "GB", "B")
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        bytes >= gb -> "%.1f $gbS".format(bytes / gb)
        bytes >= mb -> "%.1f $mbS".format(bytes / mb)
        bytes >= kb -> "%.0f $kbS".format(bytes / kb)
        else -> "$bytes $bS"
    }
}

/** Открывает системный экран «Установка из неизвестных источников» для приложения. */
private fun openInstallPermissionSettings(context: android.content.Context) {
    runCatching {
        context.startActivity(
            Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        )
    }
}
