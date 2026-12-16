package com.smenaday.app.core.export

import android.content.Context
import android.util.Base64
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.DayOverrideEntity
import com.smenaday.app.core.database.entity.NoteEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ReminderEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.domain.DateTimeConverters
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.YearMonth
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Результат импорта профиля. */
sealed interface ImportResult {
    /** Профон с таким externalId уже существует — нужно решение пользователя. */
    data class Conflict(val existingName: String) : ImportResult

    data class Success(val profileName: String, val replaced: Boolean) : ImportResult

    data class Failure(val message: String) : ImportResult
}

enum class ImportMode { UPDATE, ADD_AS_NEW }

/**
 * Экспорт/импорт профиля (JSON) и подготовка данных для QR-кода.
 * Заметки и напоминания не переносятся.
 */
object ProfileTransfer {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Компактный JSON для QR-payload — меньше байт до сжатия. */
    private val compactJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Максимальная длина Base64-payload для QR (чтобы кодировался надёжно). */
    private const val QR_PAYLOAD_LIMIT = 1000

    // ---------- Export ----------

    /** JSON профиля для записи в файл. */
    suspend fun exportJson(context: Context): String {
        val db = AppDatabase.getInstance(context)
        val profile = db.profileDao().getAll().first().firstOrNull()
            ?: throw IllegalStateException("No profile")
        return json.encodeToString(ProfileExport.serializer(), buildTransfer(db, profile))
    }

    /**
     * Сжатый Base64-payload для QR-кода. null — данных слишком много для QR.
     * В QR попадают только overrides начиная с текущего месяца —
     * исторические больничные/отпуска не нужны для переноса графика.
     */
    suspend fun exportQrPayload(context: Context): String? {
        val db = AppDatabase.getInstance(context)
        val profile = db.profileDao().getAll().first().firstOrNull()
            ?: throw IllegalStateException("No profile")
        val monthStartUtc = DateTimeConverters.localDateToUtcMillis(
            YearMonth.now().atDay(1)
        )
        val transfer = buildTransfer(db, profile, overridesFromUtc = monthStartUtc)
        val raw = compactJson.encodeToString(
            ProfileExport.serializer(), transfer
        ).toByteArray(Charsets.UTF_8)
        val compressed = ByteArrayOutputStream().use { bos ->
            GZIPOutputStream(bos).use { it.write(raw) }
            bos.toByteArray()
        }
        val payload = Base64.encodeToString(compressed, Base64.NO_WRAP)
        return payload.takeIf { it.length <= QR_PAYLOAD_LIMIT }
    }

    /**
     * Обратное преобразование: Base64+GZIP payload из QR -> JSON-строка профиля.
     * null — payload не распознан.
     */
    fun decodeQrPayload(payload: String): String? {
        return try {
            val compressed = Base64.decode(payload.trim(), Base64.NO_WRAP)
            val raw = GZIPInputStream(ByteArrayInputStream(compressed)).use {
                it.readBytes()
            }
            String(raw, Charsets.UTF_8)
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * Полный бэкап ВСЕЙ базы данных (все профили + все таблицы:
     * settings, patterns, shift_types, overrides, notes, reminders).
     * Возвращает JSON в байтах — для файла бэкапа.
     */
    suspend fun exportFullDatabaseBackup(context: Context): ByteArray {
        val db = AppDatabase.getInstance(context)
        val profiles = db.profileDao().getAll().first()
        val backup = FullBackupDto(
            exportedAt = System.currentTimeMillis(),
            profiles = profiles.map { p ->
                val pid = p.id
                BackupProfileDto(
                    id = pid,
                    externalId = p.externalId,
                    name = p.name,
                    isOwn = p.isOwn,
                    color = p.color,
                    createdAt = p.createdAt,
                    updatedAt = p.updatedAt,
                    deviceId = p.deviceId,
                    settings = db.profileSettingsDao().getByProfileId(pid).first()?.let {
                        BackupSettingsDto(
                            currencySymbol = it.currencySymbol,
                            taxPercent = it.taxPercent,
                            taxDisplayMode = it.taxDisplayMode,
                            hourPrecision = it.hourPrecision,
                            nightIntervalStart = it.nightIntervalStart,
                            nightIntervalEnd = it.nightIntervalEnd,
                            payMode = it.payMode,
                            monthlySalary = it.monthlySalary,
                            salaryShiftTypeIds = it.salaryShiftTypeIds
                        )
                    },
                    pattern = db.shiftPatternDao().getByProfileId(pid).first()?.let {
                        BackupPatternDto(
                            anchorDateUtc = it.anchorDateUtc,
                            cycleLength = it.cycleLength,
                            sequence = it.sequence,
                            startDateUtc = it.startDateUtc
                        )
                    },
                    shiftTypes = db.shiftTypeDao().getShiftTypes(pid).first().map {
                        BackupShiftTypeDto(
                            id = it.id,
                            category = it.category,
                            displayName = it.displayName,
                            color = it.color,
                            defaultStartTime = it.defaultStartTime,
                            defaultEndTime = it.defaultEndTime,
                            payMethod = it.payMethod,
                            payAmount = it.payAmount,
                            salaryNormHoursMonth = it.salaryNormHoursMonth,
                            nightBonusType = it.nightBonusType,
                            nightBonusValue = it.nightBonusValue,
                            alarmMinutesBefore = it.alarmMinutesBefore,
                            isPaid = it.isPaid,
                            paidFixedPerDay = it.paidFixedPerDay,
                            isFullNightShift = it.isFullNightShift,
                            isSalaryDerived = it.isSalaryDerived
                        )
                    },
                    overrides = db.dayOverrideDao().getAllByProfile(pid).map {
                        BackupOverrideDto(
                            id = it.id,
                            dateUtc = it.dateUtc,
                            shiftTypeId = it.shiftTypeId,
                            customStartTime = it.customStartTime,
                            customEndTime = it.customEndTime,
                            manualAlarmTime = it.manualAlarmTime,
                            customPayAmount = it.customPayAmount
                        )
                    },
                    notes = db.noteDao()
                        .getNotesInRange(pid, 0L, Long.MAX_VALUE).first().map {
                            BackupNoteDto(
                                id = it.id,
                                dateUtc = it.dateUtc,
                                position = it.position,
                                text = it.text,
                                isYearlyRecurring = it.isYearlyRecurring
                            )
                        },
                    reminders = db.reminderDao().getByProfileId(pid).first().map {
                        BackupReminderDto(
                            id = it.id,
                            dateUtc = it.dateUtc,
                            timeOfDay = it.timeOfDay,
                            message = it.message,
                            isEnabled = it.isEnabled
                        )
                    }
                )
            }
        )
        return json.encodeToString(FullBackupDto.serializer(), backup)
            .toByteArray(Charsets.UTF_8)
    }

    /**
     * Восстановление полного бэкапа: парсит [FullBackupDto] и атомарно
     * заменяет ВСЮ базу (delete + insert с теми же ID) в одной транзакции.
     * При ошибке транзакция откатывается — старая БД не пострадает.
     */
    suspend fun importFullDatabaseBackup(
        context: Context,
        jsonText: String
    ): ImportResult {
        val backup = try {
            json.decodeFromString(FullBackupDto.serializer(), jsonText)
        } catch (t: Throwable) {
            return ImportResult.Failure("Invalid backup file: ${t.message}")
        }
        if (backup.version > 1) {
            return ImportResult.Failure("Unsupported backup version: ${backup.version}")
        }
        val db = AppDatabase.getInstance(context)
        return try {
            db.withTransaction {
                // Чистим все таблицы (порядок не важен — FK CASCADE)
                db.dayOverrideDao().deleteAll()
                db.noteDao().deleteAll()
                db.reminderDao().deleteAll()
                db.shiftTypeDao().deleteAll()
                db.shiftPatternDao().deleteAll()
                db.profileSettingsDao().deleteAll()
                db.profileDao().deleteAll()

                backup.profiles.forEach { bp ->
                    db.profileDao().insert(
                        ProfileEntity(
                            id = bp.id,
                            externalId = bp.externalId,
                            name = bp.name,
                            isOwn = bp.isOwn,
                            color = bp.color,
                            createdAt = bp.createdAt,
                            updatedAt = bp.updatedAt,
                            deviceId = bp.deviceId
                        )
                    )
                    bp.settings?.let { s ->
                        db.profileSettingsDao().insert(
                            ProfileSettingsEntity(
                                profileId = bp.id,
                                currencySymbol = s.currencySymbol,
                                taxPercent = s.taxPercent,
                                taxDisplayMode = s.taxDisplayMode,
                                hourPrecision = s.hourPrecision,
                                nightIntervalStart = s.nightIntervalStart,
                                nightIntervalEnd = s.nightIntervalEnd,
                                payMode = s.payMode,
                                monthlySalary = s.monthlySalary,
                                salaryShiftTypeIds = s.salaryShiftTypeIds
                            )
                        )
                    }
                    bp.pattern?.let { p ->
                        db.shiftPatternDao().insert(
                            ShiftPatternEntity(
                                id = 0,
                                profileId = bp.id,
                                anchorDateUtc = p.anchorDateUtc,
                                cycleLength = p.cycleLength,
                                sequence = p.sequence,
                                startDateUtc = p.startDateUtc
                            )
                        )
                    }
                    bp.shiftTypes.forEach { t ->
                        db.shiftTypeDao().insert(
                            ShiftTypeEntity(
                                id = t.id,
                                profileId = bp.id,
                                category = t.category,
                                displayName = t.displayName,
                                color = t.color,
                                defaultStartTime = t.defaultStartTime,
                                defaultEndTime = t.defaultEndTime,
                                payMethod = t.payMethod,
                                payAmount = t.payAmount,
                                salaryNormHoursMonth = t.salaryNormHoursMonth,
                                nightBonusType = t.nightBonusType,
                                nightBonusValue = t.nightBonusValue,
                                alarmMinutesBefore = t.alarmMinutesBefore,
                                isPaid = t.isPaid,
                                paidFixedPerDay = t.paidFixedPerDay,
                                isFullNightShift = t.isFullNightShift,
                                isSalaryDerived = t.isSalaryDerived
                            )
                        )
                    }
                    bp.overrides.forEach { o ->
                        db.dayOverrideDao().insert(
                            DayOverrideEntity(
                                id = o.id,
                                profileId = bp.id,
                                dateUtc = o.dateUtc,
                                shiftTypeId = o.shiftTypeId,
                                customStartTime = o.customStartTime,
                                customEndTime = o.customEndTime,
                                manualAlarmTime = o.manualAlarmTime,
                                customPayAmount = o.customPayAmount
                            )
                        )
                    }
                    bp.notes.forEach { n ->
                        db.noteDao().insert(
                            NoteEntity(
                                id = n.id,
                                profileId = bp.id,
                                dateUtc = n.dateUtc,
                                position = n.position,
                                text = n.text,
                                isYearlyRecurring = n.isYearlyRecurring
                            )
                        )
                    }
                    bp.reminders.forEach { r ->
                        db.reminderDao().insert(
                            ReminderEntity(
                                id = r.id,
                                profileId = bp.id,
                                dateUtc = r.dateUtc,
                                timeOfDay = r.timeOfDay,
                                message = r.message,
                                isEnabled = r.isEnabled
                            )
                        )
                    }
                }
            }
            ImportResult.Success(
                profileName = backup.profiles.firstOrNull()?.name ?: "",
                replaced = true
            )
        } catch (t: Throwable) {
            ImportResult.Failure(t.message ?: "Restore failed")
        }
    }

    // ---------- Import ----------

    /**
     * Парсит JSON и импортирует профиль.
     * При [ImportMode.UPDATE] существующий профиль (по externalId) заменяется,
     * при [ImportMode.ADD_AS_NEW] создаётся новый с суффиксом externalId.
     */
    suspend fun importProfile(
        context: Context,
        jsonText: String,
        mode: ImportMode
    ): ImportResult {
        val transfer = try {
            json.decodeFromString(ProfileExport.serializer(), jsonText)
        } catch (t: Throwable) {
            return ImportResult.Failure("Invalid file: ${t.message}")
        }
        if (transfer.version > 1) {
            return ImportResult.Failure("Unsupported version: ${transfer.version}")
        }
        val db = AppDatabase.getInstance(context)
        return try {
            val existing = db.profileDao().getAll().first()
                .firstOrNull { it.externalId == transfer.profile.externalId }
            if (existing != null && mode == ImportMode.UPDATE) {
                replaceProfile(db, transfer, existing.id)
                ImportResult.Success(transfer.profile.name, replaced = true)
            } else {
                insertAsNew(db, transfer, existing != null)
                ImportResult.Success(transfer.profile.name, replaced = false)
            }
        } catch (t: Throwable) {
            ImportResult.Failure(t.message ?: "Import failed")
        }
    }

    /** Проверка конфликта без выполнения импорта (для диалога). */
    suspend fun findConflict(context: Context, jsonText: String): String? {
        val transfer = try {
            json.decodeFromString(ProfileExport.serializer(), jsonText)
        } catch (t: Throwable) {
            return null
        }
        val db = AppDatabase.getInstance(context)
        return db.profileDao().getAll().first()
            .firstOrNull { it.externalId == transfer.profile.externalId }
            ?.name
    }

    // ---------- internals ----------

    private suspend fun buildTransfer(
        db: AppDatabase,
        profile: ProfileEntity,
        overridesFromUtc: Long? = null
    ): ProfileExport {
        val pid = profile.id
        val settings = db.profileSettingsDao().getByProfileId(pid).first()
        val pattern = db.shiftPatternDao().getByProfileId(pid).first()
        val types = db.shiftTypeDao().getShiftTypes(pid).first()
        val overrides = db.dayOverrideDao().getAllByProfile(pid)
            .filter { overridesFromUtc == null || it.dateUtc >= overridesFromUtc }

        // Индекс типа смены в массиве — для связи override -> shiftType
        val typeIndex = types.mapIndexed { i, t -> t.id to i }.toMap()

        return ProfileExport(
            exportedAt = System.currentTimeMillis(),
            profile = ProfileDto(
                externalId = profile.externalId,
                name = profile.name,
                isOwn = profile.isOwn,
                color = profile.color,
                createdAt = profile.createdAt,
                updatedAt = profile.updatedAt,
                deviceId = profile.deviceId
            ),
            settings = settings?.let {
                val idToCategory = types.associate { t -> t.id to t.category }
                val cats = it.salaryShiftTypeIds.split(',')
                    .mapNotNull { id -> id.trim().toLongOrNull()?.let(idToCategory::get) }
                    .distinct()
                SettingsDto(
                    currencySymbol = it.currencySymbol,
                    taxPercent = it.taxPercent,
                    taxDisplayMode = it.taxDisplayMode,
                    hourPrecision = it.hourPrecision,
                    nightIntervalStart = it.nightIntervalStart,
                    nightIntervalEnd = it.nightIntervalEnd,
                    payMode = it.payMode,
                    monthlySalary = it.monthlySalary,
                    salaryShiftCategories = cats
                )
            },
            pattern = pattern?.let {
                PatternDto(
                    anchorDateUtc = it.anchorDateUtc,
                    cycleLength = it.cycleLength,
                    sequence = it.sequence,
                    startDateUtc = it.startDateUtc
                )
            },
            shiftTypes = types.map { it.toDto() },
            overrides = overrides.map { it.toDto(typeIndex) }
        )
    }

    /** UPDATE: удаляем старый профиль (cascade сносит детей) и вставляем заново с тем же id. */
    private suspend fun replaceProfile(
        db: AppDatabase,
        t: ProfileExport,
        existingId: Long
    ) {
        val old = db.profileDao().getAll().first().first { it.id == existingId }
        db.profileDao().delete(old)
        insertProfile(db, t, keepId = existingId)
    }

    /** NEW: вставляем с новым id; externalId делаем уникальным, если конфликтовал. */
    private suspend fun insertAsNew(
        db: AppDatabase,
        t: ProfileExport,
        hadConflict: Boolean
    ) {
        insertProfile(db, t, keepId = null, suffixExternalId = hadConflict)
    }

    private suspend fun insertProfile(
        db: AppDatabase,
        t: ProfileExport,
        keepId: Long?,
        suffixExternalId: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        val profileId = db.profileDao().insert(
            ProfileEntity(
                id = keepId ?: 0,
                externalId = if (suffixExternalId) {
                    "${t.profile.externalId}-imp-$now"
                } else {
                    t.profile.externalId
                },
                name = t.profile.name,
                isOwn = t.profile.isOwn,
                color = t.profile.color,
                createdAt = t.profile.createdAt,
                updatedAt = now,
                deviceId = t.profile.deviceId
            )
        )
        val pid = keepId ?: profileId

        t.pattern?.let { p ->
            db.shiftPatternDao().insert(
                ShiftPatternEntity(
                    profileId = pid,
                    anchorDateUtc = p.anchorDateUtc,
                    cycleLength = p.cycleLength,
                    sequence = p.sequence,
                    startDateUtc = p.startDateUtc
                )
            )
        }
        // Типы смен: индекс в DTO -> новый DB id
        val newTypeIds = t.shiftTypes.map { dto ->
            db.shiftTypeDao().insert(
                ShiftTypeEntity(
                    profileId = pid,
                    category = dto.category,
                    displayName = dto.displayName,
                    color = dto.color,
                    defaultStartTime = dto.defaultStartTime,
                    defaultEndTime = dto.defaultEndTime,
                    payMethod = dto.payMethod,
                    payAmount = dto.payAmount,
                    salaryNormHoursMonth = dto.salaryNormHoursMonth,
                    nightBonusType = dto.nightBonusType,
                    nightBonusValue = dto.nightBonusValue,
                    alarmMinutesBefore = dto.alarmMinutesBefore,
                    isPaid = dto.isPaid,
                    paidFixedPerDay = dto.paidFixedPerDay,
                    isFullNightShift = dto.isFullNightShift,
                    isSalaryDerived = dto.isSalaryDerived
                )
            )
        }
        t.overrides.forEach { o ->
            val typeId = o.shiftTypeIndex?.let { newTypeIds.getOrNull(it) } ?: return@forEach
            db.dayOverrideDao().insert(
                DayOverrideEntity(
                    profileId = pid,
                    dateUtc = o.dateUtc,
                    shiftTypeId = typeId,
                    customStartTime = o.customStartTime,
                    customEndTime = o.customEndTime,
                    manualAlarmTime = o.manualAlarmTime,
                    customPayAmount = o.customPayAmount
                )
            )
        }

        // Настройки — после типов смен: salaryShiftTypeIds восстанавливаем по категориям
        t.settings?.let { s ->
            val newIds = s.salaryShiftCategories.mapNotNull { cat ->
                val idx = t.shiftTypes.indexOfFirst { it.category == cat }
                if (idx >= 0) newTypeIds.getOrNull(idx) else null
            }.joinToString(",") { it.toString() }
            db.profileSettingsDao().insert(
                ProfileSettingsEntity(
                    profileId = pid,
                    currencySymbol = s.currencySymbol,
                    taxPercent = s.taxPercent,
                    taxDisplayMode = s.taxDisplayMode,
                    hourPrecision = s.hourPrecision,
                    nightIntervalStart = s.nightIntervalStart,
                    nightIntervalEnd = s.nightIntervalEnd,
                    payMode = s.payMode,
                    monthlySalary = s.monthlySalary,
                    salaryShiftTypeIds = newIds
                )
            )
        }
    }

    // ---------- mappers ----------

    private fun ShiftTypeEntity.toDto() = ShiftTypeDto(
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
        isSalaryDerived = isSalaryDerived
    )

    private fun DayOverrideEntity.toDto(typeIndex: Map<Long, Int>) = OverrideDto(
        dateUtc = dateUtc,
        shiftTypeIndex = typeIndex[shiftTypeId],
        customStartTime = customStartTime,
        customEndTime = customEndTime,
        manualAlarmTime = manualAlarmTime,
        customPayAmount = customPayAmount
    )
}
