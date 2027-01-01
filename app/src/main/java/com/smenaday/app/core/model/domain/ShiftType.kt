package com.smenaday.app.core.model.domain

import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory

data class ShiftType(
    val id: Long = 0,
    val profileId: Long,
    val category: ShiftCategory,
    val displayName: String,
    val color: String,
    val defaultStartTime: String?,
    val defaultEndTime: String?,
    val payMethod: PayMethod,
    val payAmount: Double?,
    val salaryNormHoursMonth: Int?,
    val nightBonusType: NightBonusType,
    val nightBonusValue: Double?,
    val alarmMinutesBefore: Int,
    val isPaid: Boolean,
    val paidFixedPerDay: Boolean,
    /** Считать всю смену ночной (все часы идут в ночные). */
    val isFullNightShift: Boolean = false,
    /** Цена смены считается от оклада за месяц. */
    val isSalaryDerived: Boolean = false,
    /** Перерыв по умолчанию для данного типа смены, в минутах. */
    val defaultBreakMinutes: Int = 0
)

data class ShiftPattern(
    val id: Long = 0,
    val profileId: Long,
    val anchorDateUtc: Long,
    val cycleLength: Int,
    val sequence: String,
    /** Дата начала графика (UTC millis). 0 — без ограничения (легаси). */
    val startDateUtc: Long = 0
)
