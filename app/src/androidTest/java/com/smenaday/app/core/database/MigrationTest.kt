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
}
