package com.smenaday.app.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Проверка миграций Room 1→4 на реальных схемах (app/schemas).
 * Схемы подключены как androidTest assets (см. build.gradle.kts).
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val TEST_DB = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    @Test
    fun migrate1To4_empty() {
        helper.createDatabase(TEST_DB, 1).apply {
            close()
        }
        val db = helper.runMigrationsAndValidate(
            TEST_DB, 4, true,
            AppDatabase.MIGRATION_1_2,
            AppDatabase.MIGRATION_2_3,
            AppDatabase.MIGRATION_3_4
        )
        db.close()
    }

    @Test
    fun migrate1To5_empty() {
        helper.createDatabase(TEST_DB, 1).apply { close() }
        val db = helper.runMigrationsAndValidate(
            TEST_DB, 5, true,
            AppDatabase.MIGRATION_1_2,
            AppDatabase.MIGRATION_2_3,
            AppDatabase.MIGRATION_3_4,
            AppDatabase.MIGRATION_4_5
        )
        db.close()
    }

    @Test
    fun migrate1To6_empty() {
        helper.createDatabase(TEST_DB, 1).apply { close() }
        val db = helper.runMigrationsAndValidate(
            TEST_DB, 6, true,
            AppDatabase.MIGRATION_1_2,
            AppDatabase.MIGRATION_2_3,
            AppDatabase.MIGRATION_3_4,
            AppDatabase.MIGRATION_4_5,
            AppDatabase.MIGRATION_5_6
        )
        db.close()
    }

    @Test
    fun migrate1To7_empty() {
        helper.createDatabase(TEST_DB, 1).apply { close() }
        val db = helper.runMigrationsAndValidate(
            TEST_DB, 7, true,
            AppDatabase.MIGRATION_1_2,
            AppDatabase.MIGRATION_2_3,
            AppDatabase.MIGRATION_3_4,
            AppDatabase.MIGRATION_4_5,
            AppDatabase.MIGRATION_5_6,
            AppDatabase.MIGRATION_6_7
        )
        db.close()
    }

    @Test
    fun migrate6To7_resetsFullNightShiftForNonNightCategories() {
        // v6: флаг «полная ночная смена» включён у «Ночи», «Дня» и «Подработки»
        helper.createDatabase(TEST_DB, 6).apply {
            execSQL(
                "INSERT INTO profiles (id, externalId, name, isOwn, color, createdAt, updatedAt, deviceId) " +
                    "VALUES (1, 'ext', 'Test', 1, '#FF0000', 0, 0, 'dev')"
            )
            listOf(
                Triple(10, "NIGHT", "20:00"),
                Triple(11, "DAY", "08:00"),
                Triple(12, "PART_TIME", "10:00")
            ).forEach { (id, category, start) ->
                execSQL(
                    "INSERT INTO shift_types (id, profileId, category, displayName, color, " +
                        "defaultStartTime, defaultEndTime, payMethod, payAmount, " +
                        "salaryNormHoursMonth, nightBonusType, nightBonusValue, " +
                        "alarmMinutesBefore, isPaid, paidFixedPerDay, isFullNightShift, " +
                        "isSalaryDerived) " +
                        "VALUES ($id, 1, '$category', '$category', '#00FF00', '$start', '20:00', " +
                        "'HOURLY', 100.0, NULL, 'NONE', 0.0, 60, 1, 0, 1, 0)"
                )
            }
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB, 7, true, AppDatabase.MIGRATION_6_7
        )

        // «Ночь» сохраняет флаг, «День» и «Подработка» — сброшены
        db.query("SELECT id, isFullNightShift FROM shift_types ORDER BY id").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(10, c.getInt(0))
            assertEquals(1, c.getInt(1))
            assertTrue(c.moveToNext())
            assertEquals(11, c.getInt(0))
            assertEquals(0, c.getInt(1))
            assertTrue(c.moveToNext())
            assertEquals(12, c.getInt(0))
            assertEquals(0, c.getInt(1))
        }
        db.close()
    }

    @Test
    fun migrate5To6_enablesFullNightShiftForNightCategoryOnly() {
        // v5: у типов смен есть флаги, но isFullNightShift = 0 у всех
        helper.createDatabase(TEST_DB, 5).apply {
            execSQL(
                "INSERT INTO profiles (id, externalId, name, isOwn, color, createdAt, updatedAt, deviceId) " +
                    "VALUES (1, 'ext', 'Test', 1, '#FF0000', 0, 0, 'dev')"
            )
            execSQL(
                "INSERT INTO shift_types (id, profileId, category, displayName, color, " +
                    "defaultStartTime, defaultEndTime, payMethod, payAmount, salaryNormHoursMonth, " +
                    "nightBonusType, nightBonusValue, alarmMinutesBefore, isPaid, paidFixedPerDay, " +
                    "isFullNightShift, isSalaryDerived) " +
                    "VALUES (10, 1, 'NIGHT', 'Night', '#00FF00', '20:00', '08:00', 'HOURLY', " +
                    "100.0, NULL, 'NONE', 0.0, 60, 1, 0, 0, 0)"
            )
            execSQL(
                "INSERT INTO shift_types (id, profileId, category, displayName, color, " +
                    "defaultStartTime, defaultEndTime, payMethod, payAmount, salaryNormHoursMonth, " +
                    "nightBonusType, nightBonusValue, alarmMinutesBefore, isPaid, paidFixedPerDay, " +
                    "isFullNightShift, isSalaryDerived) " +
                    "VALUES (11, 1, 'DAY', 'Day', '#0000FF', '08:00', '20:00', 'HOURLY', " +
                    "100.0, NULL, 'NONE', 0.0, 60, 1, 0, 0, 0)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB, 6, true, AppDatabase.MIGRATION_5_6
        )

        db.query("SELECT isFullNightShift FROM shift_types WHERE id = 10").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        db.query("SELECT isFullNightShift FROM shift_types WHERE id = 11").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.close()
    }

    @Test
    fun migrate4To5_addsRecurringNoteAndShiftFlagsWithDefaults() {
        // v4: notes без isYearlyRecurring, shift_types без isFullNightShift/isSalaryDerived
        helper.createDatabase(TEST_DB, 4).apply {
            execSQL(
                "INSERT INTO profiles (id, externalId, name, isOwn, color, createdAt, updatedAt, deviceId) " +
                    "VALUES (1, 'ext', 'Test', 1, '#FF0000', 0, 0, 'dev')"
            )
            execSQL(
                "INSERT INTO shift_types (id, profileId, category, displayName, color, " +
                    "defaultStartTime, defaultEndTime, payMethod, payAmount, salaryNormHoursMonth, " +
                    "nightBonusType, nightBonusValue, alarmMinutesBefore, isPaid, paidFixedPerDay) " +
                    "VALUES (10, 1, 'NIGHT', 'Night', '#00FF00', '20:00', '08:00', 'HOURLY', 100.0, " +
                    "NULL, 'NONE', 0.0, 60, 1, 0)"
            )
            execSQL(
                "INSERT INTO notes (id, profileId, dateUtc, position, text) " +
                    "VALUES (7, 1, 1700000000000, 0, 'note')"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB, 5, true, AppDatabase.MIGRATION_4_5
        )

        db.query("SELECT isFullNightShift, isSalaryDerived FROM shift_types WHERE id = 10")
            .use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
                assertEquals(0, c.getInt(1))
            }
        db.query("SELECT isYearlyRecurring FROM notes WHERE id = 7").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.close()
    }

    @Test
    fun migrate3To4_preservesOverridesAndAddsCustomPay() {
        // v3: day_overrides без customPayAmount
        helper.createDatabase(TEST_DB, 3).apply {
            execSQL(
                "INSERT INTO profiles (id, externalId, name, isOwn, color, createdAt, updatedAt, deviceId) " +
                    "VALUES (1, 'ext', 'Test', 1, '#FF0000', 0, 0, 'dev')"
            )
            execSQL(
                "INSERT INTO shift_types (id, profileId, category, displayName, color, defaultStartTime, " +
                    "defaultEndTime, payMethod, payAmount, salaryNormHoursMonth, nightBonusType, " +
                    "nightBonusValue, alarmMinutesBefore, isPaid, paidFixedPerDay) " +
                    "VALUES (10, 1, 'DAY', 'Day', '#00FF00', '08:00', '20:00', 'HOURLY', 100.0, NULL, " +
                    "'NONE', 0.0, 60, 1, 0)"
            )
            execSQL(
                "INSERT INTO day_overrides (id, profileId, dateUtc, shiftTypeId, customStartTime, " +
                    "customEndTime, manualAlarmTime) VALUES (5, 1, 1700000000000, 10, NULL, NULL, NULL)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB, 4, true, AppDatabase.MIGRATION_3_4
        )

        db.query("SELECT customPayAmount FROM day_overrides WHERE id = 5").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
        }
        db.close()
    }

    @Test
    fun migrate8To9_createsActiveSessionTable() {
        // v8: таблицы активной сессии таймера смены ещё нет
        helper.createDatabase(TEST_DB, 8).apply {
            execSQL(
                "INSERT INTO profiles (id, externalId, name, isOwn, color, createdAt, updatedAt, deviceId) " +
                    "VALUES (1, 'ext', 'Test', 1, '#FF0000', 0, 0, 'dev')"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB, 9, true, AppDatabase.MIGRATION_8_9
        )

        db.query("SELECT COUNT(*) FROM active_session").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.execSQL(
            "INSERT INTO active_session " +
                "(id, profileId, shiftTypeId, dateUtc, startedAt, pausedAt, pausedTotalMs, plannedEndAt) " +
                "VALUES (1, 1, NULL, 0, 1000, NULL, 0, NULL)"
        )
        db.query("SELECT startedAt, pausedTotalMs FROM active_session WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1000L, c.getLong(0))
            assertEquals(0L, c.getLong(1))
        }
        db.close()
    }

    @Test
    fun migrate2To3_addsPayModeColumnsWithDefaults() {
        helper.createDatabase(TEST_DB, 2).apply {
            execSQL(
                "INSERT INTO profiles (id, externalId, name, isOwn, color, createdAt, updatedAt, deviceId) " +
                    "VALUES (1, 'ext', 'Test', 1, '#FF0000', 0, 0, 'dev')"
            )
            execSQL(
                "INSERT INTO profile_settings (profileId, currencySymbol, taxPercent, taxDisplayMode, " +
                    "hourPrecision, nightIntervalStart, nightIntervalEnd) " +
                    "VALUES (1, '₽', 13.0, 'BEFORE', 'MIN', '22:00', '06:00')"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB, 3, true, AppDatabase.MIGRATION_2_3
        )

        db.query("SELECT payMode, monthlySalary, salaryShiftTypeIds FROM profile_settings WHERE profileId = 1")
            .use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("BY_SHIFT", c.getString(0))
                assertEquals(0.0, c.getDouble(1), 0.001)
                assertEquals("", c.getString(2))
            }
        db.close()
    }

    @Test
    fun migrate10To11_createsSessionHistoryTable() {
        // v10: таблицы истории завершённых сессий таймера ещё нет
        helper.createDatabase(TEST_DB, 10).apply {
            execSQL(
                "INSERT INTO profiles (id, externalId, name, isOwn, color, createdAt, updatedAt, deviceId) " +
                    "VALUES (1, 'ext', 'Test', 1, '#FF0000', 0, 0, 'dev')"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB, 11, true, AppDatabase.MIGRATION_10_11
        )

        db.query("SELECT COUNT(*) FROM session_history").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.execSQL(
            "INSERT INTO session_history " +
                "(profileId, dateUtc, shiftTypeId, entryId, startedAt, endedAt, " +
                "pausedTotalMs, breakMinutes, plannedMinutes, workedMinutes) " +
                "VALUES (1, 1700000000000, NULL, NULL, 1000, 2000, 0, 30, 480, 450)"
        )
        db.query(
            "SELECT plannedMinutes, workedMinutes FROM session_history " +
                "WHERE profileId = 1"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(480, c.getInt(0))
            assertEquals(450, c.getInt(1))
        }
        // Удаление профиля каскадно удаляет историю сессий
        db.execSQL("DELETE FROM profiles WHERE id = 1")
        db.query("SELECT COUNT(*) FROM session_history").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.close()
    }

    @Test
    fun migrate9To10_preservesOverridesAsEntries() {
        helper.createDatabase(TEST_DB, 9).apply {
            execSQL(
                "INSERT INTO profiles (id, externalId, name, isOwn, color, createdAt, updatedAt, deviceId) " +
                    "VALUES (1, 'ext', 'Test', 1, '#FF0000', 0, 0, 'dev')"
            )
            execSQL(
                "INSERT INTO shift_types (id, profileId, category, displayName, color, " +
                    "defaultStartTime, defaultEndTime, payMethod, payAmount, salaryNormHoursMonth, " +
                    "nightBonusType, nightBonusValue, alarmMinutesBefore, isPaid, paidFixedPerDay, " +
                    "isFullNightShift, isSalaryDerived, defaultBreakMinutes) " +
                    "VALUES (10, 1, 'DAY', 'Day', '#00FF00', '08:00', '20:00', 'HOURLY', 100.0, NULL, " +
                    "'NONE', 0.0, 60, 1, 0, 0, 0, 30)"
            )
            execSQL(
                "INSERT INTO day_overrides (id, profileId, dateUtc, shiftTypeId, customStartTime, " +
                    "customEndTime, manualAlarmTime, customPayAmount, breakMinutes) " +
                    "VALUES (5, 1, 1700000000000, 10, '09:00', '21:00', '08:15', 8250.0, 45)"
            )
            execSQL(
                "INSERT INTO active_session (id, profileId, shiftTypeId, dateUtc, startedAt, " +
                    "pausedAt, pausedTotalMs, plannedEndAt) " +
                    "VALUES (1, 1, 10, 1700000000000, 1000, NULL, 0, NULL)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(
            TEST_DB, 10, true, AppDatabase.MIGRATION_9_10
        )

        db.query(
            "SELECT id, profileId, dateUtc, sortOrder, shiftTypeId, customStartTime, " +
                "customEndTime, manualAlarmTime, customPayAmount, breakMinutes FROM day_entries"
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(5L, c.getLong(0))
            assertEquals(1L, c.getLong(1))
            assertEquals(1700000000000L, c.getLong(2))
            assertEquals(0, c.getInt(3))
            assertEquals(10L, c.getLong(4))
            assertEquals("09:00", c.getString(5))
            assertEquals("21:00", c.getString(6))
            assertEquals("08:15", c.getString(7))
            assertEquals(8250.0, c.getDouble(8), 0.001)
            assertEquals(45, c.getInt(9))
        }

        // После снятия unique два слота на одну дату допустимы
        db.execSQL(
            "INSERT INTO day_entries (profileId, dateUtc, sortOrder, shiftTypeId, " +
                "customStartTime, customEndTime, manualAlarmTime, customPayAmount, breakMinutes) " +
                "VALUES (1, 1700000000000, 1, 10, NULL, NULL, NULL, NULL, NULL)"
        )
        db.query("SELECT COUNT(*) FROM day_entries WHERE dateUtc = 1700000000000").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(2, c.getInt(0))
        }
        db.query("SELECT entryId FROM active_session WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
        }
        db.close()
    }
}
