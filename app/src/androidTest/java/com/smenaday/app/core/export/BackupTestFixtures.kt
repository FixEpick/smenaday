package com.smenaday.app.core.export

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationManagerCompat
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.smenaday.app.core.database.AppDatabase
import com.smenaday.app.core.database.entity.ActiveSessionEntity
import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.database.entity.NoteEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ReminderEntity
import com.smenaday.app.core.database.entity.SessionHistoryEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.TaxDisplayMode
import com.smenaday.app.core.timer.SessionNotifier

/**
 * Общие фикстуры для instrumented-тестов полного бэкапа (ProfileTransfer):
 * построение сущностей, наполнение БД, очистка и проверка уведомлений.
 */
internal object BackupTestFixtures {

    /** Id ongoing-уведомления сессии (SessionNotifier.NOTIF_ID_SESSION). */
    const val SESSION_NOTIFICATION_ID = 1002

    /** Бэкап одного профиля без истории — формат старых файлов версии 1. */
    val legacyV1Json = """
        {
          "version": 1,
          "exportedAt": 1700000000000,
          "profiles": [
            {
              "id": 3,
              "externalId": "legacy-ext",
              "name": "Legacy",
              "isOwn": true,
              "color": "#112233",
              "createdAt": 1000,
              "updatedAt": 2000,
              "deviceId": "dev-legacy"
            }
          ]
        }
    """.trimIndent()

    fun createInMemoryDb(context: Context): AppDatabase =
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    fun profileEntity(
        id: Long,
        name: String = "Профиль $id",
        externalId: String = "ext-$id"
    ) = ProfileEntity(
        id = id,
        externalId = externalId,
        name = name,
        isOwn = true,
        color = "#112233",
        createdAt = 1000L,
        updatedAt = 2000L,
        deviceId = "dev-$id"
    )

    fun shiftTypeEntity(id: Long, profileId: Long, category: ShiftCategory) = ShiftTypeEntity(
        id = id,
        profileId = profileId,
        category = category,
        displayName = category.name,
        color = "#00AA00",
        defaultStartTime = "08:00",
        defaultEndTime = "20:00",
        payMethod = PayMethod.HOURLY,
        payAmount = 500.0,
        salaryNormHoursMonth = null,
        nightBonusType = NightBonusType.PERCENT,
        nightBonusValue = 20.0,
        alarmMinutesBefore = 30,
        isPaid = true,
        paidFixedPerDay = false,
        isFullNightShift = false,
        isSalaryDerived = false,
        defaultBreakMinutes = 15
    )

    fun sessionEntity(
        id: Long,
        profileId: Long = 1,
        dateUtc: Long = 1_700_000_000_000L,
        shiftTypeId: Long? = profileId * 10 + 1,
        entryId: Long? = profileId * 100 + 1,
        startedAt: Long = 1_700_000_000_000L,
        endedAt: Long = 1_700_003_600_000L,
        pausedTotalMs: Long = 0L,
        breakMinutes: Int = 0,
        plannedMinutes: Int = 480,
        workedMinutes: Int = 480
    ) = SessionHistoryEntity(
        id = id,
        profileId = profileId,
        dateUtc = dateUtc,
        shiftTypeId = shiftTypeId,
        entryId = entryId,
        startedAt = startedAt,
        endedAt = endedAt,
        pausedTotalMs = pausedTotalMs,
        breakMinutes = breakMinutes,
        plannedMinutes = plannedMinutes,
        workedMinutes = workedMinutes
    )

    /** Профиль со всеми дочерними таблицами (без истории). */
    suspend fun seedProfile(
        target: AppDatabase,
        id: Long = 1,
        name: String = "Профиль $id",
        externalId: String = "ext-$id"
    ) {
        target.profileDao().insert(profileEntity(id, name, externalId))
        target.profileSettingsDao().insert(
            ProfileSettingsEntity(
                profileId = id,
                currencySymbol = "₽",
                taxPercent = 13.0,
                taxDisplayMode = TaxDisplayMode.BOTH,
                hourPrecision = HourPrecision.MIN_15,
                nightIntervalStart = "22:00",
                nightIntervalEnd = "06:00",
                payMode = PayMode.MONTHLY_FIXED,
                monthlySalary = 60_000.0,
                salaryShiftTypeIds = "${id * 10 + 1}"
            )
        )
        target.shiftPatternDao().insert(
            ShiftPatternEntity(
                profileId = id,
                anchorDateUtc = 1_700_000_000_000L,
                cycleLength = 2,
                sequence = "DAY,OFF",
                startDateUtc = 1_700_000_000_000L
            )
        )
        target.shiftTypeDao().insert(shiftTypeEntity(id * 10 + 1, id, ShiftCategory.DAY))
        target.shiftTypeDao().insert(shiftTypeEntity(id * 10 + 2, id, ShiftCategory.NIGHT))
        target.dayEntryDao().insert(
            DayEntryEntity(
                id = id * 100 + 1,
                profileId = id,
                dateUtc = 1_700_000_000_000L,
                sortOrder = 0,
                shiftTypeId = id * 10 + 1,
                customStartTime = "09:00",
                customEndTime = "21:00",
                manualAlarmTime = "08:15",
                customPayAmount = 1234.5,
                breakMinutes = 30
            )
        )
        target.noteDao().insert(
            NoteEntity(
                id = id * 1000 + 1,
                profileId = id,
                dateUtc = 1_700_000_000_000L,
                position = 0,
                text = "заметка $id",
                isYearlyRecurring = false
            )
        )
        target.reminderDao().insert(
            ReminderEntity(
                id = id * 1000 + 2,
                profileId = id,
                dateUtc = 1_700_000_000_000L,
                timeOfDay = "08:00",
                message = "Подъём",
                isEnabled = true
            )
        )
    }

    suspend fun wipe(target: AppDatabase) {
        target.sessionHistoryDao().deleteAll()
        target.activeSessionDao().deleteAll()
        target.dayEntryDao().deleteAll()
        target.noteDao().deleteAll()
        target.reminderDao().deleteAll()
        target.shiftTypeDao().deleteAll()
        target.shiftPatternDao().deleteAll()
        target.profileSettingsDao().deleteAll()
        target.profileDao().deleteAll()
    }

    suspend fun exportJson(target: AppDatabase): String =
        String(ProfileTransfer.exportFullDatabaseBackup(target), Charsets.UTF_8)

    fun activeSessionForProfileOne() = ActiveSessionEntity(
        profileId = 1,
        shiftTypeId = 11,
        entryId = 101,
        dateUtc = 1_700_000_000_000L,
        startedAt = System.currentTimeMillis(),
        plannedEndAt = System.currentTimeMillis() + 3_600_000L
    )

    /** Ids активных уведомлений сессии таймера у приложения. */
    fun activeSessionNotificationIds(context: Context): List<Int> =
        NotificationManagerCompat.from(context).activeNotifications
            .filter { it.id == SESSION_NOTIFICATION_ID }
            .map { it.id }

    /** Выдаёт POST_NOTIFICATIONS (API 33+), чтобы проверять отмену уведомлений. */
    fun grantNotificationPermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        runCatching {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val descriptor = instrumentation.uiAutomation.executeShellCommand(
                "pm grant ${context.packageName} ${Manifest.permission.POST_NOTIFICATIONS}"
            )
            // Читаем вывод до EOF: executeShellCommand асинхронен, и без этого
            // команда pm grant могла не завершиться к моменту show().
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }
    }

    /**
     * Показывает уведомление сессии и ждёт, пока NotificationManager его зарегистрирует.
     * notify() и выдача разрешения через shell асинхронны, поэтому сразу после
     * [SessionNotifier.show] список activeNotifications может быть ещё пуст.
     */
    fun awaitSessionNotification(
        context: Context,
        session: ActiveSessionEntity,
        timeoutMs: Long = 3_000
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            if (activeSessionNotificationIds(context).isNotEmpty()) return true
            if (System.currentTimeMillis() >= deadline) return false
            SessionNotifier.show(context, session)
            Thread.sleep(50)
        }
    }
}
