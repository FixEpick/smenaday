package com.smenaday.app.ui.feature.calendar

import com.smenaday.app.core.domain.DayPlan
import com.smenaday.app.core.domain.EffectiveDay
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.domain.DayEntry
import com.smenaday.app.core.model.domain.Note
import com.smenaday.app.core.model.domain.Profile
import com.smenaday.app.core.model.domain.Reminder
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType
import java.time.LocalDate
import java.time.YearMonth

data class CalendarUiState(
    val isLoading: Boolean = true,
    val month: YearMonth? = null,
    /** Смена на сегодня (идёт сейчас или запланирована на сегодня). */
    val currentShift: EffectiveDay? = null,
    /** Идёт ли сегодняшняя смена прямо сейчас. */
    val currentShiftRunning: Boolean = false,
    /** Следующая рабочая смена после сегодняшней. */
    val nextShift: EffectiveDay? = null,
    val overlayName: String? = null,
    val overlayCurrentShift: EffectiveDay? = null,
    val overlayCurrentShiftRunning: Boolean = false,
    val overlayNextShift: EffectiveDay? = null
)

/** Кэш доменных данных для построения сетки месяца. */
data class CalendarCache(
    val profile: Profile,
    val pattern: ShiftPattern,
    val shiftTypes: List<ShiftType>,
    val overrides: List<DayEntry>,
    val notes: Map<LocalDate, List<Note>> = emptyMap(),
    val reminderDates: Set<LocalDate> = emptySet()
)

data class DayCell(
    val date: LocalDate,
    val dayOfMonth: Int,
    val effective: EffectiveDay?,
    val isToday: Boolean,
    val isWeekend: Boolean,
    val inCurrentMonth: Boolean,
    val hasNotes: Boolean = false,
    val hasReminders: Boolean = false,
    val colorHex: String? = null,
    val overlayColorHex: String? = null,
    /** Количество рабочих слотов дня (бейдж рисуется, если > 1). */
    val slotCount: Int = 0
)

/** Один слот в шторке дня: вычисленный EffectiveDay + исходная запись day_entries. */
data class DaySlot(
    val effective: EffectiveDay,
    val entry: DayEntry?
)

/** Состояние нижнего меню для выбранного дня. */
data class DaySheetState(
    val date: LocalDate,
    val plan: DayPlan,
    val slots: List<DaySlot>,
    val notes: List<Note>,
    val reminders: List<Reminder> = emptyList(),
    /** Категория по циклу паттерна (без учёта entries). */
    val cycleCategory: ShiftCategory? = null,
    /** Символ валюты профиля — для подсказки «По умолчанию: …» в поле оплаты. */
    val currencySymbol: String = "₽"
) {
    /** Есть ли у дня ручные слоты (иначе показывается слот из цикла). */
    val hasEntries: Boolean get() = slots.any { it.entry != null }
}

/** Ключ LRU-кэша сеток месяцев. [today] входит в ключ: иначе процесс,
 *  проживший ночь, отдаёт из кэша подсветку вчерашнего дня. */
internal data class MonthCellsKey(
    val cache: CalendarCache,
    val overlay: CalendarCache?,
    val month: YearMonth,
    val today: LocalDate
)
