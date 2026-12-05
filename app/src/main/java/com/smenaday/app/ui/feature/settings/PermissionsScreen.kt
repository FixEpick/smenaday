package com.smenaday.app.ui.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.smenaday.app.R
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.core.alarm.NotificationHelper
import com.smenaday.app.core.updater.UpdateChecker
import android.Manifest

/** Экран «Разрешения»: все 4 системных разрешения с логикой ON_RESUME. */
@Composable
fun PermissionsContent() {
    PermissionsCard()
}

/**
 * Компактный индикатор статуса разрешений для строки на главном экране:
 * зелёная галочка — все 4 выданы, красный крестик — хотя бы одно нет.
 * Обновляется при возврате на экран (ON_RESUME).
 */
@Composable
fun PermissionsStatusIcon() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var allGranted by remember { mutableStateOf(allPermissionsGranted(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                allGranted = allPermissionsGranted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Icon(
        imageVector = if (allGranted) Icons.Default.Check else Icons.Default.Close,
        contentDescription = null,
        tint = if (allGranted) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error
    )
}

/** true — все 4 разрешения выданы. */
private fun allPermissionsGranted(context: Context): Boolean =
    AlarmScheduler.canScheduleExactAlarms(context) &&
        !isBatteryOptimized(context) &&
        NotificationHelper.notificationsGranted(context) &&
        UpdateChecker.canInstallPackages(context)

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
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.perm_install_hint_toast),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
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
