package com.smenaday.app.core.database

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.smenaday.app.core.export.ImportMode
import com.smenaday.app.core.export.ImportResult
import com.smenaday.app.core.export.ProfileTransfer
import com.smenaday.app.core.model.ShiftCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Инструментальные тесты ключевых флоу:
 * онбординг→seed, экспорт/импорт профиля, QR round-trip, полный бэкап.
 * ProfileTransfer работает с синглтоном AppDatabase — тесты используют
 * реальную БД приложения на эмуляторе и чистят её перед собой.
 */
@RunWith(AndroidJUnit4::class)
class FlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase

    @Before
    fun setup() {
        db = AppDatabase.getInstance(context)
    }

    @After
    fun tearDown() = runBlocking {
        // Оставляем БД чистой для следующих тестов/запусков
        db.sessionHistoryDao().deleteAll()
        db.activeSessionDao().deleteAll()
        db.dayEntryDao().deleteAll()
        db.noteDao().deleteAll()
        db.reminderDao().deleteAll()
        db.shiftTypeDao().deleteAll()
        db.shiftPatternDao().deleteAll()
        db.profileSettingsDao().deleteAll()
        db.profileDao().deleteAll()
    }

    private suspend fun ensureSeeded() {
        if (db.profileDao().getAll().first().isEmpty()) {
            SeedRepository(db).seed(
                profileName = "FlowTest",
                cycle = listOf(ShiftCategory.DAY, ShiftCategory.NIGHT, ShiftCategory.OFF),
                cycleStartIndex = 0
            )
        }
    }

    @Test
    fun seed_createsProfileSettingsTypesAndPattern() = runBlocking {
        SeedRepository(db).seed(
            profileName = "SeedTest",
            cycle = listOf(ShiftCategory.DAY, ShiftCategory.OFF),
            cycleStartIndex = 1
        )

        val profiles = db.profileDao().getAll().first()
        assertEquals(1, profiles.size)
        val pid = profiles.first().id
        assertEquals("SeedTest", profiles.first().name)

        assertNotNull(db.profileSettingsDao().getByProfileId(pid).first())
        assertEquals(9, db.shiftTypeDao().getShiftTypes(pid).first().size)

        val pattern = db.shiftPatternDao().getByProfileId(pid).first()
        assertNotNull(pattern)
        assertEquals(2, pattern!!.cycleLength)
        assertEquals("DAY,OFF", pattern.sequence)
    }

    @Test
    fun exportImport_roundTrip_addsNewProfile() = runBlocking {
        ensureSeeded()
        val before = db.profileDao().getAll().first().size

        val json = ProfileTransfer.exportJson(context)
        assertTrue(json.contains("\"profile\""))

        val res = ProfileTransfer.importProfile(context, json, ImportMode.ADD_AS_NEW)
        assertTrue(res is ImportResult.Success)
        assertEquals("FlowTest", (res as ImportResult.Success).profileName)
        assertEquals(false, res.replaced)

        val after = db.profileDao().getAll().first()
        assertEquals(before + 1, after.size)
    }

    @Test
    fun exportImport_updateReplacesExisting() = runBlocking {
        ensureSeeded()
        val json = ProfileTransfer.exportJson(context)

        val res = ProfileTransfer.importProfile(context, json, ImportMode.UPDATE)
        assertTrue(res is ImportResult.Success)
        assertEquals(true, (res as ImportResult.Success).replaced)

        // Профиль остался один — замена, а не добавление
        assertEquals(1, db.profileDao().getAll().first().size)
    }

    @Test
    fun qrPayload_roundTrip() = runBlocking {
        ensureSeeded()

        val payload = ProfileTransfer.exportQrPayload(context)
        assertNotNull("QR payload не должен быть null на свежем seed", payload)

        val json = ProfileTransfer.decodeQrPayload(payload!!)
        assertNotNull(json)
        assertTrue(json!!.contains("\"profile\""))

        val res = ProfileTransfer.importProfile(context, json, ImportMode.ADD_AS_NEW)
        assertTrue(res is ImportResult.Success)
    }

    @Test
    fun fullBackup_roundTrip_restoresData() = runBlocking {
        ensureSeeded()
        val profileCount = db.profileDao().getAll().first().size
        val typeCount = db.shiftTypeDao().getShiftTypes(
            db.profileDao().getAll().first().first().id
        ).first().size

        val bytes = ProfileTransfer.exportFullDatabaseBackup(context)
        val res = ProfileTransfer.importFullDatabaseBackup(context, String(bytes, Charsets.UTF_8))
        assertTrue(res is ImportResult.Success)

        val restored = db.profileDao().getAll().first()
        assertEquals(profileCount, restored.size)
        val pid = restored.first().id
        assertEquals(typeCount, db.shiftTypeDao().getShiftTypes(pid).first().size)
        assertNotNull(db.profileSettingsDao().getByProfileId(pid).first())
        assertNotNull(db.shiftPatternDao().getByProfileId(pid).first())
    }

    @Test
    fun importProfile_invalidJson_returnsFailure() = runBlocking {
        val res = ProfileTransfer.importProfile(context, "{not json", ImportMode.ADD_AS_NEW)
        assertTrue(res is ImportResult.Failure)
    }
}
