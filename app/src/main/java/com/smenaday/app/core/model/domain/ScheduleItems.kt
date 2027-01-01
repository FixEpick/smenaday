package com.smenaday.app.core.model.domain

data class DayEntry(
    val id: Long = 0,
    val profileId: Long,
    val dateUtc: Long,
    /** Порядок слота внутри дня. */
    val sortOrder: Int = 0,
    val shiftTypeId: Long,
    val customStartTime: String?,
    val customEndTime: String?,
    val manualAlarmTime: String?,
    /** Своя оплата за этот слот (null — стандартная ставка типа смены). */
    val customPayAmount: Double? = null,
    /** Перерыв на этот слот в минутах (null — брать defaultBreakMinutes из типа смены). */
    val breakMinutes: Int? = null
)

/** Старое имя модели для обратной совместимости внутри кода и тестов. */
typealias DayOverride = DayEntry

data class Note(
    val id: Long = 0,
    val profileId: Long,
    val dateUtc: Long,
    val position: Int,
    val text: String,
    /** Повторять заметку каждый год (совпадение дня/месяца). */
    val isYearlyRecurring: Boolean = false
)

data class Reminder(
    val id: Long = 0,
    val profileId: Long,
    val dateUtc: Long,
    val timeOfDay: String,
    val message: String,
    val isEnabled: Boolean
)
