package com.smenaday.app.widget

import android.content.Context
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.domain.DayPlan
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.domain.ShiftCalculator
import com.smenaday.app.core.domain.StatsCalculator
import com.smenaday.app.core.domain.StatsPeriod
import com.smenaday.app.core.domain.StatsResult
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.DayEntry
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.ProfileSettings
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.datastore.activeProfileFlow
import kotlinx.coroutines.flow.first
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** Разбивка статистики по категории смены. */
internal data class CategoryStat(
    val category: ShiftCategory,
    val shifts: Int,
    val hours: Double
)

/** Данные для отрисовки виджета. */
internal data class WidgetData(
    val today: EffectiveDay?,
    val tomorrow: EffectiveDay?,
    val week: List<Pair<LocalDate, DayPlan>>,
    /** Ближайшие рабочие смены (до 3 шт., начиная с послезавтра). */
    val upcoming: List<Pair<LocalDate, EffectiveDay>>,
    val shiftTypes: List<ShiftType>,
    val now: LocalDateTime,
    val todayDate: LocalDate,
    val month: YearMonth,
    val stats: StatsResult?,
    val categoryStats: List<CategoryStat>,
    val currency: String,
    /** Отработанные часы за сегодняшний день с учётом перерыва. */
    val hoursToday: Double,
    /** Отработанные часы за текущую неделю (пн–вс) с учётом перерывов. */
    val hoursWeek: Double,
    /** Идёт ли сейчас активная сессия таймера (для подписи кнопки). */
    val hasActiveSession: Boolean,
    /** Количество рабочих слотов сегодня/завтра (для бейджа). */
    val todaySlotCount: Int,
    val tomorrowSlotCount: Int
)

/** Базовые данные профиля для расчётов виджета. */
private data class BaseData(
    val profile: Profile,
    val pattern: ShiftPattern,
    val shiftTypes: List<ShiftType>,
    val overrides: List<DayEntry>,
    val settings: ProfileSettings?
)

/**
 * Загрузка и кэширование данных виджетов.
 * Тяжёлая статистика месяца кэшируется в [WidgetCache] и обновляется
 * [WidgetUpdateWorker]; provideGlance читает кэш и считает только
 * лёгкие данные дней (сегодня/завтра/неделя).
 */
internal object WidgetDataLoader {

    /** Данные для provideGlance: дни — live, статистика — из кэша. */
    suspend fun load(context: Context): WidgetData? {
        val appContext = context.applicationContext
        val db = AppDatabase.getInstance(appContext)
        return try {
            val base = fetchBase(db, appContext) ?: return null
            val now = LocalDateTime.now()
            val today = now.toLocalDate()
            val tomorrow = today.plusDays(1)
            val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val week = (0..6).map { offset ->
                val date = weekStart.plusDays(offset.toLong())
                date to ShiftCalculator.getDayPlan(
                    profileId = base.profile.id,
                    date = date,
                    pattern = base.pattern,
                    overrides = base.overrides,
                    shiftTypes = base.shiftTypes
                )
            }

            val (stats, categoryStats, currency) = statsFor(appContext, base, today)

            // Ближайшие рабочие слоты: сканируем 14 дней вперёд, берём до 3.
            val upcoming = (2..14).flatMap { offset ->
                val date = today.plusDays(offset.toLong())
                ShiftCalculator.getDayPlan(
                    profileId = base.profile.id,
                    date = date,
                    pattern = base.pattern,
                    overrides = base.overrides,
                    shiftTypes = base.shiftTypes
                ).workingEntries.map { slot -> date to slot }
            }.take(3)

            val todayPlan = ShiftCalculator.getDayPlan(
                base.profile.id, today, base.pattern, base.overrides, base.shiftTypes
            )
            val tomorrowPlan = ShiftCalculator.getDayPlan(
                base.profile.id, tomorrow, base.pattern, base.overrides, base.shiftTypes
            )
            val activeSession = db.activeSessionDao().get() != null

            WidgetData(
                today = todayPlan.primary,
                tomorrow = tomorrowPlan.primary,
                week = week,
                upcoming = upcoming,
                shiftTypes = base.shiftTypes,
                now = now,
                todayDate = today,
                month = YearMonth.from(today),
                stats = stats,
                categoryStats = categoryStats,
                currency = currency,
                hoursToday = dayPlanHours(todayPlan),
                hoursWeek = weekHours(week),
                hasActiveSession = activeSession,
                todaySlotCount = todayPlan.workingSlotCount,
                tomorrowSlotCount = tomorrowPlan.workingSlotCount
            )
        } catch (t: Throwable) {
            android.util.Log.e("ShiftWidget", "loadData failed", t)
            null
        }
    }

    /**
     * Статистика месяца: из кэша, если он свеж, посчитан на сегодняшнюю дату
     * и относится к этому же профилю, иначе пересчёт с записью в кэш.
     * Второе условие важно на стыке месяцев: ночью 1-го числа вчерашний кэш
     * ещё «молодой», но за прошлый месяц.
     */
    private fun statsFor(
        context: Context,
        base: BaseData,
        today: LocalDate
    ): Triple<StatsResult, List<CategoryStat>, String> {
        val cached = WidgetCache.read(context)
            ?.takeIf { WidgetCache.isValidFor(it, base.profile.id, today) }
        if (cached != null) {
            return Triple(cached.result, cached.categories, cached.currency)
        }
        val computed = computeStats(base, YearMonth.from(today))
        val currency = base.settings?.currencySymbol ?: "₽"
        WidgetCache.write(context, base.profile.id, computed.first, computed.second, currency)
        return Triple(computed.first, computed.second, currency)
    }

    /**
     * Полный пересчёт статистики активного профиля и запись в кэш (вызывается
     * Worker'ом и после восстановления бэкапа). Прежний кэш инвалидируется ДО
     * пересчёта: если пересчёт не удался, устаревшие данные не должны выглядеть
     * актуальными. true — кэш пересчитан и записан.
     */
    suspend fun refreshStatsCache(context: Context): Boolean {
        val appContext = context.applicationContext
        val db = AppDatabase.getInstance(appContext)
        WidgetCache.invalidate(appContext)
        return try {
            val base = fetchBase(db, appContext) ?: return false
            val (stats, categories) = computeStats(base, YearMonth.now())
            WidgetCache.write(
                appContext,
                base.profile.id,
                stats,
                categories,
                base.settings?.currencySymbol ?: "₽"
            )
            true
        } catch (t: Throwable) {
            android.util.Log.e("ShiftWidget", "refreshStatsCache failed", t)
            false
        }
    }

    /**
     * Ближайшая рабочая смена: (start, end) или null.
     * Используется для планирования частых обновлений маленького виджета
     * в окне ≤30 минут до начала смены.
     */
    suspend fun nextShiftBoundary(context: Context): Pair<LocalDateTime, LocalDateTime>? {
        val appContext = context.applicationContext
        val db = AppDatabase.getInstance(appContext)
        return try {
            val base = fetchBase(db, appContext) ?: return null
            val today = LocalDate.now()
            val now = LocalDateTime.now()
            val slots = (0..14).flatMap { offset ->
                val date = today.plusDays(offset.toLong())
                ShiftCalculator.getDayPlan(
                    profileId = base.profile.id,
                    date = date,
                    pattern = base.pattern,
                    overrides = base.overrides,
                    shiftTypes = base.shiftTypes
                ).workingEntries
            }.sortedBy { it.startDateTime() }
            val slot = slots.firstOrNull { eff ->
                val end = eff.endDateTime()
                end != null && end.isAfter(now)
            } ?: return null
            val start = slot.startDateTime() ?: return null
            val end = slot.endDateTime() ?: return null
            start to end
        } catch (t: Throwable) {
            android.util.Log.e("ShiftWidget", "nextShiftBoundary failed", t)
            null
        }
    }

    // ---------- internals ----------

    private suspend fun fetchBase(db: AppDatabase, context: Context): BaseData? {
        val profileEntity = activeProfileFlow(db.profileDao(), UiSettingsRepository(context)).first()
            ?: return null
        val patternEntity = db.shiftPatternDao().getByProfileId(profileEntity.id).first()
            ?: return null
        val shiftTypes = db.shiftTypeDao().getShiftTypes(profileEntity.id).first()
            .map { it.toDomain() }
        val overrides = db.dayEntryDao()
            .getEntriesForMonth(profileEntity.id, 0L, Long.MAX_VALUE).first()
            .map { it.toDomain() }
        val settingsEntity = db.profileSettingsDao()
            .getByProfileId(profileEntity.id).first()
        return BaseData(
            profile = profileEntity.toDomain(),
            pattern = patternEntity.toDomain(),
            shiftTypes = shiftTypes,
            overrides = overrides,
            settings = settingsEntity?.toDomain()
        )
    }

    /** StatsResult + разбивка по категориям за месяц. */
    private fun computeStats(
        base: BaseData,
        month: YearMonth
    ): Pair<StatsResult, List<CategoryStat>> {
        val period = StatsPeriod(month.atDay(1), month.plusMonths(1).atDay(1))
        val stats = StatsCalculator.calculateStats(
            period, base.profile, base.shiftTypes, base.pattern, base.overrides, base.settings
        )
        val categories = ShiftCategory.entries.mapNotNull { category ->
            val type = base.shiftTypes.firstOrNull { it.category == category }
                ?: return@mapNotNull null
            val single = StatsCalculator.calculateStats(
                period, base.profile, listOf(type), base.pattern, base.overrides, base.settings,
                allShiftTypes = base.shiftTypes
            )
            if (single.totalShifts == 0 && single.totalHours == 0.0) {
                null
            } else {
                CategoryStat(category, single.totalShifts, single.totalHours)
            }
        }
        return stats to categories
    }

    // ---------- entity -> domain ----------

    private fun ProfileEntity.toDomain() = Profile(
        id = id, externalId = externalId, name = name, isOwn = isOwn,
        color = color, createdAt = createdAt, updatedAt = updatedAt, deviceId = deviceId
    )

    private fun ProfileSettingsEntity.toDomain() = ProfileSettings(
        currencySymbol = currencySymbol,
        taxPercent = taxPercent,
        taxDisplayMode = taxDisplayMode,
        hourPrecision = hourPrecision,
        nightIntervalStart = nightIntervalStart,
        nightIntervalEnd = nightIntervalEnd,
        payMode = payMode,
        monthlySalary = monthlySalary,
        salaryShiftTypeIds = salaryShiftTypeIds
    )

    private fun ShiftPatternEntity.toDomain() = ShiftPattern(
        id = id, profileId = profileId, anchorDateUtc = anchorDateUtc,
        cycleLength = cycleLength, sequence = sequence, startDateUtc = startDateUtc
    )

    private fun ShiftTypeEntity.toDomain() = ShiftType(
        id = id, profileId = profileId, category = category,
        displayName = displayName, color = color,
        defaultStartTime = defaultStartTime, defaultEndTime = defaultEndTime,
        payMethod = payMethod, payAmount = payAmount,
        salaryNormHoursMonth = salaryNormHoursMonth,
        nightBonusType = nightBonusType, nightBonusValue = nightBonusValue,
        alarmMinutesBefore = alarmMinutesBefore, isPaid = isPaid,
        paidFixedPerDay = paidFixedPerDay,
        isFullNightShift = isFullNightShift,
        isSalaryDerived = isSalaryDerived,
        defaultBreakMinutes = defaultBreakMinutes
    )

    private fun DayEntryEntity.toDomain() = DayEntry(
        id = id, profileId = profileId, dateUtc = dateUtc, sortOrder = sortOrder,
        shiftTypeId = shiftTypeId, customStartTime = customStartTime,
        customEndTime = customEndTime, manualAlarmTime = manualAlarmTime,
        customPayAmount = customPayAmount, breakMinutes = breakMinutes
    )
}

private const val MINUTES_PER_HOUR = 60.0

/**
 * Часы дня за вычетом перерыва. Считается по фактическим датам начала/конца,
 * поэтому ночные смены (end ≤ start) учитываются корректно — так же, как в StatsCalculator.
 */
internal fun effectiveDayHours(day: EffectiveDay?): Double {
    val working = day?.takeIf { it.isWorking }
    val start = working?.startDateTime()
    val end = working?.endDateTime()
    return if (working != null && start != null && end != null) {
        val rawMinutes = java.time.Duration.between(start, end).toMinutes()
        (rawMinutes - working.breakMinutes).coerceAtLeast(0L) / MINUTES_PER_HOUR
    } else {
        0.0
    }
}

/** Сумма часов всех слотов дня с учётом перерывов. */
internal fun dayPlanHours(plan: DayPlan): Double =
    plan.entries.sumOf { slot -> effectiveDayHours(slot) }

/** Сумма часов за список дней (неделя) с учётом всех слотов и перерывов. */
internal fun weekHours(week: List<Pair<LocalDate, DayPlan>>): Double =
    week.sumOf { (_, plan) -> dayPlanHours(plan) }
