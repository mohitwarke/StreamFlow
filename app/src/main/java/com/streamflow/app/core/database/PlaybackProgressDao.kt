package com.streamflow.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaybackProgressDao {

    @Query("SELECT * FROM playback_progress ORDER BY updatedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress ORDER BY updatedAt DESC")
    suspend fun getAll(): List<PlaybackProgressEntity>

    @Query("SELECT * FROM playback_progress WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getByMediaKey(mediaKey: String): PlaybackProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: PlaybackProgressEntity)

    @Query("DELETE FROM playback_progress WHERE mediaKey = :mediaKey")
    suspend fun deleteByMediaKey(mediaKey: String)

    @Query(
        """
        DELETE FROM playback_progress
        WHERE websiteId IS NULL
          AND mediaKey != :keepMediaKey
          AND LOWER(TRIM(title)) = LOWER(TRIM(:title))
        """,
    )
    suspend fun deleteDuplicateNativeEntries(keepMediaKey: String, title: String)

    @Query("DELETE FROM playback_progress")
    suspend fun clearAll()

    @Query(
        """
        DELETE FROM playback_progress
        WHERE mediaKey NOT IN (
            SELECT mediaKey FROM playback_progress ORDER BY updatedAt DESC LIMIT :keepCount
        )
        """,
    )
    suspend fun pruneOld(keepCount: Int = 25)
}
