package com.smenaday.app.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.smenaday.app.core.database.entity.DayEntryEntity
import com.smenaday.app.core.database.entity.NoteEntity
import com.smenaday.app.core.database.entity.ReminderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DayEntryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: DayEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entries: List<DayEntryEntity>)

    @Update
    suspend fun update(entry: DayEntryEntity)

    @Delete
    suspend fun delete(entry: DayEntryEntity)

    @Query(
        "SELECT * FROM day_entries WHERE profileId = :profileId " +
            "AND dateUtc BETWEEN :startUtc AND :endUtc ORDER BY dateUtc, sortOrder, id"
    )
    fun getEntriesForMonth(
        profileId: Long,
        startUtc: Long,
        endUtc: Long
    ): Flow<List<DayEntryEntity>>

    @Query(
        "SELECT * FROM day_entries WHERE profileId = :profileId AND dateUtc = :dateUtc " +
            "ORDER BY sortOrder, id"
    )
    suspend fun getByDate(profileId: Long, dateUtc: Long): List<DayEntryEntity>

    @Query("SELECT * FROM day_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DayEntryEntity?

    @Query("SELECT * FROM day_entries WHERE profileId = :profileId ORDER BY dateUtc, sortOrder, id")
    suspend fun getAllByProfile(profileId: Long): List<DayEntryEntity>

    @Query("DELETE FROM day_entries WHERE profileId = :profileId AND dateUtc = :dateUtc")
    suspend fun deleteByDate(profileId: Long, dateUtc: Long)

    /** Удалить слоты сразу на нескольких датах (батч для копирования/мультивыбора). */
    @Query("DELETE FROM day_entries WHERE profileId = :profileId AND dateUtc IN (:dates)")
    suspend fun deleteByDates(profileId: Long, dates: List<Long>)

    @Query("DELETE FROM day_entries")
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

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ReminderEntity?

    @Query("DELETE FROM reminders")
    suspend fun deleteAll()
}
