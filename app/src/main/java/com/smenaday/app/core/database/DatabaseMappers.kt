package com.smenaday.app.core.database

import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.model.domain.DayEntry
import com.smenaday.app.core.model.domain.ShiftPattern
import com.smenaday.app.core.model.domain.ShiftType

/**
 * Общие мапперы entity → domain для переиспользования между фичами
 * (таймер смены, будильники и т.п.). Правило одно и то же — поля 1:1.
 */
internal fun ShiftPatternEntity.toDomain(): ShiftPattern = ShiftPattern(
    id = id,
    profileId = profileId,
    anchorDateUtc = anchorDateUtc,
    cycleLength = cycleLength,
    sequence = sequence,
    startDateUtc = startDateUtc
)

internal fun ShiftTypeEntity.toDomain(): ShiftType = ShiftType(
    id = id,
    profileId = profileId,
    category = category,
    displayName = displayName,
    color = color,
    defaultStartTime = defaultStartTime,
    defaultEndTime = defaultEndTime,
    payMethod = payMethod,
    payAmount = payAmount,
    salaryNormHoursMonth = salaryNormHoursMonth,
    nightBonusType = nightBonusType,
    nightBonusValue = nightBonusValue,
    alarmMinutesBefore = alarmMinutesBefore,
    isPaid = isPaid,
    paidFixedPerDay = paidFixedPerDay,
    isFullNightShift = isFullNightShift,
    isSalaryDerived = isSalaryDerived,
    defaultBreakMinutes = defaultBreakMinutes
)

internal fun DayEntryEntity.toDomain(): DayEntry = DayEntry(
    id = id,
    profileId = profileId,
    dateUtc = dateUtc,
    sortOrder = sortOrder,
    shiftTypeId = shiftTypeId,
    customStartTime = customStartTime,
    customEndTime = customEndTime,
    manualAlarmTime = manualAlarmTime,
    customPayAmount = customPayAmount,
    breakMinutes = breakMinutes
)
