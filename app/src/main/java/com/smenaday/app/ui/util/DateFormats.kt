package com.smenaday.app.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.smenaday.app.R
import com.smenaday.app.core.model.ShiftCategory
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Название месяца в именительном падеже для заголовка (RU — вручную, т.к. FULL даёт родительный). */
fun monthTitle(month: YearMonth, locale: Locale): String {
    val name = if (locale.language == "ru") {
        monthNameRu(month.month)
    } else {
        month.month.getDisplayName(TextStyle.FULL, locale)
    }
    return "$name ${month.year}"
}

/** Компактный заголовок диапазона дат: «1–15 февр. 2025», «28 янв. – 3 февр. 2025». */
fun dateRangeTitle(from: LocalDate, to: LocalDate, locale: Locale): String {
    val start = if (from.isAfter(to)) to else from
    val end = if (from.isAfter(to)) from else to
    val fullEnd = end.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))
    if (start == end) return start.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))
    val startText = when {
        start.year != end.year ->
            start.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))
        start.month == end.month ->
            start.format(DateTimeFormatter.ofPattern("d", locale))
        else ->
            start.format(DateTimeFormatter.ofPattern("d MMM", locale))
    }
    return "$startText – $fullEnd"
}

/** Название месяца для фраз вида "на январь" / "for January". */
fun monthNameOblique(month: Month, locale: Locale): String =
    if (locale.language == "ru") {
        // В русском нужен винительный падеж («на январь»), а FULL даёт родительный
        monthNameRu(month).lowercase(locale)
    } else {
        month.getDisplayName(TextStyle.FULL, locale)
    }

private fun monthNameRu(month: Month): String = when (month) {
    Month.JANUARY -> "Январь"
    Month.FEBRUARY -> "Февраль"
    Month.MARCH -> "Март"
    Month.APRIL -> "Апрель"
    Month.MAY -> "Май"
    Month.JUNE -> "Июнь"
    Month.JULY -> "Июль"
    Month.AUGUST -> "Август"
    Month.SEPTEMBER -> "Сентябрь"
    Month.OCTOBER -> "Октябрь"
    Month.NOVEMBER -> "Ноябрь"
    Month.DECEMBER -> "Декабрь"
}

@Composable
fun categoryLabel(category: ShiftCategory): String = when (category) {
    ShiftCategory.DAY -> stringResource(R.string.cat_day)
    ShiftCategory.NIGHT -> stringResource(R.string.cat_night)
    ShiftCategory.PART_TIME -> stringResource(R.string.cat_part_time)
    ShiftCategory.OFF -> stringResource(R.string.cat_off)
    ShiftCategory.VACATION -> stringResource(R.string.cat_vacation)
    ShiftCategory.SICK -> stringResource(R.string.cat_sick)
    ShiftCategory.STUDY -> stringResource(R.string.cat_study)
    ShiftCategory.MATERNITY -> stringResource(R.string.cat_maternity)
    ShiftCategory.TIME_OFF -> stringResource(R.string.cat_time_off)
}
