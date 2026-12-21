package com.smenaday.app.ui.feature.settings

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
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
private const val DB_SCHEMA_VERSION = 7

/** Исходный код проекта (требование GNU GPL v3.0 при распространении APK). */
private const val SOURCE_URL = "https://github.com/FixEpick/smenaday"

/** Полный текст лицензии GNU GPL v3.0 в assets. */
private const val GPL_ASSET = "gpl3.txt"

/** Максимальная высота прокручиваемого текста в диалогах «О приложении». */
private val DIALOG_TEXT_MAX_HEIGHT = 400.dp

private const val LOG_TAG = "AboutScreen"

/** Экран «О приложении»: версия, проверка обновлений, приватность, лицензии. */
@Composable
fun AboutContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(false) }
    var checkResult by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    var showGpl by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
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
            Column(modifier = Modifier.padding(16.dp)) {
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
                    },
                    modifier = Modifier.padding(top = 2.dp)
                )
                val availableInfo = (checkResult as? UpdateCheckResult.Available)?.info
                val readyFile =
                    (downloadState as? ApkDownloader.DownloadState.ReadyToInstall)?.apkFile
                val downloading = downloadState as? ApkDownloader.DownloadState.Downloading
                // Одна кнопка на все состояния: проверка → установка обновления.
                Button(
                    onClick = {
                        when {
                            readyFile != null -> ApkDownloader.install(context, readyFile)
                            availableInfo != null -> {
                                if (UpdateChecker.canInstallPackages(context)) {
                                    ApkDownloader.download(
                                        context,
                                        availableInfo.apkUrl,
                                        availableInfo.apkSizeBytes
                                    )
                                } else {
                                    openInstallPermissionSettings(context)
                                }
                            }
                            else -> {
                                checking = true
                                checked = false
                                scope.launch {
                                    checkResult = UpdateChecker.check(context, force = true)
                                    checking = false
                                    checked = true
                                }
                            }
                        }
                    },
                    enabled = !checking && downloading == null,
                    modifier = Modifier.padding(top = 10.dp)
                ) {
                    Text(
                        when {
                            checking -> stringResource(R.string.about_checking)
                            downloading != null ->
                                stringResource(R.string.update_downloading)
                            readyFile != null -> stringResource(R.string.update_install)
                            availableInfo != null ->
                                stringResource(R.string.about_install_update)
                            else -> stringResource(R.string.about_check_updates)
                        }
                    )
                }
                // Прогресс загрузки обновления
                if (downloading != null) {
                    Column(modifier = Modifier.padding(top = 8.dp)) {
                        LinearProgressIndicator(
                            progress = { downloading.progress },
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
                                    (downloading.progress * 100).toInt(),
                                    formatBytes(downloading.downloadedBytes),
                                    if (downloading.totalBytes > 0) {
                                        formatBytes(downloading.totalBytes)
                                    } else {
                                        "—"
                                    },
                                    formatBytes(downloading.speedBytesPerSec)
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
                if (availableInfo != null) {
                    val downloadError = downloadState as? ApkDownloader.DownloadState.Error
                    if (downloadError != null) {
                        Text(
                            text = stringResource(
                                R.string.update_download_failed,
                                downloadError.message
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp)
                        )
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
            Column(modifier = Modifier.padding(16.dp)) {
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

        // Лицензии (кликабельно — открывает диалог с прокруткой)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showLicenses = true }
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.about_licenses),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    stringResource(R.string.about_licenses_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        // Исходный код — требование GNU GPL v3.0 при распространении APK
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { openUrl(uriHandler, SOURCE_URL) }
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.about_source_code),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    stringResource(R.string.about_source_code_sub),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showPrivacy) {
        ScrollableTextDialog(
            title = stringResource(R.string.about_privacy),
            text = stringResource(R.string.about_privacy_text),
            confirmText = stringResource(R.string.got_it),
            onConfirm = { showPrivacy = false },
            onDismiss = { showPrivacy = false }
        )
    }

    if (showLicenses) {
        ScrollableTextDialog(
            title = stringResource(R.string.about_licenses),
            text = stringResource(R.string.about_licenses_text),
            confirmText = stringResource(R.string.about_close),
            onConfirm = { showLicenses = false },
            onDismiss = { showLicenses = false },
            extraButtons = {
                TextButton(onClick = { openUrl(uriHandler, SOURCE_URL) }) {
                    Text(stringResource(R.string.about_open_source))
                }
                TextButton(
                    onClick = {
                        showLicenses = false
                        showGpl = true
                    }
                ) {
                    Text(stringResource(R.string.about_gpl_full))
                }
            }
        )
    }

    if (showGpl) {
        val gplText = remember { readAssetText(context, GPL_ASSET) }
        ScrollableTextDialog(
            title = stringResource(R.string.about_gpl_full),
            text = gplText,
            confirmText = stringResource(R.string.about_close),
            onConfirm = { showGpl = false },
            onDismiss = { showGpl = false },
            textStyle = MaterialTheme.typography.bodySmall
        )
    }
}

/** Диалог с длинным прокручиваемым текстом: политика, лицензии, GPL. */
@Composable
private fun ScrollableTextDialog(
    title: String,
    text: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    textStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    extraButtons: (@Composable () -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Box(
                modifier = Modifier
                    .heightIn(max = DIALOG_TEXT_MAX_HEIGHT)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(text = text, style = textStyle, textAlign = TextAlign.Start)
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(confirmText) }
        },
        dismissButton = extraButtons
    )
}

/** Открывает ссылку во внешнем браузере; ошибка не валит приложение. */
private fun openUrl(handler: UriHandler, url: String) {
    runCatching { handler.openUri(url) }.onFailure { error ->
        Log.w(LOG_TAG, "Не удалось открыть ссылку $url", error)
    }
}

/** Читает текстовый файл из assets (полный текст GPLv3). */
private fun readAssetText(context: Context, name: String): String = runCatching {
    context.assets.open(name).bufferedReader().use { it.readText() }
}.getOrElse { error ->
    Log.w(LOG_TAG, "Не удалось прочитать asset $name", error)
    ""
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
                "package:${context.packageName}".toUri()
            )
        )
    }
}
