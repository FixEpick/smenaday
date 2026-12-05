package com.smenaday.app.ui.feature.settings

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.export.QrCodeGenerator
import com.smenaday.app.core.sync.SyncManager
import com.smenaday.app.core.sync.SyncSession

/** Диалог отправки профиля по Wi-Fi: QR с http://IP:8080/PIN + статус сервера. */
@Composable
internal fun SyncSendDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val strSyncSent = stringResource(R.string.sync_sent)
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
            Toast.makeText(
                context, strSyncSent,
                Toast.LENGTH_LONG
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
                            contentDescription = stringResource(R.string.sync_qr_desc),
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
