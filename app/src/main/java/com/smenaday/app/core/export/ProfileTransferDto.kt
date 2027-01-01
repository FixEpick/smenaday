package com.smenaday.app.core.export

import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.TaxDisplayMode
import kotlinx.serialization.Serializable

/**
 * DTO для экспорта/импорта профиля.
 * Заметки (Note) и напоминания НЕ экспортируются — они личные.
 * ID записей не переносятся: при импорте генерируются новые,
 * связи entry -> shiftType хранятся как индекс в [ProfileExport.shiftTypes].
 * Несколько записей на одну дату — это слоты одного дня (sortOrder).
 * Старые JSON с одним override на день читаются как один entry с sortOrder = 0.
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
    val nightIntervalEnd: String,
    val payMode: PayMode = PayMode.BY_SHIFT,
    val monthlySalary: Double = 0.0,
    /** Категории смен, входящих в оклад (ID типов при импорте генерируются заново). */
    val salaryShiftCategories: List<ShiftCategory> = emptyList()
)

@Serializable
data class PatternDto(
    val anchorDateUtc: Long,
    val cycleLength: Int,
    val sequence: String,
    val startDateUtc: Long = 0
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
    val paidFixedPerDay: Boolean,
    val isFullNightShift: Boolean = false,
    val isSalaryDerived: Boolean = false,
    val defaultBreakMinutes: Int = 0
)

@Serializable
data class OverrideDto(
    val dateUtc: Long,
    /** Индекс типа смены в [ProfileExport.shiftTypes] (null — нет привязки). */
    val shiftTypeIndex: Int?,
    val customStartTime: String?,
    val customEndTime: String?,
    val manualAlarmTime: String?,
    val customPayAmount: Double? = null,
    val breakMinutes: Int? = null,
    /** Порядок слота внутри дня (старые файлы — 0). */
    val sortOrder: Int = 0
)

// ---------- Полный бэкап БД (все таблицы, все профили) ----------

@Serializable
data class FullBackupDto(
    val version: Int = 1,
    val exportedAt: Long,
    val profiles: List<BackupProfileDto> = emptyList(),
    /**
     * История завершённых сессий таймера (таблица session_history).
     * Поле optional: старые бэкапы без него читаются как пустая история.
     */
    val sessionHistory: List<BackupSessionDto> = emptyList()
)

@Serializable
data class BackupProfileDto(
    val id: Long,
    val externalId: String,
    val name: String,
    val isOwn: Boolean,
    val color: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deviceId: String,
    val settings: BackupSettingsDto? = null,
    val pattern: BackupPatternDto? = null,
    val shiftTypes: List<BackupShiftTypeDto> = emptyList(),
    val overrides: List<BackupOverrideDto> = emptyList(),
    val notes: List<BackupNoteDto> = emptyList(),
    val reminders: List<BackupReminderDto> = emptyList()
)

@Serializable
data class BackupSettingsDto(
    val currencySymbol: String,
    val taxPercent: Double,
    val taxDisplayMode: TaxDisplayMode,
    val hourPrecision: HourPrecision,
    val nightIntervalStart: String,
    val nightIntervalEnd: String,
    val payMode: PayMode = PayMode.BY_SHIFT,
    val monthlySalary: Double = 0.0,
    val salaryShiftTypeIds: String = ""
)

@Serializable
data class BackupPatternDto(
    val anchorDateUtc: Long,
    val cycleLength: Int,
    val sequence: String,
    val startDateUtc: Long = 0
)

@Serializable
data class BackupShiftTypeDto(
    val id: Long,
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
    val isFullNightShift: Boolean = false,
    val isSalaryDerived: Boolean = false,
    val defaultBreakMinutes: Int = 0
)

@Serializable
data class BackupOverrideDto(
    val id: Long,
    val dateUtc: Long,
    val shiftTypeId: Long,
    val customStartTime: String?,
    val customEndTime: String?,
    val manualAlarmTime: String?,
    val customPayAmount: Double? = null,
    val breakMinutes: Int? = null,
    /** Порядок слота внутри дня (старые бэкапы — 0). */
    val sortOrder: Int = 0
)

@Serializable
data class BackupNoteDto(
    val id: Long,
    val dateUtc: Long,
    val position: Int,
    val text: String,
    val isYearlyRecurring: Boolean = false
)

@Serializable
data class BackupReminderDto(
    val id: Long,
    val dateUtc: Long,
    val timeOfDay: String,
    val message: String,
    val isEnabled: Boolean
)

/**
 * История завершённой сессии таймера (строка таблицы session_history).
 *
 * Все поля переносятся без пересчёта. [shiftTypeId] и [entryId] — исторические
 * ссылки без внешних ключей: они могут указывать на уже удалённые тип/слот
 * и восстанавливаются как есть. [id] = 0 — при импорте сгенерировать новый.
 */
@Serializable
data class BackupSessionDto(
    val id: Long = 0,
    val profileId: Long,
    val dateUtc: Long,
    val shiftTypeId: Long? = null,
    val entryId: Long? = null,
    val startedAt: Long,
    val endedAt: Long,
    val pausedTotalMs: Long = 0L,
    val breakMinutes: Int = 0,
    val plannedMinutes: Int = 0,
    val workedMinutes: Int = 0
)
