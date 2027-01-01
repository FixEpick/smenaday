package com.smenaday.app.core.model.domain

/**
 * Завершённая сессия таймера для расчёта «план / факт» в статистике.
 * [plannedMinutes] и [workedMinutes] — уже с учётом перерыва/пауз.
 */
data class CompletedSession(
    val dateUtc: Long,
    val shiftTypeId: Long?,
    val entryId: Long?,
    val plannedMinutes: Int,
    val workedMinutes: Int
)
