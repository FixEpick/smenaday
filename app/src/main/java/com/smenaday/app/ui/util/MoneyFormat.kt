package com.smenaday.app.ui.util

import java.util.Locale

/**
 * Единое форматирование денежных сумм для UI: «4 000 ₽».
 * Разряды разделяются неразрывными пробелами, чтобы сумма не переносилась
 * на новую строку, а знак валюты всегда оставался рядом с числом.
 */
fun formatMoney(value: Double, currency: String): String {
    val rounded = kotlin.math.round(value).toLong()
    val grouped = String.format(Locale.US, "%,d", rounded).replace(',', '\u00A0')
    return "$grouped\u00A0$currency"
}
