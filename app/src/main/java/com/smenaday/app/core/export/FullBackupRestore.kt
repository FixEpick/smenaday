package com.smenaday.app.core.export

import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.database.entity.NoteEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ReminderEntity
import com.smenaday.app.core.database.entity.SessionHistoryEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity

/**
 * Восстановление содержимого БД из [FullBackupDto].
 *
 * Вызывается внутри транзакции ([androidx.room.withTransaction]):
 * любое исключение (FK, UNIQUE, проверка целостности) откатывает всё —
 * старая БД остаётся нетронутой.
 *
 * ID записей сохраняются из бэкапа (кроме shift_patterns.id — он новый),
 * поэтому связи session_history -> профиль/тип/слот остаются прежними.
 * Активная сессия таймера (`active_session`) НЕ восстанавливается.
 */
internal object FullBackupRestore {

    /** Атомарная замена содержимого БД. Вызывается внутри транзакции. */
    suspend fun restore(db: AppDatabase, backup: FullBackupDto) {
        clearRestoredTables(db)
        backup.profiles.forEach { bp -> restoreBackupProfile(db, bp) }
        // История сессий — после профилей (FK profileId). Исторические
        // shiftTypeId/entryId не меняются: FK на них нет.
        restoreSessionHistory(db, backup)
        verifySessionHistory(db, backup)
    }

    /** Очистка всех таблиц перед восстановлением. */
    private suspend fun clearRestoredTables(db: AppDatabase) {
        // История и активная сессия чистятся явно, не полагаясь только на каскад FK.
        // active_session намеренно НЕ восстанавливается — это временное состояние.
        db.sessionHistoryDao().deleteAll()
        db.activeSessionDao().deleteAll()
        // Порядок не важен — FK CASCADE
        db.dayEntryDao().deleteAll()
        db.noteDao().deleteAll()
        db.reminderDao().deleteAll()
        db.shiftTypeDao().deleteAll()
        db.shiftPatternDao().deleteAll()
        db.profileSettingsDao().deleteAll()
        db.profileDao().deleteAll()
    }

    /** Профиль и все его дочерние таблицы. ID сохраняются из бэкапа. */
    private suspend fun restoreBackupProfile(db: AppDatabase, bp: BackupProfileDto) {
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
        bp.settings?.let { restoreBackupSettings(db, bp.id, it) }
        bp.pattern?.let { restoreBackupPattern(db, bp.id, it) }
        bp.shiftTypes.forEach { restoreBackupShiftType(db, bp.id, it) }
        bp.overrides.forEach { restoreBackupOverride(db, bp.id, it) }
        bp.notes.forEach { restoreBackupNote(db, bp.id, it) }
        bp.reminders.forEach { restoreBackupReminder(db, bp.id, it) }
    }

    private suspend fun restoreBackupSettings(
        db: AppDatabase,
        profileId: Long,
        s: BackupSettingsDto
    ) {
        db.profileSettingsDao().insert(
            ProfileSettingsEntity(
                profileId = profileId,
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

    private suspend fun restoreBackupPattern(
        db: AppDatabase,
        profileId: Long,
        p: BackupPatternDto
    ) {
        db.shiftPatternDao().insert(
            ShiftPatternEntity(
                id = 0,
                profileId = profileId,
                anchorDateUtc = p.anchorDateUtc,
                cycleLength = p.cycleLength,
                sequence = p.sequence,
                startDateUtc = p.startDateUtc
            )
        )
    }

    private suspend fun restoreBackupShiftType(
        db: AppDatabase,
        profileId: Long,
        t: BackupShiftTypeDto
    ) {
        db.shiftTypeDao().insert(
            ShiftTypeEntity(
                id = t.id,
                profileId = profileId,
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
                isSalaryDerived = t.isSalaryDerived,
                defaultBreakMinutes = t.defaultBreakMinutes
            )
        )
    }

    private suspend fun restoreBackupOverride(
        db: AppDatabase,
        profileId: Long,
        o: BackupOverrideDto
    ) {
        db.dayEntryDao().insert(
            DayEntryEntity(
                id = o.id,
                profileId = profileId,
                dateUtc = o.dateUtc,
                sortOrder = o.sortOrder,
                shiftTypeId = o.shiftTypeId,
                customStartTime = o.customStartTime,
                customEndTime = o.customEndTime,
                manualAlarmTime = o.manualAlarmTime,
                customPayAmount = o.customPayAmount,
                breakMinutes = o.breakMinutes
            )
        )
    }

    private suspend fun restoreBackupNote(
        db: AppDatabase,
        profileId: Long,
        n: BackupNoteDto
    ) {
        db.noteDao().insert(
            NoteEntity(
                id = n.id,
                profileId = profileId,
                dateUtc = n.dateUtc,
                position = n.position,
                text = n.text,
                isYearlyRecurring = n.isYearlyRecurring
            )
        )
    }

    private suspend fun restoreBackupReminder(
        db: AppDatabase,
        profileId: Long,
        r: BackupReminderDto
    ) {
        db.reminderDao().insert(
            ReminderEntity(
                id = r.id,
                profileId = profileId,
                dateUtc = r.dateUtc,
                timeOfDay = r.timeOfDay,
                message = r.message,
                isEnabled = r.isEnabled
            )
        )
    }

    /** Вставка истории сессий без пересчёта исторических значений. */
    private suspend fun restoreSessionHistory(db: AppDatabase, backup: FullBackupDto) {
        backup.sessionHistory.forEach { s ->
            db.sessionHistoryDao().insert(
                SessionHistoryEntity(
                    id = s.id,
                    profileId = s.profileId,
                    dateUtc = s.dateUtc,
                    shiftTypeId = s.shiftTypeId,
                    entryId = s.entryId,
                    startedAt = s.startedAt,
                    endedAt = s.endedAt,
                    pausedTotalMs = s.pausedTotalMs,
                    breakMinutes = s.breakMinutes,
                    plannedMinutes = s.plannedMinutes,
                    workedMinutes = s.workedMinutes
                )
            )
        }
    }

    /** Проверка целостности: история восстановлена полностью по каждому профилю. */
    private suspend fun verifySessionHistory(db: AppDatabase, backup: FullBackupDto) {
        backup.profiles.forEach { bp ->
            val expected = backup.sessionHistory.count { it.profileId == bp.id }
            val actual = db.sessionHistoryDao().getAllByProfile(bp.id).size
            check(actual == expected) {
                "session_history integrity check failed for profile ${bp.id}: " +
                    "restored $actual of $expected"
            }
        }
    }
}
