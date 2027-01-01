package com.smenaday.app.core.export

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import com.smenaday.app.core.alarm.AlarmReceiver
import com.smenaday.app.core.alarm.AlarmScheduler
import com.smenaday.app.core.alarm.NotificationHelper
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.ReminderEntity
import com.smenaday.app.core.datastore.UiSettingsRepository
import com.smenaday.app.core.domain.DateTimeConverters
import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.TaxDisplayMode
import com.smenaday.app.core.reminder.ReminderScheduler
import com.smenaday.app.core.reminder.ReminderWorker
import com.smenaday.app.core.timer.SessionNotifier
import com.smenaday.app.ui.feature.calendar.CalendarViewModel
import com.smenaday.app.widget.WidgetCache
import com.smenaday.app.widget.WidgetDataLoader
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * E-08: синхронизация состояния приложения после восстановления полного бэкапа.
 * Работает с реальными БД / DataStore / WorkManager / уведомлениями приложения,
 * поэтому каждый тест убирает за собой глобальное состояние.
 */
@RunWith(AndroidJUnit4::class)
class RestoreSyncTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }
    private val settingsRepository: UiSettingsRepository by lazy { UiSettingsRepository(context) }

    @Before
    fun setup() = runBlocking {
        db = AppDatabase.getInstance(context)
        BackupTestFixtures.wipe(db)
        settingsRepository.setActiveProfileId(null)
        settingsRepository.setOverlayProfileId(null)
        WidgetCache.invalidate(context)
        workManager.cancelAllWorkByTag(ReminderScheduler.TAG_ALL).await()
        NotificationManagerCompat.from(context).cancelAll()
        Thread.sleep(200)
    }

    @After
    fun tearDown() = runBlocking {
        workManager.cancelAllWorkByTag(ReminderScheduler.TAG_ALL).await()
        NotificationManagerCompat.from(context).cancelAll()
        BackupTestFixtures.wipe(db)
        settingsRepository.setActiveProfileId(null)
        settingsRepository.setOverlayProfileId(null)
        WidgetCache.invalidate(context)
    }

    // ---------- D1: напоминания и WorkManager ----------

    @Test
    fun import_replacesReminderWork_forActiveProfileOnly() = runBlocking {
        val futureDate = tomorrowUtc()

        // Старые данные: профиль 1, напоминание 50, задача уже поставлена
        db.profileDao().insert(BackupTestFixtures.profileEntity(1))
        db.reminderDao().insert(
            ReminderEntity(
                id = 50,
                profileId = 1,
                dateUtc = futureDate,
                timeOfDay = "12:00",
                message = "Старое",
                isEnabled = true
            )
        )
        settingsRepository.setActiveProfileId(1L)
        ReminderScheduler.scheduleAll(context)
        assertNotNull(
            "Старая задача напоминания должна быть поставлена",
            awaitWork(ReminderScheduler.workName(50)) { it.state == WorkInfo.State.ENQUEUED }
        )

        // Бэкап: активный профиль 1 (напоминание 101) + неактивный профиль 2 (напоминание 102)
        val backup = FullBackupDto(
            exportedAt = 1000L,
            profiles = listOf(
                backupProfileWithCalendar(
                    id = 1,
                    reminders = listOf(
                        reminderDto(101, futureDate, message = "Новое напоминание")
                    )
                ),
                backupProfileWithCalendar(
                    id = 2,
                    reminders = listOf(
                        reminderDto(102, futureDate, message = "Чужое напоминание")
                    )
                )
            )
        )

        val result = ProfileTransfer.importFullDatabaseBackup(context, FullBackupCodec.encode(backup))
        assertTrue(result is ImportResult.Success)

        // Устаревшая задача снята
        assertFalse(
            "Устаревшая задача напоминания должна быть снята",
            hasActiveWork(ReminderScheduler.workName(50))
        )
        // Новая задача активного профиля поставлена с актуальными данными
        val restored = awaitWork(ReminderScheduler.workName(101)) {
            it.state == WorkInfo.State.ENQUEUED
        }
        assertNotNull("Напоминание активного профиля должно быть перепланировано", restored)
        assertTrue(
            "Задача должна иметь общий тег напоминаний",
            restored?.tags?.contains(ReminderScheduler.TAG_ALL) == true
        )
        // Напоминания неактивных профилей не планируются
        assertFalse(
            "Напоминания неактивного профиля не должны планироваться",
            hasActiveWork(ReminderScheduler.workName(102))
        )
    }

    @Test
    fun reminderWorker_showsNotificationOnlyForRelevantReminder() = runBlocking {
        BackupTestFixtures.grantNotificationPermission(context)
        val canCheckNotifications = NotificationHelper.notificationsGranted(context)

        // Время напоминания — 5 минут назад (уже наступило, но в пределах сегодняшнего дня)
        val trigger = LocalDateTime.now().minusMinutes(5)
        val dateUtc = DateTimeConverters.localDateToUtcMillis(trigger.toLocalDate())
        val timeOfDay = DateTimeConverters.formatTime(trigger.toLocalTime())

        db.profileDao().insert(BackupTestFixtures.profileEntity(1))
        settingsRepository.setActiveProfileId(1L)
        db.reminderDao().insert(
            ReminderEntity(
                id = TEST_REMINDER_ID,
                profileId = 1,
                dateUtc = dateUtc,
                timeOfDay = timeOfDay,
                message = TEST_REMINDER_MESSAGE,
                isEnabled = true
            )
        )

        // Актуальное напоминание — уведомление показывается
        runWorker("test_reminder_relevant")
        if (canCheckNotifications) {
            assertTrue(
                "Уведомление актуального напоминания должно быть показано",
                awaitNotification(2000 + TEST_REMINDER_ID.toInt())
            )
        }
        NotificationManagerCompat.from(context).cancelAll()

        // Напоминание выключено — уведомления нет
        db.reminderDao().update(
            ReminderEntity(
                id = TEST_REMINDER_ID,
                profileId = 1,
                dateUtc = dateUtc,
                timeOfDay = timeOfDay,
                message = TEST_REMINDER_MESSAGE,
                isEnabled = false
            )
        )
        runWorker("test_reminder_disabled")
        if (canCheckNotifications) {
            assertFalse(
                "Выключенное напоминание не должно показывать уведомление",
                awaitNotification(2000 + TEST_REMINDER_ID.toInt(), timeoutMs = 1_000)
            )
        }

        // Напоминание удалено — уведомления нет
        db.reminderDao().delete(
            ReminderEntity(
                id = TEST_REMINDER_ID,
                profileId = 1,
                dateUtc = dateUtc,
                timeOfDay = timeOfDay,
                message = TEST_REMINDER_MESSAGE,
                isEnabled = false
            )
        )
        runWorker("test_reminder_deleted")
        if (canCheckNotifications) {
            assertFalse(
                "Удалённое напоминание не должно показывать уведомление",
                awaitNotification(2000 + TEST_REMINDER_ID.toInt(), timeoutMs = 1_000)
            )
        }
    }

    // ---------- D5: уведомления будильника и clock-out ----------

    @Test
    fun import_clearsShiftAlertAndSessionNotifications() = runBlocking {
        BackupTestFixtures.grantNotificationPermission(context)
        val canCheckNotifications = NotificationHelper.notificationsGranted(context)

        db.profileDao().insert(BackupTestFixtures.profileEntity(1))
        val session = BackupTestFixtures.activeSessionForProfileOne()
        db.activeSessionDao().upsert(session)
        NotificationHelper.showShiftAlarm(context, 5)
        NotificationHelper.showClockOutReminder(context)
        SessionNotifier.show(context, session)
        if (canCheckNotifications) {
            assertTrue(awaitNotification(1001))
            assertTrue(awaitNotification(1003))
            assertTrue(awaitNotification(1002))
        }

        val backup = FullBackupDto(
            exportedAt = 1000L,
            profiles = listOf(backupProfileWithCalendar(id = 1))
        )
        val result = ProfileTransfer.importFullDatabaseBackup(context, FullBackupCodec.encode(backup))
        assertTrue(result is ImportResult.Success)

        if (canCheckNotifications) {
            assertTrue(
                "Уведомления 1001/1003/1002 должны быть сняты после импорта",
                awaitNotificationsCleared(listOf(1001, 1003, 1002))
            )
        }
    }

    // ---------- D4: кэш виджета ----------

    @Test
    fun import_recalculatesWidgetCache_forRestoredProfileId() = runBlocking {
        // Старые данные: профиль 1 с паттерном, кэш записан под профиль 1
        BackupTestFixtures.seedProfile(db, 1)
        settingsRepository.setActiveProfileId(1L)
        assertTrue(WidgetDataLoader.refreshStatsCache(context))
        val before = WidgetCache.read(context)
        assertNotNull(before)
        assertEquals(1L, before?.profileId)

        // Бэкап с тем же id профиля, но новыми данными: кэш обязан быть пересчитан
        Thread.sleep(20)
        val sameIdBackup = FullBackupDto(
            exportedAt = 1000L,
            profiles = listOf(backupProfileWithCalendar(id = 1))
        )
        assertTrue(
            ProfileTransfer.importFullDatabaseBackup(context, FullBackupCodec.encode(sameIdBackup))
                is ImportResult.Success
        )
        val afterSameId = WidgetCache.read(context)
        assertNotNull("Кэш должен быть пересчитан после импорта", afterSameId)
        assertEquals(1L, afterSameId?.profileId)
        assertTrue(
            "Старый кэш не должен использоваться: timestamp обновлён",
            (afterSameId?.timestamp ?: 0L) > (before?.timestamp ?: Long.MAX_VALUE)
        )

        // Бэкап с другим id профиля: кэш привязан к новому активному профилю
        val otherIdBackup = FullBackupDto(
            exportedAt = 1000L,
            profiles = listOf(backupProfileWithCalendar(id = 3))
        )
        assertTrue(
            ProfileTransfer.importFullDatabaseBackup(context, FullBackupCodec.encode(otherIdBackup))
                is ImportResult.Success
        )
        assertEquals(3L, WidgetCache.read(context)?.profileId)
    }

    @Test
    fun widgetCache_afterActiveProfileSwitch_usesNewProfileStats() = runBlocking {
        restoreIntoDb(
            backupProfileWithCalendar(id = 1),
            backupProfileWithCalendar(id = 2, sequence = "OFF")
        )
        settingsRepository.setActiveProfileId(1L)
        assertTrue(WidgetDataLoader.refreshStatsCache(context))
        val first = WidgetCache.read(context)
        assertNotNull(first)
        assertEquals(1L, first?.profileId)
        assertTrue(
            "У профиля 1 в текущем месяце должны быть смены",
            (first?.result?.totalHours ?: 0.0) > 0.0
        )

        // Смена активного профиля без ручной инвалидации кэша
        settingsRepository.setActiveProfileId(2L)
        val data = WidgetDataLoader.load(context)
        assertNotNull(data)
        assertEquals(
            "Кэш должен быть пересчитан под новый активный профиль",
            2L,
            WidgetCache.read(context)?.profileId
        )
        assertEquals(
            "Виджет не должен показывать статистику предыдущего профиля",
            0.0,
            data!!.stats?.totalHours ?: -1.0,
            0.001
        )
    }

    @Test
    fun refreshStatsCache_failure_invalidatesOldCache() = runBlocking {
        BackupTestFixtures.seedProfile(db, 1)
        settingsRepository.setActiveProfileId(1L)
        assertTrue(WidgetDataLoader.refreshStatsCache(context))
        assertNotNull(WidgetCache.read(context))

        // Профиля/паттерна больше нет — пересчёт невозможен
        BackupTestFixtures.wipe(db)
        assertFalse(WidgetDataLoader.refreshStatsCache(context))
        assertNull(
            "При ошибке пересчёта старый кэш не должен оставаться актуальным",
            WidgetCache.read(context)
        )
    }

    // ---------- D2: overlay и активный профиль ----------

    @Test
    fun import_normalizesMissingActiveAndOverlayProfiles() = runBlocking {
        settingsRepository.setActiveProfileId(99L)
        settingsRepository.setOverlayProfileId(98L)

        val backup = FullBackupDto(
            exportedAt = 1000L,
            profiles = listOf(backupProfileWithCalendar(id = 3))
        )
        assertTrue(
            ProfileTransfer.importFullDatabaseBackup(context, FullBackupCodec.encode(backup))
                is ImportResult.Success
        )

        val settings = settingsRepository.settings.first()
        assertEquals(3L, settings.activeProfileId)
        assertNull(settings.overlayProfileId)
    }

    @Test
    fun calendarViewModel_overlayStateFollowsDataStoreAfterImport() = runBlocking {
        val app = context.applicationContext as Application
        val viewModel = CalendarViewModel(app)

        // overlay выбран через ViewModel (пишется в DataStore)
        viewModel.setOverlayProfile(2L)
        withTimeout(5_000) { viewModel.overlayProfileId.first { it == 2L } }

        // Импорт бэкапа без профиля 2: overlay сбрасывается в DataStore
        val backup = FullBackupDto(
            exportedAt = 1000L,
            profiles = listOf(backupProfileWithCalendar(id = 3))
        )
        assertTrue(
            ProfileTransfer.importFullDatabaseBackup(context, FullBackupCodec.encode(backup))
                is ImportResult.Success
        )

        // Уже созданная ViewModel получает новое значение без перезапуска
        withTimeout(5_000) { viewModel.overlayProfileId.first { it == null } }
        assertNull(settingsRepository.settings.first().overlayProfileId)
    }

    @Test
    fun calendarViewModel_overlayUpdatesFromDataStoreWithoutSubscribers() = runBlocking {
        // Никто не собирает overlayProfileId у UI — значение всё равно следует за DataStore
        val viewModel = CalendarViewModel(context.applicationContext as Application)
        settingsRepository.setOverlayProfileId(4L)
        withTimeout(5_000) {
            while (viewModel.overlayProfileId.value != 4L) delay(25)
        }
        settingsRepository.setOverlayProfileId(5L)
        withTimeout(5_000) {
            while (viewModel.overlayProfileId.value != 5L) delay(25)
        }
        settingsRepository.setOverlayProfileId(null)
        withTimeout(5_000) {
            while (viewModel.overlayProfileId.value != null) delay(25)
        }
    }

    @Test
    fun calendarViewModel_uiStateMatchesOverlayInDataStore() = runBlocking {
        restoreIntoDb(
            backupProfileWithCalendar(id = 1),
            backupProfileWithCalendar(id = 2, sequence = "OFF")
        )
        settingsRepository.setActiveProfileId(1L)
        settingsRepository.setOverlayProfileId(2L)
        val viewModel = CalendarViewModel(context.applicationContext as Application)

        withTimeout(5_000) {
            viewModel.uiState.first { !it.isLoading && it.overlayName == "Профиль 2" }
        }

        // Внешнее изменение DataStore (не через ViewModel): UI-состояние следует за ним
        settingsRepository.setOverlayProfileId(null)
        withTimeout(5_000) {
            viewModel.uiState.first { !it.isLoading && it.overlayName == null }
        }
        withTimeout(5_000) { viewModel.overlayCache.first { it == null } }
        withTimeout(5_000) { viewModel.overlayProfileId.first { it == null } }
        Unit
    }

    // ---------- D3: будильник ----------

    @Test
    fun alarmPendingIntent_isIdenticalForScheduleAndCancel() {
        val appContext = context.applicationContext
        val scheduled = AlarmScheduler.alarmPendingIntent(
            appContext,
            shiftStartMillis = 123_456L,
            minutesToShift = 45
        )
        val cancelled = AlarmScheduler.alarmPendingIntent(appContext)

        assertEquals(
            "Отмена должна использовать тот же PendingIntent, что и установка",
            scheduled,
            cancelled
        )
        assertTrue("PendingIntent должен быть broadcast для AlarmReceiver", cancelled.isBroadcast)
        val expected = PendingIntent.getBroadcast(
            appContext,
            42,
            Intent(appContext, AlarmReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        assertEquals("Request code и компонент должны совпадать", expected, cancelled)
    }

    @Test
    fun missingExactAlarmPermission_cancelsExistingAlarm() = runBlocking {
        val appContext = context.applicationContext
        restoreIntoDb(backupProfileWithCalendar(id = 1))
        settingsRepository.setActiveProfileId(1L)

        val alarmManager = appContext.getSystemService(AlarmManager::class.java)
        assertNotNull(alarmManager)
        AlarmScheduler.cancelAlarm(appContext)
        try {
            val oldTrigger = System.currentTimeMillis() + 60 * 60 * 1000L
            // Старый будильник поставлен тем же PendingIntent, что использует AlarmScheduler
            alarmManager!!.setAlarmClock(
                AlarmManager.AlarmClockInfo(oldTrigger, null),
                AlarmScheduler.alarmPendingIntent(
                    appContext,
                    shiftStartMillis = 1L,
                    minutesToShift = 1
                )
            )
            assertNotNull("Старый будильник должен быть установлен", alarmManager.nextAlarmClock)

            AlarmScheduler.scheduleNextAlarm(appContext, exactAlarmsAllowed = false)

            assertNull(
                "Без разрешения на exact alarm старый будильник должен быть отменён",
                alarmManager.nextAlarmClock
            )
        } finally {
            AlarmScheduler.cancelAlarm(appContext)
        }
    }

    // ---------- Повторный импорт ----------

    @Test
    fun import_twice_keepsDataWorkAndCacheStable() = runBlocking {
        val futureDate = tomorrowUtc()
        val backup = FullBackupDto(
            exportedAt = 1000L,
            profiles = listOf(
                backupProfileWithCalendar(
                    id = 1,
                    reminders = listOf(reminderDto(101, futureDate, message = "Новое"))
                ),
                backupProfileWithCalendar(id = 2)
            )
        )
        val json = FullBackupCodec.encode(backup)
        settingsRepository.setActiveProfileId(1L)

        assertTrue(ProfileTransfer.importFullDatabaseBackup(context, json) is ImportResult.Success)
        val firstCache = WidgetCache.read(context)
        assertTrue(ProfileTransfer.importFullDatabaseBackup(context, json) is ImportResult.Success)

        // Данные не дублируются
        assertEquals(2, db.profileDao().getAll().first().size)
        assertEquals(1, db.reminderDao().getByProfileId(1).first().count { it.id == 101L })
        // Задача напоминания не размножается
        assertEquals(
            1,
            workInfos(ReminderScheduler.workName(101)).count { it.state == WorkInfo.State.ENQUEUED }
        )
        // Виджет не показывает старый кэш: кэш пересчитан под активный профиль
        val secondCache = WidgetCache.read(context)
        assertNotNull(secondCache)
        assertEquals(1L, secondCache?.profileId)
        assertTrue((secondCache?.timestamp ?: 0L) >= (firstCache?.timestamp ?: Long.MAX_VALUE))
    }

    // ---------- Вспомогательные методы ----------

    private suspend fun restoreIntoDb(vararg profiles: BackupProfileDto) {
        val backup = FullBackupDto(exportedAt = 1000L, profiles = profiles.toList())
        assertTrue(
            ProfileTransfer.importFullDatabaseBackup(db, FullBackupCodec.encode(backup))
                is ImportResult.Success
        )
    }

    private fun tomorrowUtc(): Long =
        DateTimeConverters.localDateToUtcMillis(LocalDate.now().plusDays(1))

    private fun reminderDto(
        id: Long,
        dateUtc: Long,
        timeOfDay: String = "12:00",
        message: String = "Напоминание $id",
        enabled: Boolean = true
    ) = BackupReminderDto(
        id = id,
        dateUtc = dateUtc,
        timeOfDay = timeOfDay,
        message = message,
        isEnabled = enabled
    )

    /** Профиль бэкапа с настройками, паттерном и одним типом смены (для виджета). */
    private fun backupProfileWithCalendar(
        id: Long,
        reminders: List<BackupReminderDto> = emptyList(),
        sequence: String = "DAY,OFF"
    ) = BackupProfileDto(
        id = id,
        externalId = "ext-$id",
        name = "Профиль $id",
        isOwn = true,
        color = "#112233",
        createdAt = 1000L,
        updatedAt = 2000L,
        deviceId = "dev-$id",
        settings = BackupSettingsDto(
            currencySymbol = "₽",
            taxPercent = 13.0,
            taxDisplayMode = TaxDisplayMode.BOTH,
            hourPrecision = HourPrecision.MIN_15,
            nightIntervalStart = "22:00",
            nightIntervalEnd = "06:00",
            payMode = PayMode.BY_SHIFT,
            monthlySalary = 0.0,
            salaryShiftTypeIds = ""
        ),
        pattern = BackupPatternDto(
            anchorDateUtc = DateTimeConverters.localDateToUtcMillis(LocalDate.now()),
            cycleLength = sequence.split(',').size,
            sequence = sequence,
            startDateUtc = 0L
        ),
        shiftTypes = listOf(
            BackupShiftTypeDto(
                id = id * 10 + 1,
                category = ShiftCategory.DAY,
                displayName = "Дневная",
                color = "#00AA00",
                defaultStartTime = "08:00",
                defaultEndTime = "20:00",
                payMethod = PayMethod.HOURLY,
                payAmount = 500.0,
                salaryNormHoursMonth = null,
                nightBonusType = NightBonusType.NONE,
                nightBonusValue = 0.0,
                alarmMinutesBefore = 60,
                isPaid = true,
                paidFixedPerDay = false
            )
        ),
        reminders = reminders
    )

    private fun workInfos(name: String): List<WorkInfo> =
        workManager.getWorkInfosForUniqueWork(name).get(5, TimeUnit.SECONDS)

    private fun awaitWork(
        name: String,
        timeoutMs: Long = 5_000,
        predicate: (WorkInfo) -> Boolean
    ): WorkInfo? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val found = workInfos(name).firstOrNull(predicate)
            if (found != null) return found
            Thread.sleep(50)
        }
        return workInfos(name).firstOrNull(predicate)
    }

    /** Есть ли у задачи активное (не отменённое и не завершённое) состояние. */
    private fun hasActiveWork(name: String): Boolean {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            val active = workInfos(name).any {
                it.state == WorkInfo.State.ENQUEUED ||
                    it.state == WorkInfo.State.RUNNING ||
                    it.state == WorkInfo.State.BLOCKED
            }
            if (!active) return false
            Thread.sleep(50)
        }
        return true
    }

    /** Запускает ReminderWorker через реальный WorkManager и ждёт завершения. */
    private fun runWorker(workName: String) {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInputData(ReminderWorker.inputData(TEST_REMINDER_ID, TEST_REMINDER_MESSAGE))
            .build()
        workManager.enqueueUniqueWork(workName, ExistingWorkPolicy.REPLACE, request)
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            val info = workManager.getWorkInfoById(request.id).get(2, TimeUnit.SECONDS)
            if (info != null && info.state.isFinished) return
            Thread.sleep(100)
        }
        throw AssertionError("ReminderWorker не завершился за отведённое время")
    }

    private fun activeNotificationIds(): List<Int> =
        NotificationManagerCompat.from(context).activeNotifications.map { it.id }

    private fun awaitNotification(
        id: Int,
        timeoutMs: Long = 3_000
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (activeNotificationIds().contains(id)) return true
            Thread.sleep(50)
        }
        return activeNotificationIds().contains(id)
    }

    private fun awaitNotificationsCleared(ids: List<Int>, timeoutMs: Long = 3_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val remaining = activeNotificationIds().filter { it in ids }
            if (remaining.isEmpty()) return true
            Thread.sleep(50)
        }
        return activeNotificationIds().none { it in ids }
    }

    private companion object {
        const val TEST_REMINDER_ID = 771L
        const val TEST_REMINDER_MESSAGE = "Пора"
    }
}
