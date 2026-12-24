package com.streamflow.app.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.streamflow.app.data.model.HistoryEntry

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey val id: String,
    val websiteId: String?,
    val title: String,
    val url: String,
    val visitedAt: Long,
)

fun HistoryEntity.toModel(): HistoryEntry {
    return HistoryEntry(
        id = id,
        websiteId = websiteId,
        title = title,
        url = url,
        visitedAt = visitedAt,
    )
}

fun HistoryEntry.toEntity(): HistoryEntity {
    return HistoryEntity(
        id = id,
        websiteId = websiteId,
        title = title,
        url = url,
        visitedAt = visitedAt,
    )
}
