package com.smenaday.app.core.export

import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.database.entity.NoteEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ReminderEntity
import com.smenaday.app.core.database.entity.SessionHistoryEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity

/**
 * Мапперы entity -> DTO полного бэкапа ([FullBackupDto]).
 * Поля переносятся 1:1, без пересчёта исторических значений.
 */

internal fun ProfileSettingsEntity.toBackupDto() = BackupSettingsDto(
    currencySymbol = currencySymbol,
    taxPercent = taxPercent,
    taxDisplayMode = taxDisplayMode,
    hourPrecision = hourPrecision,
    nightIntervalStart = nightIntervalStart,
    nightIntervalEnd = nightIntervalEnd,
    payMode = payMode,
    monthlySalary = monthlySalary,
    salaryShiftTypeIds = salaryShiftTypeIds
)

internal fun ShiftPatternEntity.toBackupDto() = BackupPatternDto(
    anchorDateUtc = anchorDateUtc,
    cycleLength = cycleLength,
    sequence = sequence,
    startDateUtc = startDateUtc
)

internal fun ShiftTypeEntity.toBackupDto() = BackupShiftTypeDto(
    id = id,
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

internal fun DayEntryEntity.toBackupDto() = BackupOverrideDto(
    id = id,
    dateUtc = dateUtc,
    shiftTypeId = shiftTypeId,
    customStartTime = customStartTime,
    customEndTime = customEndTime,
    manualAlarmTime = manualAlarmTime,
    customPayAmount = customPayAmount,
    breakMinutes = breakMinutes,
    sortOrder = sortOrder
)

internal fun NoteEntity.toBackupDto() = BackupNoteDto(
    id = id,
    dateUtc = dateUtc,
    position = position,
    text = text,
    isYearlyRecurring = isYearlyRecurring
)

internal fun ReminderEntity.toBackupDto() = BackupReminderDto(
    id = id,
    dateUtc = dateUtc,
    timeOfDay = timeOfDay,
    message = message,
    isEnabled = isEnabled
)

internal fun SessionHistoryEntity.toBackupDto() = BackupSessionDto(
    id = id,
    profileId = profileId,
    dateUtc = dateUtc,
    shiftTypeId = shiftTypeId,
    entryId = entryId,
    startedAt = startedAt,
    endedAt = endedAt,
    pausedTotalMs = pausedTotalMs,
    breakMinutes = breakMinutes,
    plannedMinutes = plannedMinutes,
    workedMinutes = workedMinutes
)
