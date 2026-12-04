package com.smenaday.app.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.smenaday.app.core.database.entity.ProfileEntity
import com.smenaday.app.core.database.entity.ProfileSettingsEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(profile: ProfileEntity): Long

    @Update
    suspend fun update(profile: ProfileEntity)

    @Delete
    suspend fun delete(profile: ProfileEntity)

    @Query("SELECT * FROM profiles WHERE id = :id")
    fun getById(id: Long): Flow<ProfileEntity?>

    @Query("SELECT * FROM profiles")
    fun getAll(): Flow<List<ProfileEntity>>

    @Query("DELETE FROM profiles")
    suspend fun deleteAll()
}

@Dao
interface ProfileSettingsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(settings: ProfileSettingsEntity)

    @Update
    suspend fun update(settings: ProfileSettingsEntity)

    @Delete
    suspend fun delete(settings: ProfileSettingsEntity)

    @Query("SELECT * FROM profile_settings WHERE profileId = :profileId")
    fun getByProfileId(profileId: Long): Flow<ProfileSettingsEntity?>

    @Query("DELETE FROM profile_settings")
    suspend fun deleteAll()
}
