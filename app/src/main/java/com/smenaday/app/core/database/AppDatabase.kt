package com.smenaday.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.smenaday.app.core.database.dao.ActiveSessionDao
import com.smenaday.app.core.database.dao.DayEntryDao
import com.smenaday.app.core.database.dao.NoteDao
import com.smenaday.app.core.database.dao.ProfileDao
import com.smenaday.app.core.database.dao.ProfileSettingsDao
import com.smenaday.app.core.database.dao.ReminderDao
import com.smenaday.app.core.database.dao.SessionHistoryDao
import com.smenaday.app.core.database.dao.ShiftPatternDao
import com.smenaday.app.core.database.dao.ShiftTypeDao
import com.smenaday.app.core.database.entity.ActiveSessionEntity
import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.database.entity.NoteEntity
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import com.smenaday.app.core.database.entity.ReminderEntity
import com.smenaday.app.core.database.entity.SessionHistoryEntity
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity

@Database(
    entities = [
        ProfileEntity::class,
        ProfileSettingsEntity::class,
        ShiftTypeEntity::class,
        ShiftPatternEntity::class,
        DayEntryEntity::class,
        NoteEntity::class,
        ReminderEntity::class,
        ActiveSessionEntity::class,
        SessionHistoryEntity::class
    ],
    version = 11,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun profileDao(): ProfileDao
    abstract fun profileSettingsDao(): ProfileSettingsDao
    abstract fun shiftTypeDao(): ShiftTypeDao
    abstract fun shiftPatternDao(): ShiftPatternDao
    abstract fun dayEntryDao(): DayEntryDao
    abstract fun noteDao(): NoteDao
    abstract fun reminderDao(): ReminderDao
    abstract fun activeSessionDao(): ActiveSessionDao
    abstract fun sessionHistoryDao(): SessionHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "smenaday.db"
                ).addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                    MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11
                ).build().also { INSTANCE = it }
            }
        }

        /** v1 → v2: дата начала графика в shift_patterns. */
        internal val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE shift_patterns ADD COLUMN startDateUtc INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        /** v2 → v3: режим оплаты и фиксированный оклад в profile_settings. */
        internal val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE profile_settings ADD COLUMN payMode TEXT NOT NULL DEFAULT 'BY_SHIFT'"
                )
                db.execSQL(
                    "ALTER TABLE profile_settings ADD COLUMN monthlySalary REAL NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE profile_settings ADD COLUMN salaryShiftTypeIds TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        /** v3 → v4: своя оплата за конкретный день в day_overrides. */
        internal val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE day_overrides ADD COLUMN customPayAmount REAL"
                )
            }
        }

        /**
         * v4 → v5: ежегодные заметки (notes.isYearlyRecurring),
         * полные ночные смены (shift_types.isFullNightShift) и
         * динамическая цена от оклада (shift_types.isSalaryDerived).
         */
        internal val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE notes ADD COLUMN isYearlyRecurring INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE shift_types ADD COLUMN isFullNightShift INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE shift_types ADD COLUMN isSalaryDerived INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        /**
         * v5 → v6: для существующих типов смен категории «Ночь» включаем
         * признак «полная ночная смена» — все часы смены идут в ночные.
         */
        internal val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "UPDATE shift_types SET isFullNightShift = 1 WHERE category = 'NIGHT'"
                )
            }
        }

        /**
         * v6 → v7: сбрасываем «полную ночную смену» у всех категорий, кроме «Ночи».
         *
         * Флаг мог быть случайно включён в редакторе типа смены у «Дня» или
         * «Подработки» — тогда все их часы падали в ночные (9 ночных смен
         * превращались в 132 ночных часа). Пользователь может включить флаг
         * обратно вручную — приложение его учитывает.
         */
        internal val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "UPDATE shift_types SET isFullNightShift = 0 " +
                        "WHERE category != 'NIGHT' AND isFullNightShift = 1"
                )
            }
        }

        /** v7 → v8: перерывы (defaultBreakMinutes в shift_types и breakMinutes в day_overrides). */
        internal val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE shift_types ADD COLUMN defaultBreakMinutes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE day_overrides ADD COLUMN breakMinutes INTEGER")
            }
        }

        /** v8 → v9: активная сессия таймера смены (clock-in / pause / clock-out). */
        internal val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `active_session` (" +
                        "`id` INTEGER NOT NULL, `profileId` INTEGER NOT NULL, " +
                        "`shiftTypeId` INTEGER, `dateUtc` INTEGER NOT NULL, " +
                        "`startedAt` INTEGER NOT NULL, `pausedAt` INTEGER, " +
                        "`pausedTotalMs` INTEGER NOT NULL, `plannedEndAt` INTEGER, " +
                        "PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_active_session_profileId` " +
                        "ON `active_session` (`profileId`)"
                )
            }
        }

        /**
         * v9 → v10: несколько слотов в дне.
         * day_overrides → day_entries с sortOrder; unique-индекс снимается.
         * В active_session добавляется entryId для точечного обновления слота.
         */
        internal val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `day_entries` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`profileId` INTEGER NOT NULL, `dateUtc` INTEGER NOT NULL, " +
                        "`sortOrder` INTEGER NOT NULL, `shiftTypeId` INTEGER NOT NULL, " +
                        "`customStartTime` TEXT, `customEndTime` TEXT, " +
                        "`manualAlarmTime` TEXT, `customPayAmount` REAL, " +
                        "`breakMinutes` INTEGER, " +
                        "FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`shiftTypeId`) REFERENCES `shift_types`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "INSERT INTO `day_entries` (id, profileId, dateUtc, sortOrder, " +
                        "shiftTypeId, customStartTime, customEndTime, manualAlarmTime, " +
                        "customPayAmount, breakMinutes) " +
                        "SELECT id, profileId, dateUtc, 0, shiftTypeId, customStartTime, " +
                        "customEndTime, manualAlarmTime, customPayAmount, breakMinutes " +
                        "FROM `day_overrides`"
                )
                db.execSQL("DROP TABLE `day_overrides`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_day_entries_profileId_dateUtc` " +
                        "ON `day_entries` (`profileId`, `dateUtc`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_day_entries_shiftTypeId` " +
                        "ON `day_entries` (`shiftTypeId`)"
                )
                db.execSQL("ALTER TABLE `active_session` ADD COLUMN `entryId` INTEGER")
            }
        }

        /** v10 → v11: история завершённых сессий таймера для блока «План / Факт». */
        internal val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `session_history` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`profileId` INTEGER NOT NULL, `dateUtc` INTEGER NOT NULL, " +
                        "`shiftTypeId` INTEGER, `entryId` INTEGER, " +
                        "`startedAt` INTEGER NOT NULL, `endedAt` INTEGER NOT NULL, " +
                        "`pausedTotalMs` INTEGER NOT NULL, `breakMinutes` INTEGER NOT NULL, " +
                        "`plannedMinutes` INTEGER NOT NULL, `workedMinutes` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_session_history_profileId_dateUtc` " +
                        "ON `session_history` (`profileId`, `dateUtc`)"
                )
            }
        }
    }
}
