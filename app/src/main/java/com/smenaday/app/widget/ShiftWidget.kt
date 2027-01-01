package com.smenaday.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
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
import com.smenaday.app.core.domain.StatsResult
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.core.util.DurationFormatter
import com.smenaday.app.ui.theme.ShiftColors
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle as DayTextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Виджеты смены на Jetpack Glance — три фиксированных размера:
 * маленький (2x2), средний (4x2), большой (4x3).
 * Раскладка выбирается по [LocalSize], тема — через [GlanceTheme]
 * (светлая / тёмная / Material You автоматически).
 */
class ShiftWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = loadData(context)
        provideContent {
            GlanceTheme {
                WidgetContent(context = context, data = data)
            }
        }
    }

    /** Загрузка через [WidgetDataLoader]: дни — live, статистика — из кэша. */
    private suspend fun loadData(context: Context): WidgetData? =
        WidgetDataLoader.load(context)

    // ---------- UI ----------

    @Composable
    private fun WidgetContent(context: Context, data: WidgetData?) {
        val size = LocalSize.current
        val root = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(16.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java)))
            .padding(12.dp)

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
                            color = GlanceTheme.colors.onSurface
                        )
                    )
                }
            } else {
                Column(GlanceModifier.fillMaxSize()) {
                    when {
                        // 2x1 — компактная строка (высота < 100dp)
                        size.height < 100.dp -> CompactLayout(context, data)
                        // 2x2 — только сегодня
                        size.width < 180.dp -> SmallLayout(context, data)
                        // 4x2 — сегодня + завтра + прогресс месяца
                        size.height < 180.dp -> MediumLayout(context, data)
                        // 4x3 — сводка + ближайшие смены
                        else -> LargeLayout(context, data)
                    }
                }
            }
        }
    }

    /** Компактный 2x1: одна строка — дата/смена/время слева, точка категории справа. */
    @Composable
    private fun CompactLayout(context: Context, data: WidgetData) {
        Row(
            GlanceModifier
                .fillMaxSize()
                .clickable(actionStartActivity(openDayIntent(context, data.todayDate))),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    text = dateShort(data.todayDate),
                    style = TextStyle(
                        fontSize = 10.sp,
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    maxLines = 1
                )
                Text(
                    text = categoryLabel(
                        context,
                        data.today?.category ?: ShiftCategory.OFF
                    ),
                    style = TextStyle(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlanceTheme.colors.onSurface
                    ),
                    maxLines = 1
                )
                val detail = when {
                    data.today?.isWorking == true ->
                        "${data.today.startTime}–${data.today.endTime}"
                    else -> statusText(context, data.today, data.now)
                }
                if (detail != null) {
                    Text(
                        text = detail,
                        style = TextStyle(
                            fontSize = 11.sp,
                            color = GlanceTheme.colors.onSurfaceVariant
                        ),
                        maxLines = 1
                    )
                }
            }
            Spacer(GlanceModifier.width(8.dp))
            Box(
                GlanceModifier
                    .size(10.dp)
                    .cornerRadius(5.dp)
                    .background(ColorProvider(dayColor(data.today, data.shiftTypes)))
            ) {}
        }
    }

    /** Маленький 2x2: дата+точка, крупный тип смены, строка «Далее». */
    @Composable
    private fun SmallLayout(context: Context, data: WidgetData) {
        Column(
            GlanceModifier
                .fillMaxSize()
                .clickable(actionStartActivity(openDayIntent(context, data.todayDate)))
        ) {
            // Верх: дата + цветная точка типа дня
            Row(
                GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dateShort(data.todayDate),
                    style = TextStyle(
                        fontSize = 11.sp,
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1
                )
                Spacer(GlanceModifier.width(6.dp))
                Box(
                    GlanceModifier
                        .size(8.dp)
                        .cornerRadius(4.dp)
                        .background(ColorProvider(dayColor(data.today, data.shiftTypes)))
                ) {}
            }

            // Центр: тип смены + время
            Column {
                Text(
                    text = categoryLabel(
                        context,
                        data.today?.category ?: ShiftCategory.OFF
                    ),
                    style = TextStyle(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlanceTheme.colors.onSurface
                    ),
                    maxLines = 1
                )
                if (data.today?.isWorking == true) {
                    Text(
                        text = "${data.today.startTime}–${data.today.endTime}",
                        style = TextStyle(
                            fontSize = 12.sp,
                            color = GlanceTheme.colors.onSurfaceVariant
                        ),
                        maxLines = 1
                    )
                }
                statusText(context, data.today, data.now)?.let { status ->
                    Spacer(GlanceModifier.height(2.dp))
                    Text(
                        text = status,
                        style = TextStyle(
                            fontSize = 10.sp,
                            color = GlanceTheme.colors.onSurfaceVariant
                        ),
                        maxLines = 1
                    )
                }
            }

            // Низ: ближайшая рабочая смена — прижимаем к низу
            Spacer(GlanceModifier.defaultWeight())
            val next = data.upcoming.firstOrNull()
                ?: data.tomorrow?.takeIf { it.isWorking }
                    ?.let { data.todayDate.plusDays(1) to it }
            if (next != null) {
                val (nextDate, nextDay) = next
                Text(
                    text = "${context.getString(R.string.widget_next)}: " +
                        "${upcomingLabel(context, nextDate)} · " +
                        categoryLabel(context, nextDay.category),
                    style = TextStyle(
                        fontSize = 10.sp,
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    maxLines = 1
                )
            } else {
                Text(
                    text = context.getString(R.string.widget_no_data),
                    style = TextStyle(
                        fontSize = 10.sp,
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    maxLines = 1
                )
            }
        }
    }

    /** Средний 4x2: две карточки Сегодня/Завтра + прогресс часов месяца. */
    @Composable
    private fun MediumLayout(context: Context, data: WidgetData) {
        val stats = data.stats
        val normHours = data.month.lengthOfMonth() / 7.0 * 40.0
        val progress = if (normHours > 0 && stats != null) {
            (stats.totalHours / normHours).coerceIn(0.0, 1.0).toFloat()
        } else 0f
        val percent = (progress * 100).roundToInt()
        val hoursInt = stats?.totalHours?.roundToInt() ?: 0

        Column(GlanceModifier.fillMaxSize()) {
            // Карточки растягиваются на всю доступную высоту
            Row(
                GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
            ) {
                DayCard(
                    context = context,
                    label = context.getString(R.string.widget_today),
                    date = data.todayDate,
                    day = data.today,
                    shiftTypes = data.shiftTypes,
                    now = data.now,
                    slotCount = data.todaySlotCount,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight()
                )
                Spacer(GlanceModifier.width(8.dp))
                DayCard(
                    context = context,
                    label = context.getString(R.string.widget_tomorrow),
                    date = data.todayDate.plusDays(1),
                    day = data.tomorrow,
                    shiftTypes = data.shiftTypes,
                    now = data.now,
                    slotCount = data.tomorrowSlotCount,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight()
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(
                GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(GlanceModifier.defaultWeight()) {
                    Text(
                        text = hoursSummary(context, data),
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = GlanceTheme.colors.onSurface
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = "${context.getString(R.string.widget_stat_hours)} " +
                            "$hoursInt/${normHours.roundToInt()} " +
                            context.getString(R.string.widget_hours_unit) +
                            " · $percent%",
                        style = TextStyle(
                            fontSize = 9.sp,
                            color = GlanceTheme.colors.onSurfaceVariant
                        ),
                        maxLines = 1
                    )
                }
                Spacer(GlanceModifier.width(6.dp))
                SessionActionButton(
                    context = context,
                    activeSession = data.hasActiveSession
                )
            }
            Spacer(GlanceModifier.height(4.dp))
            ProgressTrack(progress)
        }
    }

    /** Большой 4x3: шапка, карточки дней, статистика, ближайшие смены. */
    @Composable
    private fun LargeLayout(context: Context, data: WidgetData) {
        val stats = data.stats
        Column(GlanceModifier.fillMaxSize()) {
            // Шапка: название + дата
            Row(GlanceModifier.fillMaxWidth()) {
                Text(
                    text = context.getString(R.string.app_name),
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlanceTheme.colors.onSurface
                    ),
                    modifier = GlanceModifier.defaultWeight()
                )
                Text(
                    text = dateLong(data.todayDate),
                    style = TextStyle(
                        fontSize = 11.sp,
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    maxLines = 1
                )
            }
            Spacer(GlanceModifier.height(8.dp))

            // Сегодня / Завтра — две карточки
            Row(GlanceModifier.fillMaxWidth()) {
                DayCard(
                    context = context,
                    label = context.getString(R.string.widget_today),
                    date = data.todayDate,
                    day = data.today,
                    shiftTypes = data.shiftTypes,
                    now = data.now,
                    slotCount = data.todaySlotCount,
                    modifier = GlanceModifier.defaultWeight()
                )
                Spacer(GlanceModifier.width(8.dp))
                DayCard(
                    context = context,
                    label = context.getString(R.string.widget_tomorrow),
                    date = data.todayDate.plusDays(1),
                    day = data.tomorrow,
                    shiftTypes = data.shiftTypes,
                    now = data.now,
                    slotCount = data.tomorrowSlotCount,
                    modifier = GlanceModifier.defaultWeight()
                )
            }
            Spacer(GlanceModifier.height(8.dp))

            // Блок статистики месяца + быстрое действие таймера
            Block(GlanceModifier.fillMaxWidth()) {
                Row(
                    GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = hoursSummary(context, data),
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = GlanceTheme.colors.onSurface
                        ),
                        modifier = GlanceModifier.defaultWeight(),
                        maxLines = 1
                    )
                    Spacer(GlanceModifier.width(6.dp))
                    SessionActionButton(
                        context = context,
                        activeSession = data.hasActiveSession
                    )
                }
                Spacer(GlanceModifier.height(6.dp))
                if (stats != null) {
                    MonthProgressRow(context, data, stats)
                    Spacer(GlanceModifier.height(6.dp))
                    Text(
                        text = "${context.getString(R.string.widget_net_pay)}: " +
                            formatMoney(stats.netPay, data.currency),
                        style = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = GlanceTheme.colors.primary
                        ),
                        maxLines = 1
                    )
                } else {
                    Text(
                        text = context.getString(R.string.widget_no_data),
                        style = TextStyle(
                            fontSize = 11.sp,
                            color = GlanceTheme.colors.onSurfaceVariant
                        )
                    )
                }
            }
            Spacer(GlanceModifier.height(8.dp))

            // Блок ближайших смен
            Block(GlanceModifier.fillMaxWidth()) {
                Text(
                    text = context.getString(R.string.widget_upcoming),
                    style = TextStyle(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    maxLines = 1
                )
                Spacer(GlanceModifier.height(4.dp))
                if (data.upcoming.isEmpty()) {
                    Text(
                        text = context.getString(R.string.widget_no_data),
                        style = TextStyle(
                            fontSize = 11.sp,
                            color = GlanceTheme.colors.onSurfaceVariant
                        )
                    )
                } else {
                    data.upcoming.take(3).forEach { (date, day) ->
                        UpcomingRow(context, date, day, data.shiftTypes)
                    }
                }
            }
        }
    }

    /** Кнопка быстрого clock-in/out: «Старт» или «Завершить». */
    @Composable
    private fun SessionActionButton(
        context: Context,
        activeSession: Boolean,
        modifier: GlanceModifier = GlanceModifier
    ) {
        val action = if (activeSession) {
            SessionQuickActionCallback.ACTION_STOP
        } else {
            SessionQuickActionCallback.ACTION_START
        }
        val label = context.getString(
            if (activeSession) R.string.widget_action_stop else R.string.widget_action_start
        )
        val background = if (activeSession) {
            GlanceTheme.colors.error
        } else {
            GlanceTheme.colors.primary
        }
        val foreground = if (activeSession) {
            GlanceTheme.colors.onError
        } else {
            GlanceTheme.colors.onPrimary
        }
        Box(
            modifier
                .background(background)
                .cornerRadius(8.dp)
                .clickable(
                    actionRunCallback<SessionQuickActionCallback>(
                        actionParametersOf(SessionQuickActionCallback.PARAM_ACTION to action)
                    )
                )
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                text = label,
                style = TextStyle(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = foreground
                ),
                maxLines = 1
            )
        }
    }

    /** Внутренний блок виджета: surfaceVariant + скругление 12dp. */
    @Composable
    private fun Block(
        modifier: GlanceModifier,
        content: @Composable () -> Unit
    ) {
        Column(
            modifier
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(12.dp)
                .padding(10.dp)
        ) {
            content()
        }
    }

    /** Шапка карточки дня: подпись, дата и бейдж количества слотов. */
    @Composable
    private fun DayCardHeader(label: String, date: LocalDate, slotCount: Int) {
        Row(
            GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$label · ${dateShort(date)}",
                style = TextStyle(
                    fontSize = 10.sp,
                    color = GlanceTheme.colors.onSurfaceVariant
                ),
                modifier = GlanceModifier.defaultWeight(),
                maxLines = 1
            )
            if (slotCount > 1) SlotCountBadge(slotCount)
        }
    }

    @Composable
    private fun SlotCountBadge(slotCount: Int) {
        Box(
            GlanceModifier
                .background(GlanceTheme.colors.primary)
                .cornerRadius(6.dp)
                .padding(horizontal = 4.dp, vertical = 1.dp)
        ) {
            Text(
                text = slotCount.toString(),
                style = TextStyle(
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = GlanceTheme.colors.onPrimary
                ),
                maxLines = 1
            )
        }
    }

    /** Карточка дня: цветной бейдж категории + время + статус. */
    @Composable
    private fun DayCard(
        context: Context,
        label: String,
        date: LocalDate,
        day: EffectiveDay?,
        shiftTypes: List<ShiftType>,
        now: LocalDateTime,
        slotCount: Int = 0,
        modifier: GlanceModifier = GlanceModifier
    ) {
        val category = day?.category ?: ShiftCategory.OFF
        val color = dayColor(day, shiftTypes)
        Column(
            modifier
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(12.dp)
                .clickable(actionStartActivity(openDayIntent(context, date)))
                .padding(8.dp)
        ) {
            DayCardHeader(label = label, date = date, slotCount = slotCount)
            Spacer(GlanceModifier.height(4.dp))
            // Бейдж категории: цветная подложка + текст
            Box(
                GlanceModifier
                    .background(tint(color, 0.22f))
                    .cornerRadius(8.dp)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = categoryLabel(context, category),
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = GlanceTheme.colors.onSurface
                    ),
                    maxLines = 1
                )
            }
            if (day?.isWorking == true) {
                Spacer(GlanceModifier.height(3.dp))
                Text(
                    text = "${day.startTime}–${day.endTime}",
                    style = TextStyle(
                        fontSize = 11.sp,
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    maxLines = 1
                )
            }
            statusText(context, day, now)?.let { status ->
                Spacer(GlanceModifier.height(2.dp))
                Text(
                    text = status,
                    style = TextStyle(
                        fontSize = 9.sp,
                        color = GlanceTheme.colors.onSurfaceVariant
                    ),
                    maxLines = 1
                )
            }
        }
    }

    /** Строка ближайшей смены: цветная точка + дата + категория/время. */
    @Composable
    private fun UpcomingRow(
        context: Context,
        date: LocalDate,
        day: EffectiveDay,
        shiftTypes: List<ShiftType>
    ) {
        Row(
            GlanceModifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                GlanceModifier
                    .size(7.dp)
                    .cornerRadius(4.dp)
                    .background(ColorProvider(dayColor(day, shiftTypes)))
            ) {}
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = upcomingLabel(context, date),
                style = TextStyle(
                    fontSize = 11.sp,
                    color = GlanceTheme.colors.onSurfaceVariant
                ),
                modifier = GlanceModifier.defaultWeight(),
                maxLines = 1
            )
            Text(
                text = dayLine(context, day),
                style = TextStyle(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = GlanceTheme.colors.onSurface
                ),
                maxLines = 1
            )
        }
    }

    /** Прогресс-бар часов за месяц для большого виджета. */
    @Composable
    private fun MonthProgressRow(
        context: Context,
        data: WidgetData,
        stats: StatsResult
    ) {
        val normHours = data.month.lengthOfMonth() / 7.0 * 40.0
        val progress = if (normHours > 0) {
            (stats.totalHours / normHours).coerceIn(0.0, 1.0).toFloat()
        } else 0f
        val percent = (progress * 100).roundToInt()
        Text(
            text = "${context.getString(R.string.widget_stat_hours)} " +
                "${stats.totalHours.roundToInt()}/${normHours.roundToInt()} " +
                context.getString(R.string.widget_hours_unit) +
                " · $percent%",
            style = TextStyle(
                fontSize = 11.sp,
                color = GlanceTheme.colors.onSurfaceVariant
            ),
            maxLines = 1
        )
        Spacer(GlanceModifier.height(4.dp))
        ProgressTrack(progress)
    }

    /** Полоса прогресса: трек surfaceVariant + заливка primary. */
    @Composable
    private fun ProgressTrack(progress: Float) {
        val size = LocalSize.current
        val barWidth = ((size.width - 24.dp) * progress).coerceAtLeast(0.dp)
        Box(
            GlanceModifier
                .fillMaxWidth()
                .height(6.dp)
                .cornerRadius(3.dp)
                .background(GlanceTheme.colors.surfaceVariant)
        ) {
            if (progress > 0f) {
                Box(
                    GlanceModifier
                        .width(barWidth)
                        .fillMaxHeight()
                        .cornerRadius(3.dp)
                        .background(GlanceTheme.colors.primary)
                ) {}
            }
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

    /** "осталось 1 д. 6 ч. 56 мин." / "через 2 д. 3 ч." для рабочей смены, иначе null. */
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
        return context.getString(res, DurationFormatter.format(context, minutes))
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

    /** "Сегодня 6 ч · Неделя 32 ч" — часы с учётом перерывов. */
    private fun hoursSummary(context: Context, data: WidgetData): String =
        context.getString(R.string.widget_hours_today, formatHours(data.hoursToday)) +
            " · " +
            context.getString(R.string.widget_hours_week, formatHours(data.hoursWeek))

    /** Часы без лишнего ".0": 6.0 → "6", 6.5 → "6,5". */
    private fun formatHours(value: Double): String {
        val text = String.format(Locale.getDefault(), "%.1f", value)
        return text.trimEnd('0').trimEnd('.', ',')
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

    private fun dayColor(day: EffectiveDay?, shiftTypes: List<ShiftType>): Color {
        return day?.shiftTypeId?.let { id ->
            shiftTypes.firstOrNull { it.id == id }?.color?.let { parseHex(it) }
        } ?: day?.let { ShiftColors.forCategory(it.category) }
            ?: ShiftColors.forCategory(ShiftCategory.OFF)
    }

    /** Цвет с альфа-каналом для подложки бейджа. */
    private fun tint(color: Color, alpha: Float): ColorProvider =
        ColorProvider(color.copy(alpha = alpha))

    private fun parseHex(hex: String): Color? =
        runCatching { Color(hex.toColorInt()) }.getOrNull()

}

/** Receiver маленького виджета (2x2). */
class ShiftWidgetSmallReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShiftWidget()
}

/** Receiver среднего виджета (4x2). */
class ShiftWidgetMediumReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShiftWidget()
}

/** Receiver большого виджета (4x3). */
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
