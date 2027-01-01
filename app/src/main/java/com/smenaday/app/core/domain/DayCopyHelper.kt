package com.smenaday.app.core.domain

import com.smenaday.app.core.model.domain.DayEntry
import com.smenaday.app.core.model.domain.ShiftType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Куда копировать слоты дня из шторки «Копировать на…». */
enum class CopyDayTarget {
    /** Следующие 7 дней после исходного (source+1 … source+7). */
    NEXT_7_DAYS,

    /** Текущая неделя исходной даты (понедельник … воскресенье). */
    THIS_WEEK,

    /** Произвольный диапазон дат from…to. */
    DATE_RANGE
}

/**
 * Чистая логика копирования дня: расчёт целевых дат и подготовка слотов.
 * Вынесена из [com.smenaday.app.ui.feature.calendar.CalendarViewModel],
 * чтобы её можно было покрыть unit-тестом без Room и без UI.
 *
 * Правило копирования: копируются ВСЕ слоты дня (day_entries), включая своё
 * время, перерыв, свою оплату и ручной будильник. Если у исходного дня записей
 * нет (день описан только циклом) — материализуем его текущий план ([DayPlan])
 * в слоты-записи со временем по умолчанию типа смены.
 */
object DayCopyHelper {

    /** Максимальная длина произвольного диапазона (защита от «на 10 лет вперёд»). */
    const val MAX_RANGE_DAYS = 366

    /**
     * Целевые даты копирования для режима [target].
     * Исходный день [source] в результат не попадает (на себя не копируем).
     * Для [CopyDayTarget.DATE_RANGE] порядок границ нормализуется, а слишком
     * длинный диапазон обрезается до [MAX_RANGE_DAYS] дней.
     */
    fun targetDates(
        source: LocalDate,
        target: CopyDayTarget,
        from: LocalDate? = null,
        to: LocalDate? = null
    ): List<LocalDate> {
        val dates: List<LocalDate> = when (target) {
            CopyDayTarget.NEXT_7_DAYS -> (1..7).map { source.plusDays(it.toLong()) }
            CopyDayTarget.THIS_WEEK -> {
                val monday = source.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                (0..6).map { monday.plusDays(it.toLong()) }
            }
            CopyDayTarget.DATE_RANGE -> {
                if (from == null || to == null) return emptyList()
                val start = minOf(from, to)
                val end = minOf(maxOf(from, to), start.plusDays((MAX_RANGE_DAYS - 1).toLong()))
                generateSequence(start) { it.plusDays(1) }
                    .takeWhile { !it.isAfter(end) }
                    .toList()
            }
        }
        return dates.filter { it != source }
    }

    /**
     * Слоты-шаблоны для копирования (id = 0, dateUtc = 0 — дата подставится
     * в [materialize]). Приоритет — реальные записи дня; если их нет —
     * материализуем слоты из [plan] по типам смен (для категории без типа
     * ищем тип по категории, иначе слот пропускается).
     */
    fun slotsToCopy(
        profileId: Long,
        sourceEntries: List<DayEntry>,
        plan: DayPlan,
        shiftTypes: List<ShiftType>
    ): List<DayEntry> {
        if (sourceEntries.isNotEmpty()) {
            return sourceEntries
                .sortedWith(compareBy({ it.sortOrder }, { it.id }))
                .map { it.copy(id = 0, profileId = profileId, dateUtc = 0L) }
        }
        return plan.entries.mapIndexedNotNull { index, slot ->
            val typeId = slot.shiftTypeId
                ?: shiftTypes.firstOrNull { it.category == slot.category }?.id
                ?: return@mapIndexedNotNull null
            DayEntry(
                id = 0,
                profileId = profileId,
                dateUtc = 0L,
                sortOrder = index,
                shiftTypeId = typeId,
                customStartTime = null,
                customEndTime = null,
                manualAlarmTime = null,
                customPayAmount = null,
                breakMinutes = null
            )
        }
    }

    /** Слоты-шаблоны с подставленной датой [date] (все поля, кроме даты, сохраняются). */
    fun materialize(slots: List<DayEntry>, date: LocalDate): List<DayEntry> {
        val dateUtc = DateTimeConverters.localDateToUtcMillis(date)
        return slots.map { it.copy(dateUtc = dateUtc) }
    }
}
