package com.smenaday.app.core.export

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.export.BackupTestFixtures.exportJson
import com.smenaday.app.core.export.BackupTestFixtures.legacyV1Json
import com.smenaday.app.core.export.BackupTestFixtures.seedProfile
import com.smenaday.app.core.export.BackupTestFixtures.sessionEntity
import com.smenaday.app.core.export.BackupTestFixtures.wipe
import com.smenaday.app.core.database.entity.ActiveSessionEntity
import com.smenaday.app.core.model.PayMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Полный бэкап БД (FullBackupDto v1): круговая сохранность данных и
 * session_history, совместимость со старым бэкапом и пустой историей.
 */
@RunWith(AndroidJUnit4::class)
class ProfileTransferBackupTest {

    private lateinit var db: AppDatabase
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setup() {
        db = BackupTestFixtures.createInMemoryDb(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    // ---------- 1. Один профиль с историей ----------

    @Test
    fun roundTrip_singleProfile_restoresDataAndHistory() = runBlocking {
        seedProfile(db, 1)
        db.sessionHistoryDao().insert(
            sessionEntity(
                id = 5,
                pausedTotalMs = 600_000L,
                breakMinutes = 30,
                plannedMinutes = 480,
                workedMinutes = 510
            )
        )

        val json = exportJson(db)
        wipe(db)
        val result = ProfileTransfer.importFullDatabaseBackup(db, json)
        assertTrue(result is ImportResult.Success)

        val restored = db.profileDao().getById(1).first()
        assertNotNull(restored)
        assertEquals("Профиль 1", restored!!.name)
        val settings = db.profileSettingsDao().getByProfileId(1).first()
        assertEquals(PayMode.MONTHLY_FIXED, settings!!.payMode)
        assertEquals(60_000.0, settings.monthlySalary, 0.001)
        assertEquals("11", settings.salaryShiftTypeIds)
        assertNotNull(db.shiftPatternDao().getByProfileId(1).first())
        assertEquals(2, db.shiftTypeDao().getShiftTypes(1).first().size)
        val entries = db.dayEntryDao().getEntriesForMonth(1, 0L, Long.MAX_VALUE).first()
        assertEquals(1, entries.size)
        assertEquals(101L, entries.first().id)
        assertEquals(1234.5, entries.first().customPayAmount!!, 0.001)
        assertEquals(30, entries.first().breakMinutes)
        assertEquals(1, db.noteDao().getNotesInRange(1, 0L, Long.MAX_VALUE).first().size)
        assertEquals(1, db.reminderDao().getByProfileId(1).first().size)

        val history = db.sessionHistoryDao().getAllByProfile(1)
        assertEquals(1, history.size)
        val s = history.first()
        assertEquals(5L, s.id)
        assertEquals(1L, s.profileId)
        assertEquals(1_700_000_000_000L, s.dateUtc)
        assertEquals(11L, s.shiftTypeId)
        assertEquals(101L, s.entryId)
        assertEquals(1_700_000_000_000L, s.startedAt)
        assertEquals(1_700_003_600_000L, s.endedAt)
        assertEquals(600_000L, s.pausedTotalMs)
        assertEquals(30, s.breakMinutes)
        assertEquals(480, s.plannedMinutes)
        assertEquals(510, s.workedMinutes)
    }

    // ---------- 2. Несколько профилей с историей ----------

    @Test
    fun roundTrip_twoProfiles_restoresHistoryForEach() = runBlocking {
        seedProfile(db, 1)
        seedProfile(db, 2)
        db.sessionHistoryDao().insert(
            sessionEntity(id = 5, profileId = 1, dateUtc = 1_700_000_000_000L)
        )
        db.sessionHistoryDao().insert(
            sessionEntity(id = 6, profileId = 2, dateUtc = 1_700_086_400_000L)
        )

        val json = exportJson(db)
        wipe(db)
        assertTrue(ProfileTransfer.importFullDatabaseBackup(db, json) is ImportResult.Success)

        assertEquals(2, db.profileDao().getAll().first().size)
        assertEquals(listOf(5L), db.sessionHistoryDao().getAllByProfile(1).map { it.id })
        assertEquals(listOf(6L), db.sessionHistoryDao().getAllByProfile(2).map { it.id })
    }

    // ---------- 3. Несколько сессий в один день ----------

    @Test
    fun roundTrip_multipleSessionsSameDay() = runBlocking {
        seedProfile(db, 1)
        val day = 1_700_000_000_000L
        db.sessionHistoryDao().insert(sessionEntity(id = 5, dateUtc = day, entryId = 101))
        db.sessionHistoryDao().insert(sessionEntity(id = 6, dateUtc = day, entryId = 101))
        db.sessionHistoryDao().insert(sessionEntity(id = 7, dateUtc = day, entryId = null))

        val json = exportJson(db)
        wipe(db)
        assertTrue(ProfileTransfer.importFullDatabaseBackup(db, json) is ImportResult.Success)

        val history = db.sessionHistoryDao().getAllByProfile(1)
        assertEquals(3, history.size)
        assertEquals(setOf(5L, 6L, 7L), history.map { it.id }.toSet())
        assertEquals(listOf(101L, 101L, null), history.map { it.entryId })
    }

    // ---------- 4. Сессии с паузами и перерывами ----------

    @Test
    fun roundTrip_sessionsWithPausesAndBreaks() = runBlocking {
        seedProfile(db, 1)
        db.sessionHistoryDao().insert(
            sessionEntity(
                id = 5,
                pausedTotalMs = 900_000L,
                breakMinutes = 45,
                plannedMinutes = 600,
                workedMinutes = 430
            )
        )
        db.sessionHistoryDao().insert(
            sessionEntity(
                id = 6,
                pausedTotalMs = 0L,
                breakMinutes = 15,
                plannedMinutes = 480,
                workedMinutes = 470
            )
        )

        val json = exportJson(db)
        wipe(db)
        assertTrue(ProfileTransfer.importFullDatabaseBackup(db, json) is ImportResult.Success)

        val history = db.sessionHistoryDao().getAllByProfile(1)
        val first = history.first { it.id == 5L }
        assertEquals(900_000L, first.pausedTotalMs)
        assertEquals(45, first.breakMinutes)
        assertEquals(600, first.plannedMinutes)
        assertEquals(430, first.workedMinutes)
        val second = history.first { it.id == 6L }
        assertEquals(0L, second.pausedTotalMs)
        assertEquals(15, second.breakMinutes)
        assertEquals(480, second.plannedMinutes)
        assertEquals(470, second.workedMinutes)
    }

    // ---------- 5. Сессия с entryId = null ----------

    @Test
    fun roundTrip_sessionWithoutEntry() = runBlocking {
        seedProfile(db, 1)
        db.sessionHistoryDao().insert(
            sessionEntity(id = 5, entryId = null, shiftTypeId = null)
        )

        val json = exportJson(db)
        wipe(db)
        assertTrue(ProfileTransfer.importFullDatabaseBackup(db, json) is ImportResult.Success)

        val restored = db.sessionHistoryDao().getAllByProfile(1).single()
        assertEquals(5L, restored.id)
        assertNull(restored.entryId)
        assertNull(restored.shiftTypeId)
        assertEquals(480, restored.plannedMinutes)
        assertEquals(480, restored.workedMinutes)
    }

    // ---------- 6. История с отсутствующим слотом ----------

    @Test
    fun roundTrip_historyWithMissingEntry_isKeptUnchanged() = runBlocking {
        seedProfile(db, 1)
        db.sessionHistoryDao().insert(sessionEntity(id = 5, entryId = 999L))

        val json = exportJson(db)
        wipe(db)
        assertTrue(ProfileTransfer.importFullDatabaseBackup(db, json) is ImportResult.Success)

        val restored = db.sessionHistoryDao().getAllByProfile(1).single()
        assertEquals("Историческая ссылка не должна меняться", 999L, restored.entryId)
        assertNull(db.dayEntryDao().getById(999L))
    }

    // ---------- 7. История с отсутствующим типом смены ----------

    @Test
    fun roundTrip_historyWithMissingShiftType_isKeptUnchanged() = runBlocking {
        seedProfile(db, 1)
        db.sessionHistoryDao().insert(sessionEntity(id = 5, shiftTypeId = 777L))

        val json = exportJson(db)
        wipe(db)
        assertTrue(ProfileTransfer.importFullDatabaseBackup(db, json) is ImportResult.Success)

        val restored = db.sessionHistoryDao().getAllByProfile(1).single()
        assertEquals("Историческая ссылка на тип не должна меняться", 777L, restored.shiftTypeId)
    }

    // ---------- 8. Импорт старого бэкапа v1 без sessionHistory ----------

    @Test
    fun import_legacyV1BackupWithoutHistoryField() = runBlocking {
        seedProfile(db, 1)
        db.sessionHistoryDao().insert(sessionEntity(id = 5))

        val result = ProfileTransfer.importFullDatabaseBackup(db, legacyV1Json)

        assertTrue(result is ImportResult.Success)
        val profiles = db.profileDao().getAll().first()
        assertEquals(1, profiles.size)
        assertEquals("Legacy", profiles.first().name)
        assertEquals(3L, profiles.first().id)
        assertTrue(db.sessionHistoryDao().getAllByProfile(3).isEmpty())
        assertTrue(db.sessionHistoryDao().getAllByProfile(1).isEmpty())
    }

    // ---------- 9. Импорт бэкапа с пустой историей ----------

    @Test
    fun import_emptyHistory() = runBlocking {
        seedProfile(db, 1)
        val json = exportJson(db)

        val result = ProfileTransfer.importFullDatabaseBackup(db, json)

        assertTrue(result is ImportResult.Success)
        assertEquals(1, db.profileDao().getAll().first().size)
        assertTrue(db.sessionHistoryDao().getAllByProfile(1).isEmpty())
    }

    // ---------- 11. После импорта active_session отсутствует ----------

    @Test
    fun import_clearsActiveSession_andDoesNotConvertItToHistory() = runBlocking {
        seedProfile(db, 1)
        db.activeSessionDao().upsert(
            ActiveSessionEntity(
                profileId = 1,
                shiftTypeId = 11,
                entryId = 101,
                dateUtc = 1_700_000_000_000L,
                startedAt = 1_700_000_000_000L,
                plannedEndAt = 1_700_014_400_000L
            )
        )

        val json = exportJson(db)
        assertTrue(ProfileTransfer.importFullDatabaseBackup(db, json) is ImportResult.Success)

        assertNull("active_session не должна восстанавливаться", db.activeSessionDao().get())
        assertTrue(
            "Активная сессия не должна стать историей",
            db.sessionHistoryDao().getAllByProfile(1).isEmpty()
        )
    }
}
