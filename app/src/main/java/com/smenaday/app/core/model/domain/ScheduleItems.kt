package com.smenaday.app.core.model.domain

data class DayOverride(
    val id: Long = 0,
    val profileId: Long,
    val dateUtc: Long,
    val shiftTypeId: Long,
    val customStartTime: String?,
    val customEndTime: String?,
    val manualAlarmTime: String?,
    /** Своя оплата за этот день (null — стандартная ставка типа смены). */
    val customPayAmount: Double? = null,
    /** Перерыв на этот день в минутах (null — брать defaultBreakMinutes из типа смены). */
    val breakMinutes: Int? = null
)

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
