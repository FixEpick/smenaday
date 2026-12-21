package com.smenaday.app.ui.feature.settings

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
import com.smenaday.app.ui.theme.successColor
import com.smenaday.app.ui.util.formatMoney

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

/**
 * Подпись оплаты для строки смены. Единственный источник истины — [ShiftTypeEntity]:
 *  - isSalaryDerived → «Цена от оклада за месяц» (или рассчитанная цена, если оклад задан);
 *  - HOURLY → «Часовая · 500 ₽/ч»;
 *  - FIXED_PER_SHIFT → «Фикс за смену · 4 000 ₽/смена»;
 *  - SALARY → «Оклад»;
 *  - NONE → «Без оплаты».
 */
@Composable
internal fun rateText(
    type: ShiftTypeEntity,
    currency: String,
    derivedPrice: DerivedSalaryPrice? = null
): String {
    if (type.isSalaryDerived) {
        return if (derivedPrice != null) {
            stringResource(
                R.string.rate_salary_derived_price,
                formatMoney(derivedPrice.costPerShift, derivedPrice.currency)
            )
        } else {
            stringResource(R.string.salary_derived_label)
        }
    }
    val money = type.payAmount?.let { formatMoney(it, currency) }
    return when (type.payMethod) {
        PayMethod.HOURLY -> money
            ?.let { stringResource(R.string.pay_hourly) + " · " + stringResource(R.string.rate_per_hour, it) }
            ?: stringResource(R.string.no_pay)
        PayMethod.FIXED_PER_SHIFT -> money
            ?.let { stringResource(R.string.pay_fixed) + " · " + stringResource(R.string.rate_per_shift, it) }
            ?: stringResource(R.string.no_pay)
        PayMethod.SALARY -> stringResource(R.string.pay_salary)
        PayMethod.NONE -> stringResource(R.string.no_pay)
    }
}

internal fun parseColorSafe(hex: String): Color =
    runCatching { Color(hex.toColorInt()) }.getOrElse {
        Color.Gray
    }

/** Галочка применения: серая — есть неприменённые правки, зелёная — значение принято. */
@Composable
internal fun ApplyCheckIcon(dirty: Boolean, onApply: () -> Unit) {
    val appliedGreen = successColor()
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
