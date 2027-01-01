package com.smenaday.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.smenaday.app.core.database.entity.ActiveSessionEntity
import kotlinx.coroutines.flow.Flow

/** Единственная активная сессия таймера смены (singleton-строка с id = 1). */
@Dao
interface ActiveSessionDao {

    @Query("SELECT * FROM active_session WHERE id = 1 LIMIT 1")
    fun observe(): Flow<ActiveSessionEntity?>

    @Query("SELECT * FROM active_session WHERE id = 1 LIMIT 1")
    suspend fun get(): ActiveSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: ActiveSessionEntity)

    @Query("DELETE FROM active_session")
    suspend fun deleteAll()
}
