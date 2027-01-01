package com.smenaday.app.core.export

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.smenaday.app.core.alarm.NotificationHelper
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.export.BackupTestFixtures.activeSessionForProfileOne
import com.smenaday.app.core.export.BackupTestFixtures.activeSessionNotificationIds
import com.smenaday.app.core.export.BackupTestFixtures.awaitSessionNotification
import com.smenaday.app.core.export.BackupTestFixtures.exportJson
import com.smenaday.app.core.export.BackupTestFixtures.grantNotificationPermission
import com.smenaday.app.core.export.BackupTestFixtures.seedProfile
import com.smenaday.app.core.export.BackupTestFixtures.sessionEntity
import com.smenaday.app.core.export.BackupTestFixtures.wipe
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.timer.SessionNotifier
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
 * Безопасность импорта полного бэкапа: повреждённый файл, откат транзакции
 * при ошибке вставки и политика active_session / уведомлений.
 */
@RunWith(AndroidJUnit4::class)
class ProfileTransferBackupSafetyTest {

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

    // ---------- 10. Повреждённый JSON: старые данные целы ----------

    @Test
    fun import_corruptedJson_keepsExistingData() = runBlocking {
        seedProfile(db, 1)
        db.sessionHistoryDao().insert(sessionEntity(id = 5, workedMinutes = 333))

        val result = ProfileTransfer.importFullDatabaseBackup(db, "{not json")

        assertTrue(result is ImportResult.Failure)
        val profiles = db.profileDao().getAll().first()
        assertEquals(1, profiles.size)
        assertEquals("Профиль 1", profiles.first().name)
        val history = db.sessionHistoryDao().getAllByProfile(1).single()
        assertEquals(5L, history.id)
        assertEquals(333, history.workedMinutes)
        assertEquals(2, db.shiftTypeDao().getShiftTypes(1).first().size)
        assertEquals(1, db.dayEntryDao().getEntriesForMonth(1, 0L, Long.MAX_VALUE).first().size)
    }

    // ---------- 12. Ошибка во время вставки: откат всей транзакции ----------

    @Test
    fun import_failsDuringInsert_rollsBackEverything() = runBlocking {
        seedProfile(db, 1, name = "Старый профиль")
        db.sessionHistoryDao().insert(sessionEntity(id = 5, workedMinutes = 321))

        // Валидация проходит (дубли типов она не проверяет), но UNIQUE(profileId, category)
        // ломает вставку уже внутри транзакции после удаления старых данных.
        val broken = fullBackupWithDuplicateShiftCategories()
        assertNull("Бэкап должен проходить валидацию", FullBackupCodec.validate(broken))

        val result = ProfileTransfer.importFullDatabaseBackup(db, FullBackupCodec.encode(broken))

        assertTrue(result is ImportResult.Failure)
        // Старые данные остались целыми: транзакция откатилась
        val profiles = db.profileDao().getAll().first()
        assertEquals(1, profiles.size)
        assertEquals(1L, profiles.first().id)
        assertEquals("Старый профиль", profiles.first().name)
        val history = db.sessionHistoryDao().getAllByProfile(1).single()
        assertEquals(5L, history.id)
        assertEquals(321, history.workedMinutes)
        assertTrue(db.sessionHistoryDao().getAllByProfile(2).isEmpty())
        assertEquals(2, db.shiftTypeDao().getShiftTypes(1).first().size)
        assertEquals(1, db.dayEntryDao().getEntriesForMonth(1, 0L, Long.MAX_VALUE).first().size)
    }

    private fun fullBackupWithDuplicateShiftCategories(): FullBackupDto {
        fun shiftTypeDto(id: Long, name: String) = BackupShiftTypeDto(
            id = id,
            category = ShiftCategory.DAY,
            displayName = name,
            color = "#00AA00",
            defaultStartTime = "08:00",
            defaultEndTime = "20:00",
            payMethod = PayMethod.HOURLY,
            payAmount = 500.0,
            salaryNormHoursMonth = null,
            nightBonusType = NightBonusType.NONE,
            nightBonusValue = null,
            alarmMinutesBefore = 30,
            isPaid = true,
            paidFixedPerDay = false
        )
        return FullBackupDto(
            exportedAt = 1_700_000_000_000L,
            profiles = listOf(
                BackupProfileDto(
                    id = 2,
                    externalId = "ext-2",
                    name = "Новый профиль",
                    isOwn = true,
                    color = "#445566",
                    createdAt = 1000L,
                    updatedAt = 2000L,
                    deviceId = "dev-2",
                    shiftTypes = listOf(
                        shiftTypeDto(21, "День"),
                        shiftTypeDto(22, "День 2")
                    )
                )
            ),
            sessionHistory = listOf(
                BackupSessionDto(
                    id = 9,
                    profileId = 2,
                    dateUtc = 1_700_000_000_000L,
                    shiftTypeId = 21,
                    entryId = null,
                    startedAt = 1_700_000_000_000L,
                    endedAt = 1_700_003_600_000L,
                    plannedMinutes = 480,
                    workedMinutes = 480
                )
            )
        )
    }

    // ---------- 13-14. Публичный импорт: уведомления и активная сессия ----------

    @Test
    fun publicImport_success_clearsActiveSessionAndNotification() = runBlocking {
        val realDb = AppDatabase.getInstance(context)
        wipe(realDb)
        try {
            grantNotificationPermission(context)
            seedProfile(realDb, 1)
            val active = activeSessionForProfileOne()
            realDb.activeSessionDao().upsert(active)
            val notificationsAvailable = NotificationHelper.notificationsGranted(context)
            if (notificationsAvailable) {
                assertTrue(
                    "Уведомление сессии должно быть показано до импорта",
                    awaitSessionNotification(context, active)
                )
            }

            val backupJson = exportJson(realDb)
            val result = ProfileTransfer.importFullDatabaseBackup(context, backupJson)

            assertTrue(result is ImportResult.Success)
            assertNull(
                "После импорта активная сессия должна отсутствовать",
                realDb.activeSessionDao().get()
            )
            assertTrue(
                "Устаревшее уведомление сессии должно быть отменено",
                activeSessionNotificationIds(context).isEmpty()
            )
        } finally {
            SessionNotifier.cancel(context)
            wipe(realDb)
        }
    }

    @Test
    fun publicImport_failure_keepsActiveSessionAndNotification() = runBlocking {
        val realDb = AppDatabase.getInstance(context)
        wipe(realDb)
        try {
            grantNotificationPermission(context)
            seedProfile(realDb, 1)
            val active = activeSessionForProfileOne()
            realDb.activeSessionDao().upsert(active)
            val notificationsAvailable = NotificationHelper.notificationsGranted(context)
            if (notificationsAvailable) {
                assertTrue(
                    "Уведомление сессии должно быть показано до импорта",
                    awaitSessionNotification(context, active)
                )
            }

            val result = ProfileTransfer.importFullDatabaseBackup(context, "{not json")

            assertTrue(result is ImportResult.Failure)
            assertNotNull(
                "При ошибке импорта активная сессия должна остаться",
                realDb.activeSessionDao().get()
            )
            assertEquals(1, realDb.profileDao().getAll().first().size)
            if (notificationsAvailable) {
                assertTrue(
                    "При ошибке импорта уведомление активной сессии не отменяется",
                    activeSessionNotificationIds(context).isNotEmpty()
                )
            }
        } finally {
            SessionNotifier.cancel(context)
            wipe(realDb)
        }
    }

    @Test
    fun publicImport_failure_keepsShiftAlertNotifications() = runBlocking {
        val realDb = AppDatabase.getInstance(context)
        wipe(realDb)
        try {
            grantNotificationPermission(context)
            seedProfile(realDb, 1)
            NotificationHelper.showShiftAlarm(context, 5)
            NotificationHelper.showClockOutReminder(context)
            val notificationsAvailable = NotificationHelper.notificationsGranted(context)
            val alertIds = setOf(1001, 1003)
            if (notificationsAvailable) {
                assertTrue(
                    "Уведомления будильника и clock-out должны быть показаны до импорта",
                    awaitNotifications(context, alertIds)
                )
            }

            val result = ProfileTransfer.importFullDatabaseBackup(context, "{not json")

            assertTrue(result is ImportResult.Failure)
            if (notificationsAvailable) {
                val activeIds = NotificationManagerCompat.from(context)
                    .activeNotifications.map { it.id }.toSet()
                assertTrue(
                    "При ошибке импорта уведомление 1001 не отменяется",
                    1001 in activeIds
                )
                assertTrue(
                    "При ошибке импорта уведомление 1003 не отменяется",
                    1003 in activeIds
                )
            }
        } finally {
            NotificationManagerCompat.from(context).cancelAll()
            wipe(realDb)
        }
    }

    private fun awaitNotifications(
        context: Context,
        ids: Set<Int>,
        timeoutMs: Long = 3_000
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val active = NotificationManagerCompat.from(context)
                .activeNotifications.map { it.id }.toSet()
            if (active.containsAll(ids)) return true
            Thread.sleep(50)
        }
        return false
    }
}
