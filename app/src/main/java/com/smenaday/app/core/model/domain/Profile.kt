package com.smenaday.app.core.model.domain

import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.TaxDisplayMode

data class Profile(
    val id: Long = 0,
    val externalId: String,
    val name: String,
    val isOwn: Boolean,
    val color: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deviceId: String
)

data class ProfileSettings(
    val currencySymbol: String,
    val taxPercent: Double,
    val taxDisplayMode: TaxDisplayMode,
    val hourPrecision: HourPrecision,
    val nightIntervalStart: String,
    val nightIntervalEnd: String,
    val payMode: PayMode = PayMode.BY_SHIFT,
    val monthlySalary: Double = 0.0,
    /** ID типов смен через запятую, входящих в расчёт месячного оклада. */
    val salaryShiftTypeIds: String = ""
)
