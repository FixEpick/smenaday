package com.smenaday.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.smenaday.app.core.database.entity.SessionHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionHistoryDao {
    @Insert
    suspend fun insert(session: SessionHistoryEntity): Long

    @Query(
        "SELECT * FROM session_history WHERE profileId = :profileId " +
            "AND dateUtc BETWEEN :startUtc AND :endUtc ORDER BY dateUtc, id"
    )
    fun getForPeriod(
        profileId: Long,
        startUtc: Long,
        endUtc: Long
    ): Flow<List<SessionHistoryEntity>>

    @Query(
        "SELECT * FROM session_history WHERE profileId = :profileId " +
            "ORDER BY dateUtc, id"
    )
    suspend fun getAllByProfile(profileId: Long): List<SessionHistoryEntity>

    @Query("DELETE FROM session_history")
    suspend fun deleteAll()
}
