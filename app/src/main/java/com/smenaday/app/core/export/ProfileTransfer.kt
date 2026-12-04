package com.smenaday.app.core.export

import android.content.Context
import android.util.Base64
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.DayOverrideEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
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

    /** Максимальная длина Base64-payload для QR (чтобы кодировался надёжно). */
    private const val QR_PAYLOAD_LIMIT = 1800

    // ---------- Export ----------

    /** JSON профиля для записи в файл. */
    suspend fun exportJson(context: Context): String {
        val db = AppDatabase.getInstance(context)
        val profile = db.profileDao().getAll().first().firstOrNull()
            ?: throw IllegalStateException("No profile")
        return json.encodeToString(ProfileExport.serializer(), buildTransfer(db, profile))
    }

    /** Сжатый Base64-payload для QR-кода. null — данных слишком много для QR. */
    suspend fun exportQrPayload(context: Context): String? {
        val raw = exportJson(context).toByteArray(Charsets.UTF_8)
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
        profile: ProfileEntity
    ): ProfileExport {
        val pid = profile.id
        val settings = db.profileSettingsDao().getByProfileId(pid).first()
        val pattern = db.shiftPatternDao().getByProfileId(pid).first()
        val types = db.shiftTypeDao().getShiftTypes(pid).first()
        val overrides = db.dayOverrideDao().getAllByProfile(pid)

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
                SettingsDto(
                    currencySymbol = it.currencySymbol,
                    taxPercent = it.taxPercent,
                    taxDisplayMode = it.taxDisplayMode,
                    hourPrecision = it.hourPrecision,
                    nightIntervalStart = it.nightIntervalStart,
                    nightIntervalEnd = it.nightIntervalEnd
                )
            },
            pattern = pattern?.let {
                PatternDto(
                    anchorDateUtc = it.anchorDateUtc,
                    cycleLength = it.cycleLength,
                    sequence = it.sequence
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

        t.settings?.let { s ->
            db.profileSettingsDao().insert(
                ProfileSettingsEntity(
                    profileId = pid,
                    currencySymbol = s.currencySymbol,
                    taxPercent = s.taxPercent,
                    taxDisplayMode = s.taxDisplayMode,
                    hourPrecision = s.hourPrecision,
                    nightIntervalStart = s.nightIntervalStart,
                    nightIntervalEnd = s.nightIntervalEnd
                )
            )
        }
        t.pattern?.let { p ->
            db.shiftPatternDao().insert(
                ShiftPatternEntity(
                    profileId = pid,
                    anchorDateUtc = p.anchorDateUtc,
                    cycleLength = p.cycleLength,
                    sequence = p.sequence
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
                    paidFixedPerDay = dto.paidFixedPerDay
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
                    manualAlarmTime = o.manualAlarmTime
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
        paidFixedPerDay = paidFixedPerDay
    )

    private fun DayOverrideEntity.toDto(typeIndex: Map<Long, Int>) = OverrideDto(
        dateUtc = dateUtc,
        shiftTypeIndex = typeIndex[shiftTypeId],
        customStartTime = customStartTime,
        customEndTime = customEndTime,
        manualAlarmTime = manualAlarmTime
    )
}
