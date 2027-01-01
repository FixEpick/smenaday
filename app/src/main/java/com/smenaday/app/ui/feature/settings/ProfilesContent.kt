package com.smenaday.app.ui.feature.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.smenaday.app.R
import com.smenaday.app.core.model.domain.Profile

@Composable
internal fun ProfilesContent(
    viewModel: SettingsViewModel
) {
    val profiles by viewModel.profiles.collectAsState()
    val activeId by viewModel.activeProfileId.collectAsState()
    val context = LocalContext.current

    var showCreateDialog by remember { mutableStateOf(false) }
    var profileToRename by remember { mutableStateOf<Profile?>(null) }
    var profileToDelete by remember { mutableStateOf<Profile?>(null) }

    val strCantDeleteLast = stringResource(R.string.cant_delete_last_profile)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        profiles.forEach { profile ->
            val isActive = profile.id == activeId
            Card(
                modifier = Modifier.fillMaxWidth(),
                onClick = { viewModel.setActiveProfile(profile.id) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val color = runCatching { Color(profile.color.toColorInt()) }.getOrDefault(MaterialTheme.colorScheme.primary)
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (isActive) {
                            Text(
                                text = stringResource(R.string.profile_active),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(onClick = { profileToRename = profile }) {
                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.profile_name))
                    }
                    IconButton(onClick = {
                        if (profiles.size <= 1) {
                            Toast.makeText(context, strCantDeleteLast, Toast.LENGTH_SHORT).show()
                        } else {
                            profileToDelete = profile
                        }
                    }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = { showCreateDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.create_profile))
        }
    }

    if (showCreateDialog) {
        ProfileNameDialog(
            currentName = "",
            onConfirm = { name ->
                if (name.isNotBlank()) {
                    viewModel.createEmptyProfile(name.trim())
                }
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }

    profileToRename?.let { profile ->
        ProfileNameDialog(
            currentName = profile.name,
            onConfirm = { name ->
                if (name.isNotBlank()) {
                    viewModel.updateProfileName(profile.id, name.trim())
                }
                profileToRename = null
            },
            onDismiss = { profileToRename = null }
        )
    }

    profileToDelete?.let { profile ->
        val confirmMsg = stringResource(R.string.delete_profile_confirm, profile.name)
        AlertDialog(
            onDismissRequest = { profileToDelete = null },
            title = { Text(stringResource(R.string.delete)) },
            text = { Text(confirmMsg) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteProfile(profile.id)
                    profileToDelete = null
                }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { profileToDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}
