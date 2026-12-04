package com.smenaday.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.smenaday.app.MainActivity
import com.smenaday.app.R
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.ui.theme.ShiftColors
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle as DayTextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Виджеты смены на Jetpack Glance — три фиксированных размера:
 * маленький (2x2), средний (4x2), большой (4x4).
 * Раскладка выбирается по [LocalSize].
 */
class ShiftWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = loadData(context)
        provideContent {
            WidgetContent(context = context, data = data)
        }
    }

    /** Загрузка через [WidgetDataLoader]: дни — live, статистика — из кэша. */
    private suspend fun loadData(context: Context): WidgetData? =
        WidgetDataLoader.load(context)

    // ---------- UI ----------

    @Composable
    private fun WidgetContent(context: Context, data: WidgetData?) {
        val size = LocalSize.current
        val dark = isDarkTheme()
        val bgColor = if (dark) Color(0xFF1B1B1B) else Color(0xFFFFFFFF)
        val root = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(bgColor))
            .cornerRadius(16.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java)))
            .padding(10.dp)

        Box(root) {
            if (data == null) {
                Column(
                    GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = context.getString(R.string.app_name),
                        style = TextStyle(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = textPrimary()
                        )
                    )
                }
            } else {
                Column(GlanceModifier.fillMaxSize()) {
                    when {
                        // 2x2 — только сегодня
                        size.width < 180.dp -> SmallLayout(context, data)
                        // 4x2 — сегодня + завтра + прогресс месяца
                        size.height < 180.dp -> MediumLayout(context, data)
                        // 4x4 — сегодня + завтра + статистика месяца
                        else -> LargeLayout(context, data)
                    }
                }
            }
        }
    }

    /** Маленький 2x2: цветная полоса + "Сегодня · дата" + тип + время + статус. */
    @Composable
    private fun SmallLayout(context: Context, data: WidgetData) {
        Row(
            GlanceModifier
                .fillMaxSize()
                .clickable(actionStartActivity(openDayIntent(context, data.todayDate))),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                GlanceModifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .cornerRadius(2.dp)
                    .background(dayColor(data.today, data.shiftTypes))
            ) {}
            Spacer(GlanceModifier.width(10.dp))
            Column {
                Text(
                    text = "${context.getString(R.string.widget_today)} · ${dateShort(data.todayDate)}",
                    style = TextStyle(fontSize = 11.sp, color = textSecondary())
                )
                Spacer(GlanceModifier.height(2.dp))
                Text(
                    text = if (data.today?.isWorking == true) {
                        categoryLabel(context, data.today.category)
                    } else {
                        categoryLabel(context, data.today?.category ?: ShiftCategory.OFF)
                    },
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary()
                    ),
                    maxLines = 1
                )
                if (data.today?.isWorking == true) {
                    Text(
                        text = "${data.today.startTime}–${data.today.endTime}",
                        style = TextStyle(fontSize = 13.sp, color = textPrimary()),
                        maxLines = 1
                    )
                }
                statusText(context, data.today, data.now)?.let { status ->
                    Spacer(GlanceModifier.height(2.dp))
                    Text(
                        text = status,
                        style = TextStyle(fontSize = 11.sp, color = textSecondary())
                    )
                }
            }
        }
    }

    /** Средний 4x2: сегодня + завтра + прогресс-бар часов за месяц. */
    @Composable
    private fun MediumLayout(context: Context, data: WidgetData) {
        val stats = data.stats
        val normHours = data.month.lengthOfMonth() / 7.0 * 40.0
        val progress = if (normHours > 0 && stats != null) {
            (stats.totalHours / normHours).coerceIn(0.0, 1.0).toFloat()
        } else 0f
        val percent = (progress * 100).roundToInt()
        val monthName = data.month.month
            .getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault())
        val hoursInt = stats?.totalHours?.roundToInt() ?: 0
        val size = LocalSize.current
        val barWidth = ((size.width - 28.dp) * progress).coerceAtLeast(0.dp)

        Column(GlanceModifier.fillMaxSize()) {
            CompactDayRow(
                context = context,
                label = context.getString(R.string.widget_today),
                date = data.todayDate,
                day = data.today,
                shiftTypes = data.shiftTypes,
                now = data.now
            )
            Spacer(GlanceModifier.height(4.dp))
            CompactDayRow(
                context = context,
                label = context.getString(R.string.widget_tomorrow),
                date = data.todayDate.plusDays(1),
                day = data.tomorrow,
                shiftTypes = data.shiftTypes,
                now = data.now
            )
            Spacer(GlanceModifier.height(6.dp))
            Box(
                GlanceModifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(dividerColor())
            ) {}
            // Прогресс-блок прижат к нижнему краю
            Spacer(GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.height(4.dp))
            // Прогресс часов за месяц
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "$monthName · $hoursInt ${context.getString(R.string.widget_hours_unit)}",
                    style = TextStyle(fontSize = 11.sp, color = textSecondary()),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1
                )
                Text(
                    text = "$percent%",
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor()
                    )
                )
            }
            Spacer(GlanceModifier.height(4.dp))
            Box(
                GlanceModifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .cornerRadius(3.dp)
                    .background(progressTrackColor())
            ) {
                if (progress > 0f) {
                    Box(
                        GlanceModifier
                            .width(barWidth)
                            .fillMaxHeight()
                            .cornerRadius(3.dp)
                            .background(accentColor())
                    ) {}
                }
            }
        }
    }

    /** Большой 4x4: сегодня + завтра + "на руки" + статистика месяца. */
    @Composable
    private fun LargeLayout(context: Context, data: WidgetData) {
        val stats = data.stats
        Column(GlanceModifier.fillMaxSize()) {
            // Шапка: название + сегодняшняя дата
            Row(GlanceModifier.fillMaxWidth()) {
                Text(
                    text = context.getString(R.string.app_name),
                    style = TextStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary()
                    ),
                    modifier = GlanceModifier.defaultWeight()
                )
                Text(
                    text = dateLong(data.todayDate),
                    style = TextStyle(fontSize = 12.sp, color = textSecondary())
                )
            }
            Spacer(GlanceModifier.height(4.dp))
            CompactDayRow(
                context = context,
                label = context.getString(R.string.widget_today),
                date = data.todayDate,
                day = data.today,
                shiftTypes = data.shiftTypes,
                now = data.now
            )
            Spacer(GlanceModifier.height(2.dp))
            CompactDayRow(
                context = context,
                label = context.getString(R.string.widget_tomorrow),
                date = data.todayDate.plusDays(1),
                day = data.tomorrow,
                shiftTypes = data.shiftTypes,
                now = data.now
            )
            Spacer(GlanceModifier.height(4.dp))
            Box(
                GlanceModifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(dividerColor())
            ) {}
            Spacer(GlanceModifier.height(4.dp))
            // Прогресс часов за месяц
            MonthProgressRow(context, data)
            Spacer(GlanceModifier.height(4.dp))

            if (stats != null) {
                // Часов / Ночных / Переработка / На руки — один компактный ряд
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    StatItem(
                        label = context.getString(R.string.widget_stat_hours),
                        value = "${stats.totalHours.roundToInt()}",
                        modifier = GlanceModifier.defaultWeight()
                    )
                    StatItem(
                        label = context.getString(R.string.widget_stat_night),
                        value = "${stats.nightHours.roundToInt()}",
                        modifier = GlanceModifier.defaultWeight()
                    )
                    StatItem(
                        label = context.getString(R.string.widget_stat_overtime),
                        value = "${stats.overtimeHours.roundToInt()}",
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Column(
                        GlanceModifier.defaultWeight(),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = formatMoney(stats.netPay, data.currency),
                            style = TextStyle(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor()
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = context.getString(R.string.widget_net_pay),
                            style = TextStyle(fontSize = 10.sp, color = textSecondary()),
                            maxLines = 1
                        )
                    }
                }
                Spacer(GlanceModifier.height(4.dp))
                // Ближайшие рабочие смены (до 3)
                if (data.upcoming.isEmpty()) {
                    Text(
                        text = context.getString(R.string.widget_no_data),
                        style = TextStyle(fontSize = 11.sp, color = textSecondary())
                    )
                } else {
                    Text(
                        text = context.getString(R.string.widget_upcoming),
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = textSecondary()
                        ),
                        maxLines = 1
                    )
                    Spacer(GlanceModifier.height(2.dp))
                    data.upcoming.forEach { (date, day) ->
                        Row(
                            GlanceModifier
                                .fillMaxWidth()
                                .clickable(actionStartActivity(openDayIntent(context, date))),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                GlanceModifier
                                    .size(8.dp)
                                    .background(dayColor(day, data.shiftTypes))
                            ) {}
                            Spacer(GlanceModifier.width(6.dp))
                            Text(
                                text = upcomingLabel(context, date),
                                style = TextStyle(fontSize = 11.sp, color = textSecondary()),
                                modifier = GlanceModifier.defaultWeight(),
                                maxLines = 1
                            )
                            Text(
                                text = dayLine(context, day),
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = textPrimary()
                                ),
                                maxLines = 1
                            )
                        }
                        Spacer(GlanceModifier.height(2.dp))
                    }
                }
            }
        }
    }

    /** Строка "● Сегодня · 3 дек / День 11:05–20:00 / ост. 2:15" для среднего виджета. */
    @Composable
    private fun CompactDayRow(
        context: Context,
        label: String,
        date: LocalDate,
        day: EffectiveDay?,
        shiftTypes: List<ShiftType>,
        now: LocalDateTime
    ) {
        Row(
            GlanceModifier
                .fillMaxWidth()
                .clickable(actionStartActivity(openDayIntent(context, date))),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                GlanceModifier
                    .size(8.dp)
                    .background(dayColor(day, shiftTypes))
            ) {}
            Spacer(GlanceModifier.width(6.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    text = "$label · ${dateShort(date)}",
                    style = TextStyle(fontSize = 11.sp, color = textSecondary()),
                    maxLines = 1
                )
                Text(
                    text = dayLine(context, day),
                    style = TextStyle(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = textPrimary()
                    ),
                    maxLines = 1
                )
            }
            statusText(context, day, now)?.let { status ->
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = status,
                    style = TextStyle(fontSize = 10.sp, color = textSecondary()),
                    maxLines = 1
                )
            }
        }
    }

    /** Прогресс-бар часов за месяц для большого виджета. */
    @Composable
    private fun MonthProgressRow(context: Context, data: WidgetData) {
        val stats = data.stats ?: return
        val normHours = data.month.lengthOfMonth() / 7.0 * 40.0
        val progress = if (normHours > 0) {
            (stats.totalHours / normHours).coerceIn(0.0, 1.0).toFloat()
        } else 0f
        val percent = (progress * 100).roundToInt()
        val size = LocalSize.current
        val barWidth = ((size.width - 20.dp) * progress).coerceAtLeast(0.dp)
        Column(GlanceModifier.fillMaxWidth()) {
            Row(
                GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${context.getString(R.string.widget_stat_hours)} " +
                        "${stats.totalHours.roundToInt()}/${normHours.roundToInt()} " +
                        context.getString(R.string.widget_hours_unit),
                    style = TextStyle(fontSize = 11.sp, color = textSecondary()),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1
                )
                Text(
                    text = "$percent%",
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor()
                    )
                )
            }
            Spacer(GlanceModifier.height(3.dp))
            Box(
                GlanceModifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .cornerRadius(2.dp)
                    .background(progressTrackColor())
            ) {
                if (progress > 0f) {
                    Box(
                        GlanceModifier
                            .width(barWidth)
                            .fillMaxHeight()
                            .cornerRadius(2.dp)
                            .background(accentColor())
                    ) {}
                }
            }
        }
    }

    /** Показатель "Часов 204" для большого виджета. */
    @Composable
    private fun StatItem(label: String, value: String, modifier: GlanceModifier) {
        Column(modifier = modifier) {
            Text(
                text = value,
                style = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = textPrimary()
                )
            )
            Text(
                text = label,
                style = TextStyle(fontSize = 10.sp, color = textSecondary())
            )
        }
    }

    // ---------- helpers ----------

    /** Intent открытия приложения на конкретном дне (deep link в календарь). */
    private fun openDayIntent(context: Context, date: LocalDate): Intent =
        Intent(context, MainActivity::class.java)
            .putExtra("OPEN_DATE", date.toString())

    private fun dateShort(date: LocalDate): String =
        date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))

    private fun dateLong(date: LocalDate): String =
        date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))

    /** "пт, 5 дек" — короткая подпись даты для списка ближайших смен. */
    private fun upcomingLabel(context: Context, date: LocalDate): String {
        val dow = date.dayOfWeek.getDisplayName(DayTextStyle.SHORT, Locale.getDefault())
        return "$dow, ${dateShort(date)}"
    }

    /** "осталось 3:12" / "через 2:05" для рабочей смены, иначе null. */
    private fun statusText(context: Context, day: EffectiveDay?, now: LocalDateTime): String? {
        if (day == null || !day.isWorking) return null
        val start = day.startDateTime() ?: return null
        val end = day.endDateTime() ?: return null
        val res = when {
            now.isBefore(start) -> R.string.widget_in
            now.isBefore(end) -> R.string.widget_left
            else -> return null
        }
        val target = if (res == R.string.widget_in) start else end
        val minutes = java.time.Duration.between(now, target).toMinutes().coerceAtLeast(0)
        val h = minutes / 60
        val m = minutes % 60
        return context.getString(res, "%d:%02d".format(h, m))
    }

    private fun dayLine(context: Context, day: EffectiveDay?): String {
        if (day == null) return "—"
        if (!day.isWorking) return categoryLabel(context, day.category)
        val range = "${day.startTime}–${day.endTime}"
        return "${categoryLabel(context, day.category)} $range"
    }

    private fun formatMoney(value: Double, currency: String): String {
        val rounded = kotlin.math.round(value).toLong()
        val grouped = String.format(Locale.US, "%,d", rounded).replace(',', ' ')
        return "$grouped $currency"
    }

    private fun categoryLabel(context: Context, category: ShiftCategory): String {
        val res = when (category) {
            ShiftCategory.DAY -> R.string.cat_day
            ShiftCategory.NIGHT -> R.string.cat_night
            ShiftCategory.PART_TIME -> R.string.cat_part_time
            ShiftCategory.OFF -> R.string.cat_off
            ShiftCategory.VACATION -> R.string.cat_vacation
            ShiftCategory.SICK -> R.string.cat_sick
            ShiftCategory.STUDY -> R.string.cat_study
            ShiftCategory.MATERNITY -> R.string.cat_maternity
            ShiftCategory.TIME_OFF -> R.string.cat_time_off
        }
        return context.getString(res)
    }

    private fun dayColor(day: EffectiveDay?, shiftTypes: List<ShiftType>): ColorProvider {
        val color = day?.shiftTypeId?.let { id ->
            shiftTypes.firstOrNull { it.id == id }?.color?.let { parseHex(it) }
        } ?: day?.let { ShiftColors.forCategory(it.category) }
            ?: ShiftColors.forCategory(ShiftCategory.OFF)
        return ColorProvider(color)
    }

    private fun categoryColor(category: ShiftCategory, shiftTypes: List<ShiftType>): ColorProvider {
        val color = shiftTypes.firstOrNull { it.category == category }
            ?.color?.let { parseHex(it) }
            ?: ShiftColors.forCategory(category)
        return ColorProvider(color)
    }

    private fun parseHex(hex: String): Color? =
        runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()

    @Composable
    private fun isDarkTheme(): Boolean {
        val ctx = LocalContext.current
        val nightMask = android.content.res.Configuration.UI_MODE_NIGHT_MASK
        val nightYes = android.content.res.Configuration.UI_MODE_NIGHT_YES
        return (ctx.resources.configuration.uiMode and nightMask) == nightYes
    }

    @Composable
    private fun textPrimary() = ColorProvider(
        if (isDarkTheme()) Color(0xFFECECEC) else Color(0xFF212121)
    )

    @Composable
    private fun textSecondary() = ColorProvider(
        if (isDarkTheme()) Color(0xFF9E9E9E) else Color(0xFF757575)
    )

    @Composable
    private fun accentColor() = ColorProvider(
        if (isDarkTheme()) Color(0xFFD0BCFF) else Color(0xFF6650A4)
    )

    @Composable
    private fun dividerColor() = ColorProvider(
        if (isDarkTheme()) Color(0xFF333333) else Color(0xFFEEEEEE)
    )

    @Composable
    private fun progressTrackColor() = ColorProvider(
        if (isDarkTheme()) Color(0xFF333333) else Color(0xFFE0E0E0)
    )

}

/** Receiver маленького виджета (2x2). */
class ShiftWidgetSmallReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShiftWidget()
}

/** Receiver среднего виджета (4x2). */
class ShiftWidgetMediumReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShiftWidget()
}

/** Receiver большого виджета (4x4). */
class ShiftWidgetLargeReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShiftWidget()
}

/** Пересчёт всех экземпляров виджета на рабочем столе. */
suspend fun updateAllWidgets(context: Context) {
    runCatching {
        val appContext = context.applicationContext
        val manager = GlanceAppWidgetManager(appContext)
        val widget = ShiftWidget()
        manager.getGlanceIds(ShiftWidget::class.java).forEach { glanceId ->
            widget.update(appContext, glanceId)
        }
    }.onFailure { android.util.Log.e("ShiftWidget", "updateAll failed", it) }
}
