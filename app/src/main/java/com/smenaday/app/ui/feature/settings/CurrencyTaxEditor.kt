package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.smenaday.app.R

@Composable
internal fun CurrencyTaxEditor(
    currency: String,
    taxPercent: String,
    onCurrencyChange: (String) -> Unit,
    onTaxChange: (String) -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var currencyText by remember(currency) { mutableStateOf(currency) }
    var taxText by remember(taxPercent) { mutableStateOf(taxPercent) }
    var currencyApplied by remember { mutableStateOf(true) }
    var taxApplied by remember { mutableStateOf(true) }

    fun applyCurrency() {
        currencyApplied = true
        focusManager.clearFocus()
        keyboard?.hide()
    }

    fun applyTax() {
        taxApplied = true
        focusManager.clearFocus()
        keyboard?.hide()
    }

    Column(modifier = Modifier.padding(top = 8.dp)) {
        OutlinedTextField(
            value = currencyText,
            onValueChange = {
                currencyApplied = false
                currencyText = it
                if (it.length <= 4) onCurrencyChange(it)
            },
            label = { Text(stringResource(R.string.currency_symbol)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { applyCurrency() }),
            trailingIcon = { ApplyCheckIcon(!currencyApplied, ::applyCurrency) },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = taxText,
            onValueChange = {
                taxApplied = false
                taxText = it.filter { c -> c.isDigit() || c == '.' }
                onTaxChange(taxText)
            },
            label = { Text(stringResource(R.string.tax_percent)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { applyTax() }),
            trailingIcon = { ApplyCheckIcon(!taxApplied, ::applyTax) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        )
    }
}
