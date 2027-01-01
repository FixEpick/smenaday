package com.smenaday.app.widget

import android.content.Context
import androidx.core.content.edit
import com.smenaday.app.core.domain.StatsResult
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Кэш агрегированной статистики месяца для виджетов.
 * provideGlance читает кэш вместо повторного прогона StatsCalculator
 * (9+ проходов по месяцу) при каждом обновлении.
 *
 * Кэш привязан к профилю ([CachedStats.profileId]): статистика другого
 * профиля и кэш старого формата (без profileId) считаются недействительными.
 */
internal object WidgetCache {

    private const val PREFS = "widget_stats_cache"
    private const val KEY_TIMESTAMP = "timestamp"
    private const val KEY_CURRENCY = "currency"
    private const val KEY_STATS = "stats"
    private const val KEY_CATEGORIES = "categories"
    private const val KEY_PROFILE_ID = "profile_id"

    /** profileId кэша старого формата (запись без привязки к профилю). */
    const val NO_PROFILE_ID = -1L

    /** Кэш считается свежим 6 часов — Worker обновляет его каждые 30 мин. */
    private const val STALE_MS = 6L * 60 * 60 * 1000

    data class CachedStats(
        val result: StatsResult,
        val categories: List<CategoryStat>,
        val currency: String,
        val timestamp: Long,
        val profileId: Long = NO_PROFILE_ID
    )

    fun read(context: Context): CachedStats? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val statsJson = prefs.getString(KEY_STATS, null) ?: return null
        val catsJson = prefs.getString(KEY_CATEGORIES, null) ?: return null
        return runCatching {
            val s = JSONObject(statsJson)
            val result = StatsResult(
                totalHours = s.getDouble("totalHours"),
                totalShifts = s.getInt("totalShifts"),
                nightHours = s.getDouble("nightHours"),
                overtimeHours = s.getDouble("overtimeHours"),
                basePay = s.getDouble("basePay"),
                nightPay = s.getDouble("nightPay"),
                overtimePay = s.getDouble("overtimePay"),
                grossPay = s.getDouble("grossPay"),
                tax = s.getDouble("tax"),
                netPay = s.getDouble("netPay")
            )
            val arr = JSONArray(catsJson)
            val categories = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                CategoryStat(
                    category = com.smenaday.app.core.model.ShiftCategory.valueOf(
                        o.getString("category")
                    ),
                    shifts = o.getInt("shifts"),
                    hours = o.getDouble("hours")
                )
            }
            CachedStats(
                result = result,
                categories = categories,
                currency = prefs.getString(KEY_CURRENCY, "₽") ?: "₽",
                timestamp = prefs.getLong(KEY_TIMESTAMP, 0L),
                profileId = prefs.getLong(KEY_PROFILE_ID, NO_PROFILE_ID)
            )
        }.getOrNull()
    }

    fun write(
        context: Context,
        profileId: Long,
        stats: StatsResult,
        categories: List<CategoryStat>,
        currency: String
    ) {
        val s = JSONObject()
            .put("totalHours", stats.totalHours)
            .put("totalShifts", stats.totalShifts)
            .put("nightHours", stats.nightHours)
            .put("overtimeHours", stats.overtimeHours)
            .put("basePay", stats.basePay)
            .put("nightPay", stats.nightPay)
            .put("overtimePay", stats.overtimePay)
            .put("grossPay", stats.grossPay)
            .put("tax", stats.tax)
            .put("netPay", stats.netPay)
        val arr = JSONArray()
        categories.forEach { c ->
            arr.put(
                JSONObject()
                    .put("category", c.category.name)
                    .put("shifts", c.shifts)
                    .put("hours", c.hours)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putLong(KEY_TIMESTAMP, System.currentTimeMillis())
            putLong(KEY_PROFILE_ID, profileId)
            putString(KEY_CURRENCY, currency)
            putString(KEY_STATS, s.toString())
            putString(KEY_CATEGORIES, arr.toString())
        }
    }

    /** Полный сброс кэша: данные перестают считаться актуальными до пересчёта. */
    fun invalidate(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { clear() }
    }

    /**
     * Пригоден ли кэш для показа: записан для того же профиля и свеж.
     * Кэш другого профиля и кэш старого формата (без profileId) недействительны.
     */
    internal fun isValidFor(
        cached: CachedStats?,
        profileId: Long,
        today: LocalDate = LocalDate.now(),
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (cached == null || cached.profileId != profileId) return false
        return isFreshAt(cached.timestamp, today, nowMillis, zone)
    }

    /**
     * Свежесть кэша: не старше 6 часов И посчитан на сегодняшнюю дату.
     * Второе условие важно на стыке месяцев: ночью 1-го числа кэш ещё
     * «молодой», но содержит статистику прошлого месяца.
     */
    fun isFresh(cached: CachedStats, today: LocalDate = LocalDate.now()): Boolean =
        isFreshAt(cached.timestamp, today, System.currentTimeMillis(), ZoneId.systemDefault())

    /** Чистая проверка свежести — вынесена для unit-тестов. */
    internal fun isFreshAt(
        timestamp: Long,
        today: LocalDate,
        nowMillis: Long,
        zone: ZoneId
    ): Boolean {
        if (timestamp <= 0L) return false
        val cachedDate = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
        return nowMillis - timestamp < STALE_MS && cachedDate == today
    }
}
