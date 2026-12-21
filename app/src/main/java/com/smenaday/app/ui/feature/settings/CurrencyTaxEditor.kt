package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.smenaday.app.R

/**
 * Поля «Символ валюты» и «НДФЛ, %».
 * Без иконок-галочек внутри полей: значения применяются только кнопкой «Сохранить»
 * (см. [FinanceContent]), чтобы не создавать ощущения автосохранения.
 */
@Composable
internal fun CurrencyTaxEditor(
    currency: String,
    taxPercent: String,
    onCurrencyChange: (String) -> Unit,
    onTaxChange: (String) -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val hideKeyboard = {
        focusManager.clearFocus()
        keyboard?.hide()
    }

    Column {
        OutlinedTextField(
            value = currency,
            onValueChange = { if (it.length <= MAX_CURRENCY_LENGTH) onCurrencyChange(it) },
            label = { Text(stringResource(R.string.currency_symbol)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { hideKeyboard() }),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = taxPercent,
            onValueChange = { onTaxChange(it.filter { c -> c.isDigit() || c == '.' }) },
            label = { Text(stringResource(R.string.tax_percent)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { hideKeyboard() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        )
    }
}

/** Максимальная длина символа валюты. */
private const val MAX_CURRENCY_LENGTH = 4
