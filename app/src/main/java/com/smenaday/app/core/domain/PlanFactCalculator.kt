package com.smenaday.app.core.domain

import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.CompletedSession
import com.smenaday.app.core.model.domain.DayOverride
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import java.time.LocalDate

/** План/факт по одной категории смен. */
data class PlanFactCategory(
    val category: ShiftCategory,
    val displayName: String,
    val planHours: Double,
    val factHours: Double
)

/** Сравнение запланированных и фактически отработанных часов/дней за период. */
data class PlanFactStats(
    val planHours: Double = 0.0,
    val factHours: Double = 0.0,
    val planDays: Int = 0,
    val factDays: Int = 0,
    val categories: List<PlanFactCategory> = emptyList()
) {
    val deltaHours: Double get() = factHours - planHours
    val deltaDays: Int get() = factDays - planDays
}

/**
 * Сравнение плана и факта за период.
 *
 * План берётся из [ShiftCalculator.getDayPlan] (цикл + day_entries). Для слота,
 * по которому есть завершённая сессия таймера, используется зафиксированный
 * в истории плановый объём [CompletedSession.plannedMinutes] — чтобы фактические
 * часы, записанные в day_entries, не заменяли план.
 *
 * Факт: если на дату есть завершённые сессии — сумма их [CompletedSession.workedMinutes];
 * если сессий нет — fallback «факт = план», чтобы старые данные не обнулялись.
 */
internal object PlanFactCalculator {

    fun calculate(
        period: StatsPeriod,
        profileId: Long,
        shiftTypes: List<ShiftType>,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        sessions: List<CompletedSession>
    ): PlanFactStats {
        val sessionsByDate = sessions.groupBy { it.dateUtc }
        val typeById = shiftTypes.associateBy { it.id }
        val totals = PlanFactTotals()

        var date = period.startDate
        while (date.isBefore(period.endDateExclusive)) {
            val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
            val day = dayPlanFact(
                date = date,
                profileId = profileId,
                pattern = pattern,
                overrides = overrides,
                shiftTypes = shiftTypes,
                typeById = typeById,
                sessions = sessionsByDate[dateUtc].orEmpty()
            )
            totals.add(day)
            date = date.plusDays(1)
        }

        return totals.toStats(shiftTypes)
    }

    /** План и факт по одному дню периода. */
    private data class DayPlanFact(
        val hasPlan: Boolean,
        val hasSessions: Boolean,
        val planMinutes: Long,
        val factMinutes: Long,
        val planByCategory: Map<ShiftCategory, Long>,
        val factByCategory: Map<ShiftCategory, Long>
    )

    /** Накопитель итогов «план / факт» по дням периода. */
    private class PlanFactTotals {
        private val planByCategory = mutableMapOf<ShiftCategory, Long>()
        private val factByCategory = mutableMapOf<ShiftCategory, Long>()
        private var planMinutes = 0L
        private var factMinutes = 0L
        private var planDays = 0
        private var factDays = 0

        fun add(day: DayPlanFact) {
            planMinutes += day.planMinutes
            factMinutes += day.factMinutes
            day.planByCategory.forEach { (category, minutes) ->
                planByCategory[category] = (planByCategory[category] ?: 0L) + minutes
            }
            day.factByCategory.forEach { (category, minutes) ->
                factByCategory[category] = (factByCategory[category] ?: 0L) + minutes
            }
            if (day.hasPlan) {
                planDays++
                if (!day.hasSessions) factDays++
            }
            if (day.hasSessions && day.factMinutes > 0) factDays++
        }

        fun toStats(shiftTypes: List<ShiftType>): PlanFactStats {
            val categories = ShiftCategory.entries.mapNotNull { category ->
                val plan = planByCategory[category] ?: 0L
                val fact = factByCategory[category] ?: 0L
                if (plan == 0L && fact == 0L) return@mapNotNull null
                val type = shiftTypes.firstOrNull { it.category == category }
                PlanFactCategory(
                    category = category,
                    displayName = type?.displayName ?: category.name,
                    planHours = plan / MINUTES_PER_HOUR,
                    factHours = fact / MINUTES_PER_HOUR
                )
            }
            return PlanFactStats(
                planHours = planMinutes / MINUTES_PER_HOUR,
                factHours = factMinutes / MINUTES_PER_HOUR,
                planDays = planDays,
                factDays = factDays,
                categories = categories
            )
        }
    }

    private fun dayPlanFact(
        date: LocalDate,
        profileId: Long,
        pattern: ShiftPattern,
        overrides: List<DayOverride>,
        shiftTypes: List<ShiftType>,
        typeById: Map<Long, ShiftType>,
        sessions: List<CompletedSession>
    ): DayPlanFact {
        val plan = ShiftCalculator.getDayPlan(
            profileId = profileId,
            date = date,
            pattern = pattern,
            overrides = overrides,
            shiftTypes = shiftTypes
        )
        val workingEntries = plan.workingEntries.filter { it.shiftTypeId in typeById }
        val matchedIndexes = mutableSetOf<Int>()
        val categoryBySessionIndex = mutableMapOf<Int, ShiftCategory>()
        val planByCategory = mutableMapOf<ShiftCategory, Long>()
        var planMinutes = 0L

        for (effective in workingEntries) {
            val matched = matchingSessions(effective, sessions, matchedIndexes)
            matched.forEach { (index, _) ->
                matchedIndexes += index
                categoryBySessionIndex[index] = effective.category
            }
            val plannedSnapshot = matched.firstOrNull()?.value?.plannedMinutes ?: 0
            val slotPlan = if (plannedSnapshot > 0) {
                plannedSnapshot.toLong()
            } else {
                effective.workingMinutes()
            }
            planMinutes += slotPlan
            planByCategory[effective.category] =
                (planByCategory[effective.category] ?: 0L) + slotPlan
        }

        val factByCategory = mutableMapOf<ShiftCategory, Long>()
        val factMinutes = if (sessions.isEmpty()) {
            // Fallback для старых данных: план = факт
            planByCategory.forEach { (category, minutes) ->
                factByCategory[category] = minutes
            }
            planMinutes
        } else {
            sumSessionMinutes(sessions, categoryBySessionIndex, typeById, factByCategory)
        }

        return DayPlanFact(
            hasPlan = workingEntries.isNotEmpty(),
            hasSessions = sessions.isNotEmpty(),
            planMinutes = planMinutes,
            factMinutes = factMinutes,
            planByCategory = planByCategory,
            factByCategory = factByCategory
        )
    }

    /** Сессии, относящиеся к слоту [effective] и ещё не распределённые по слотам. */
    private fun matchingSessions(
        effective: EffectiveDay,
        sessions: List<CompletedSession>,
        matchedIndexes: Set<Int>
    ): List<IndexedValue<CompletedSession>> =
        sessions.withIndex().filter { (index, session) ->
            index !in matchedIndexes && when {
                effective.entryId != null -> session.entryId == effective.entryId
                else -> session.entryId == null &&
                    (session.shiftTypeId == null ||
                        session.shiftTypeId == effective.shiftTypeId)
            }
        }

    private fun sumSessionMinutes(
        sessions: List<CompletedSession>,
        categoryBySessionIndex: Map<Int, ShiftCategory>,
        typeById: Map<Long, ShiftType>,
        factByCategory: MutableMap<ShiftCategory, Long>
    ): Long {
        var total = 0L
        sessions.forEachIndexed { index, session ->
            val category = categoryBySessionIndex[index]
                ?: session.shiftTypeId?.let { typeById[it]?.category }
            if (category != null) {
                val minutes = session.workedMinutes.toLong().coerceAtLeast(0L)
                total += minutes
                factByCategory[category] = (factByCategory[category] ?: 0L) + minutes
            }
        }
        return total
    }

    private const val MINUTES_PER_HOUR = 60.0
}
