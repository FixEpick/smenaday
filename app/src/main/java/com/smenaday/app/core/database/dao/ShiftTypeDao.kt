package com.smenaday.app.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.smenaday.app.core.database.entity.ShiftPatternEntity
import com.smenaday.app.core.database.entity.ShiftTypeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ShiftTypeDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(shiftType: ShiftTypeEntity): Long

    @Update
    suspend fun update(shiftType: ShiftTypeEntity)

    @Delete
    suspend fun delete(shiftType: ShiftTypeEntity)

    @Query("SELECT * FROM shift_types WHERE profileId = :profileId")
    fun getShiftTypes(profileId: Long): Flow<List<ShiftTypeEntity>>

    @Query("SELECT * FROM shift_types WHERE id = :id")
    fun getById(id: Long): Flow<ShiftTypeEntity?>

    @Query("DELETE FROM shift_types")
    suspend fun deleteAll()
}

@Dao
interface ShiftPatternDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(pattern: ShiftPatternEntity): Long

    @Update
    suspend fun update(pattern: ShiftPatternEntity)

    @Delete
    suspend fun delete(pattern: ShiftPatternEntity)

    @Query("SELECT * FROM shift_patterns WHERE profileId = :profileId")
    fun getByProfileId(profileId: Long): Flow<ShiftPatternEntity?>

    @Query("DELETE FROM shift_patterns")
    suspend fun deleteAll()
}
