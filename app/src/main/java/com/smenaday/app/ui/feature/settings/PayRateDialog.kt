package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.ui.util.categoryLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PayRateDialog(
    type: ShiftTypeEntity,
    onDismiss: () -> Unit,
    onSave: (ShiftTypeEntity) -> Unit
) {
    val fallbackName = categoryLabel(type.category)
    var payMethod by remember { mutableStateOf(type.payMethod) }
    var payAmount by remember { mutableStateOf(type.payAmount?.toString() ?: "") }
    var menuExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(type.displayName.ifBlank { fallbackName })
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExposedDropdownMenuBox(
                    expanded = menuExpanded,
                    onExpandedChange = { menuExpanded = it }
                ) {
                    OutlinedTextField(
                        value = payMethodLabel(payMethod),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.pay_method)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(menuExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                    )
                    ExposedDropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        PayMethod.entries.forEach { method ->
                            DropdownMenuItem(
                                text = { Text(payMethodLabel(method)) },
                                onClick = {
                                    payMethod = method
                                    menuExpanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = payAmount,
                    onValueChange = { payAmount = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text(stringResource(R.string.amount)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    type.copy(
                        payMethod = payMethod,
                        payAmount = payAmount.toDoubleOrNull()
                    )
                )
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
