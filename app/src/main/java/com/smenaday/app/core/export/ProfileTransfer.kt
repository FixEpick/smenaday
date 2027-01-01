package com.smenaday.app.core.export

import android.content.Context
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.core.alarm.NotificationHelper
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.datastore.activeProfileFlow
import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.reminder.ReminderScheduler
import com.smenaday.app.core.timer.ClockOutReminder
import com.smenaday.app.core.timer.SessionNotifier
import com.smenaday.app.core.util.runSyncSteps
import com.smenaday.app.widget.WidgetDataLoader
import com.smenaday.app.widget.WidgetScheduler
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.time.YearMonth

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

    private const val TAG = "ProfileTransfer"

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // ---------- Export ----------

    /** JSON профиля для записи в файл. */
    suspend fun exportJson(context: Context): String {
        val db = AppDatabase.getInstance(context)
        val profile = activeProfileFlow(db.profileDao(), UiSettingsRepository(context)).first()
            ?: throw IllegalStateException("No profile")
        return json.encodeToString(ProfileExport.serializer(), buildTransfer(db, profile))
    }

    /**
     * Сжатый Base64-payload для QR-кода. null — данных слишком много для QR.
     * В QR попадают только настройки, типы смен, цикл и overrides начиная
     * с текущего месяца — исторические больничные/отпуска не нужны для переноса.
     */
    suspend fun exportQrPayload(context: Context): String? {
        val db = AppDatabase.getInstance(context)
        val profile = activeProfileFlow(db.profileDao(), UiSettingsRepository(context)).first()
            ?: throw IllegalStateException("No profile")
        val monthStartUtc = DateTimeConverters.localDateToUtcMillis(
            YearMonth.now().atDay(1)
        )
        val transfer = buildTransfer(db, profile, overridesFromUtc = monthStartUtc)
        return ProfileQrCodec.encode(transfer)
    }

    /**
     * Обратное преобразование: Base64+GZIP payload из QR -> JSON-строка профиля.
     * Поддерживает компактный и старый (полный JSON) форматы. null — не распознан.
     */
    fun decodeQrPayload(payload: String): String? = ProfileQrCodec.decode(payload)

    /**
     * Полный бэкап ВСЕЙ базы данных (все профили + все таблицы:
     * settings, patterns, shift_types, overrides, notes, reminders, session_history).
     * Активная сессия таймера (active_session) в бэкап не входит — это временное
     * состояние, а не история.
     * Возвращает JSON в байтах — для файла бэкапа.
     */
    suspend fun exportFullDatabaseBackup(context: Context): ByteArray =
        exportFullDatabaseBackup(AppDatabase.getInstance(context))

    /** Экспорт для переданной БД (используется в тестах с in-memory базой). */
    internal suspend fun exportFullDatabaseBackup(db: AppDatabase): ByteArray {
        val profiles = db.profileDao().getAll().first()
        val backup = FullBackupDto(
            exportedAt = System.currentTimeMillis(),
            profiles = profiles.map { buildBackupProfile(db, it) },
            // История завершённых сессий всех профилей: значения не пересчитываем
            sessionHistory = profiles.flatMap { p ->
                db.sessionHistoryDao().getAllByProfile(p.id).map { it.toBackupDto() }
            }
        )
        return FullBackupCodec.encode(backup).toByteArray(Charsets.UTF_8)
    }

    /** Сериализуемая копия одного профиля (все его таблицы) — без пересчёта данных. */
    private suspend fun buildBackupProfile(
        db: AppDatabase,
        profile: ProfileEntity
    ): BackupProfileDto {
        val pid = profile.id
        return BackupProfileDto(
            id = pid,
            externalId = profile.externalId,
            name = profile.name,
            isOwn = profile.isOwn,
            color = profile.color,
            createdAt = profile.createdAt,
            updatedAt = profile.updatedAt,
            deviceId = profile.deviceId,
            settings = db.profileSettingsDao().getByProfileId(pid).first()?.toBackupDto(),
            pattern = db.shiftPatternDao().getByProfileId(pid).first()?.toBackupDto(),
            shiftTypes = db.shiftTypeDao().getShiftTypes(pid).first().map { it.toBackupDto() },
            overrides = db.dayEntryDao().getAllByProfile(pid).map { it.toBackupDto() },
            notes = db.noteDao().getNotesInRange(pid, 0L, Long.MAX_VALUE).first()
                .map { it.toBackupDto() },
            reminders = db.reminderDao().getByProfileId(pid).first().map { it.toBackupDto() }
        )
    }

    /**
     * Восстановление полного бэкапа: разбирает и валидирует [FullBackupDto],
     * затем атомарно заменяет ВСЮ базу (delete + insert с теми же ID) в одной
     * транзакции. При ошибке транзакция откатывается — старая БД не пострадает.
     *
     * После успешного восстановления синхронизируются системные компоненты:
     * уведомление таймера и напоминание clock-out отменяются, нормализуется
     * activeProfileId/overlayProfileId, пересчитываются будильники, напоминания
     * и виджет. Активная сессия таймера НЕ восстанавливается (временное состояние).
     */
    suspend fun importFullDatabaseBackup(
        context: Context,
        jsonText: String
    ): ImportResult {
        val appContext = context.applicationContext
        val db = AppDatabase.getInstance(appContext)
        val result = importFullDatabaseBackup(db, jsonText)
        if (result is ImportResult.Success) {
            syncAfterRestore(appContext, db)
        }
        return result
    }

    /** Восстановление в переданную БД без системной синхронизации (для тестов). */
    internal suspend fun importFullDatabaseBackup(
        db: AppDatabase,
        jsonText: String
    ): ImportResult = when (val decoded = FullBackupCodec.decode(jsonText)) {
        is FullBackupDecode.Failure -> ImportResult.Failure(decoded.message)
        is FullBackupDecode.Success -> importValidatedBackup(db, decoded.backup)
    }

    /** Валидация (до удаления данных) + атомарное восстановление в транзакции. */
    private suspend fun importValidatedBackup(
        db: AppDatabase,
        backup: FullBackupDto
    ): ImportResult {
        // Валидация ДО удаления старых данных: при ошибке БД не меняется
        val error = FullBackupCodec.validate(backup)
        error?.let { return ImportResult.Failure(it) }
        return try {
            db.withTransaction { FullBackupRestore.restore(db, backup) }
            ImportResult.Success(
                profileName = backup.profiles.firstOrNull()?.name ?: "",
                replaced = true
            )
        } catch (t: Throwable) {
            ImportResult.Failure(t.message ?: "Restore failed")
        }
    }

    /**
     * Синхронизация системных компонентов после успешного восстановления.
     * Каждый шаг изолирован: сбой одного (например, обновления виджета)
     * не мешает остальным. Активная сессия удалена, поэтому снимаются её
     * уведомление, уведомления будильника/clock-out и напоминание clock-out.
     * Порядок важен: кэш виджета обновляется до запуска обновления виджета.
     */
    private suspend fun syncAfterRestore(context: Context, db: AppDatabase) {
        val steps: List<Pair<String, suspend () -> Unit>> = listOf(
            "session_notifier" to { SessionNotifier.cancel(context) },
            "shift_notifications" to { NotificationHelper.cancelShiftAlerts(context) },
            "clock_out_reminder" to { ClockOutReminder.cancel(context) },
            "profile_selection" to { normalizeProfileSelection(context, db) },
            "alarm" to { AlarmScheduler.scheduleNextAlarm(context) },
            "reminders" to { ReminderScheduler.scheduleAll(context) },
            // refreshStatsCache сначала инвалидирует прежний кэш, затем пересчитывает:
            // при ошибке устаревшие данные не останутся пригодными для показа.
            "widget_cache" to {
                if (!WidgetDataLoader.refreshStatsCache(context)) {
                    error("widget cache not refreshed")
                }
            },
            "widget_schedule" to { WidgetScheduler.scheduleNow(context) }
        )
        runSyncSteps(steps) { name, t ->
            android.util.Log.w(TAG, "restore: шаг '$name' не выполнен", t)
        }
    }

    /** activeProfileId/overlayProfileId не должны ссылаться на удалённые профили. */
    private suspend fun normalizeProfileSelection(context: Context, db: AppDatabase) {
        val ids = db.profileDao().getAll().first().map { it.id }
        val repository = UiSettingsRepository(context)
        val settings = repository.settings.first()
        val active = settings.activeProfileId
        if (active != null && (active !in ids)) {
            repository.setActiveProfileId(ids.firstOrNull())
        }
        val overlay = settings.overlayProfileId
        if (overlay != null && (overlay !in ids)) {
            repository.setOverlayProfileId(null)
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
        val overrides = db.dayEntryDao().getAllByProfile(pid)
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
                    isSalaryDerived = dto.isSalaryDerived,
                    defaultBreakMinutes = dto.defaultBreakMinutes
                )
            )
        }
        t.overrides.forEach { o ->
            val typeId = o.shiftTypeIndex?.let { newTypeIds.getOrNull(it) } ?: return@forEach
            db.dayEntryDao().insert(
                DayEntryEntity(
                    profileId = pid,
                    dateUtc = o.dateUtc,
                    sortOrder = o.sortOrder,
                    shiftTypeId = typeId,
                    customStartTime = o.customStartTime,
                    customEndTime = o.customEndTime,
                    manualAlarmTime = o.manualAlarmTime,
                    customPayAmount = o.customPayAmount,
                    breakMinutes = o.breakMinutes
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
        isSalaryDerived = isSalaryDerived,
        defaultBreakMinutes = defaultBreakMinutes
    )

    private fun DayEntryEntity.toDto(typeIndex: Map<Long, Int>) = OverrideDto(
        dateUtc = dateUtc,
        shiftTypeIndex = typeIndex[shiftTypeId],
        customStartTime = customStartTime,
        customEndTime = customEndTime,
        manualAlarmTime = manualAlarmTime,
        customPayAmount = customPayAmount,
        breakMinutes = breakMinutes,
        sortOrder = sortOrder
    )

}
