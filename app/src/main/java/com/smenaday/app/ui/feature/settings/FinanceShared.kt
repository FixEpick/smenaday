package com.smenaday.app.ui.feature.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.toColorInt
import com.smenaday.app.R
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import java.util.Locale

/** Категории, участвующие в расчёте оклада: только День и Ночь. */
internal val SALARY_CATEGORIES = setOf(ShiftCategory.DAY, ShiftCategory.NIGHT)

/** Смены для выбора в оклад: рабочие (День/Ночь) со временем — первыми. */
internal fun salarySortedTypes(types: List<ShiftTypeEntity>): List<ShiftTypeEntity> =
    types.filter { it.category in SALARY_CATEGORIES }
        .sortedWith(
            compareByDescending<ShiftTypeEntity> {
                it.defaultStartTime != null && it.defaultEndTime != null
            }
        )

/** «Часовая · 500 ₽/ч», «Фикс за смену · 4 000 ₽/смена», «Оклад», «Нет». */
@Composable
internal fun rateText(type: ShiftTypeEntity, currency: String): String {
    val amount = type.payAmount
    val money = amount?.let { formatMoney(it, currency) } ?: return stringResource(R.string.no_pay)
    return when (type.payMethod) {
        PayMethod.HOURLY -> stringResource(R.string.pay_hourly) + " · " +
            stringResource(R.string.rate_per_hour, money)
        PayMethod.FIXED_PER_SHIFT -> stringResource(R.string.pay_fixed) + " · " +
            stringResource(R.string.rate_per_shift, money)
        PayMethod.SALARY -> stringResource(R.string.pay_salary)
        PayMethod.NONE -> stringResource(R.string.pay_none)
    }
}

@Composable
internal fun payMethodLabel(method: PayMethod): String = when (method) {
    PayMethod.HOURLY -> stringResource(R.string.pay_hourly)
    PayMethod.SALARY -> stringResource(R.string.pay_salary)
    PayMethod.FIXED_PER_SHIFT -> stringResource(R.string.pay_fixed)
    PayMethod.NONE -> stringResource(R.string.pay_none)
}

internal fun parseColorSafe(hex: String): Color =
    runCatching { Color(hex.toColorInt()) }.getOrElse {
        Color.Gray
    }

/** Компактный формат денег: «4 000 ₽». */
@Composable
internal fun formatMoney(value: Double, currency: String): String {
    val rounded = kotlin.math.round(value).toLong()
    val formatted = String.format(Locale("ru"), "%,d", rounded)
        .replace(',', ' ')
    return "$formatted $currency"
}

/** Галочка применения: серая — есть неприменённые правки, зелёная — значение принято. */
@Composable
internal fun ApplyCheckIcon(dirty: Boolean, onApply: () -> Unit) {
    val appliedGreen = if (isSystemInDarkTheme()) {
        Color(0xFF81C784)
    } else {
        Color(0xFF2E7D32)
    }
    IconButton(onClick = onApply) {
        Icon(
            Icons.Default.Check,
            contentDescription = stringResource(
                if (dirty) R.string.apply else R.string.applied
            ),
            tint = if (dirty) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            } else {
                appliedGreen
            }
        )
    }
}
