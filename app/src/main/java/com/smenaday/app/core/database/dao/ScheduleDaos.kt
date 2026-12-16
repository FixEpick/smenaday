package com.smenaday.app.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.smenaday.app.core.database.entity.DayOverrideEntity
import com.smenaday.app.core.database.entity.NoteEntity
import com.smenaday.app.core.database.entity.ReminderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DayOverrideDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(override: DayOverrideEntity): Long

    @Update
    suspend fun update(override: DayOverrideEntity)

    @Delete
    suspend fun delete(override: DayOverrideEntity)

    @Query(
        "SELECT * FROM day_overrides WHERE profileId = :profileId " +
            "AND dateUtc BETWEEN :startUtc AND :endUtc"
    )
    fun getOverridesForMonth(
        profileId: Long,
        startUtc: Long,
        endUtc: Long
    ): Flow<List<DayOverrideEntity>>

    @Query("SELECT * FROM day_overrides WHERE profileId = :profileId")
    suspend fun getAllByProfile(profileId: Long): List<DayOverrideEntity>

    @Query("DELETE FROM day_overrides")
    suspend fun deleteAll()
}

@Dao
interface NoteDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(note: NoteEntity): Long

    @Delete
    suspend fun delete(note: NoteEntity)

    @Query("SELECT * FROM notes WHERE profileId = :profileId AND dateUtc = :dateUtc ORDER BY position")
    fun getNotes(profileId: Long, dateUtc: Long): Flow<List<NoteEntity>>

    @Query(
        "SELECT * FROM notes WHERE profileId = :profileId " +
            "AND dateUtc BETWEEN :startUtc AND :endUtc ORDER BY dateUtc, position"
    )
    fun getNotesInRange(profileId: Long, startUtc: Long, endUtc: Long): Flow<List<NoteEntity>>

    /**
     * Заметки в диапазоне + все ежегодно повторяющиеся заметки
     * (их раскладывает по датам CalendarViewModel).
     */
    @Query(
        "SELECT * FROM notes WHERE profileId = :profileId " +
            "AND (dateUtc BETWEEN :startUtc AND :endUtc OR isYearlyRecurring = 1) " +
            "ORDER BY dateUtc, position"
    )
    fun getNotesInRangeOrRecurring(
        profileId: Long,
        startUtc: Long,
        endUtc: Long
    ): Flow<List<NoteEntity>>

    @Query("DELETE FROM notes")
    suspend fun deleteAll()
}

@Dao
interface ReminderDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(reminder: ReminderEntity): Long

    @Update
    suspend fun update(reminder: ReminderEntity)

    @Delete
    suspend fun delete(reminder: ReminderEntity)

    @Query("SELECT * FROM reminders WHERE profileId = :profileId")
    fun getByProfileId(profileId: Long): Flow<List<ReminderEntity>>

    @Query("DELETE FROM reminders")
    suspend fun deleteAll()
}
