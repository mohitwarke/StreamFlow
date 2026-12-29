package com.streamflow.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface NativeSourceDao {

    @Query("SELECT * FROM native_sources ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<NativeSourceEntity>>

    @Query("SELECT * FROM native_sources ORDER BY addedAt DESC")
    suspend fun getAll(): List<NativeSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(source: NativeSourceEntity)

    @Query("DELETE FROM native_sources WHERE id = :id")
    suspend fun deleteById(id: String)
}
