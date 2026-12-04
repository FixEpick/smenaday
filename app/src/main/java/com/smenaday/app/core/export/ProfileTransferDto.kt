package com.smenaday.app.core.export

import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.TaxDisplayMode
import kotlinx.serialization.Serializable

/**
 * DTO для экспорта/импорта профиля.
 * Заметки (Note) и напоминания НЕ экспортируются — они личные.
 * ID записей не переносятся: при импорте генерируются новые,
 * связи override -> shiftType хранятся как индекс в [ProfileExport.shiftTypes].
 */
@Serializable
data class ProfileExport(
    val version: Int = 1,
    val exportedAt: Long,
    val profile: ProfileDto,
    val settings: SettingsDto? = null,
    val pattern: PatternDto? = null,
    val shiftTypes: List<ShiftTypeDto> = emptyList(),
    val overrides: List<OverrideDto> = emptyList()
)

@Serializable
data class ProfileDto(
    val externalId: String,
    val name: String,
    val isOwn: Boolean,
    val color: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deviceId: String
)

@Serializable
data class SettingsDto(
    val currencySymbol: String,
    val taxPercent: Double,
    val taxDisplayMode: TaxDisplayMode,
    val hourPrecision: HourPrecision,
    val nightIntervalStart: String,
    val nightIntervalEnd: String
)

@Serializable
data class PatternDto(
    val anchorDateUtc: Long,
    val cycleLength: Int,
    val sequence: String
)

@Serializable
data class ShiftTypeDto(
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
    val paidFixedPerDay: Boolean
)

@Serializable
data class OverrideDto(
    val dateUtc: Long,
    /** Индекс типа смены в [ProfileExport.shiftTypes] (null — нет привязки). */
    val shiftTypeIndex: Int?,
    val customStartTime: String?,
    val customEndTime: String?,
    val manualAlarmTime: String?
)
