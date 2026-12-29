package com.streamflow.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WebsiteDao {

    @Query("SELECT * FROM websites ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<WebsiteEntity>>

    @Query("SELECT * FROM websites ORDER BY createdAt DESC")
    suspend fun getAll(): List<WebsiteEntity>

    @Query("SELECT * FROM websites WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WebsiteEntity?

    @Query("SELECT COUNT(*) FROM websites")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(website: WebsiteEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(websites: List<WebsiteEntity>)

    @Query(
        """
        UPDATE websites
        SET name = :name,
            url = :url,
            category = :category,
            isFavorite = :isFavorite,
            faviconUrl = :faviconUrl,
            preferredUserAgent = :preferredUserAgent,
            renderMode = :renderMode
        WHERE id = :id
        """,
    )
    suspend fun updateMetadata(
        id: String,
        name: String,
        url: String,
        category: String,
        isFavorite: Boolean,
        faviconUrl: String?,
        preferredUserAgent: String?,
        renderMode: String,
    )

    @Query("UPDATE websites SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: String, isFavorite: Boolean)

    @Query("UPDATE websites SET lastVisitedAt = :visitedAt WHERE id = :id")
    suspend fun updateLastVisited(id: String, visitedAt: Long)

    @Query("UPDATE websites SET lastVisitedAt = NULL")
    suspend fun clearAllLastVisited()

    @Query("DELETE FROM websites WHERE id = :id")
    suspend fun deleteById(id: String)
}
