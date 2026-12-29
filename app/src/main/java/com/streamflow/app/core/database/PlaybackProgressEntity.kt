package com.streamflow.app.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.streamflow.app.data.model.PlaybackProgress

@Entity(tableName = "playback_progress")
data class PlaybackProgressEntity(
    @PrimaryKey val mediaKey: String,
    val websiteId: String?,
    val title: String,
    val pageUrl: String,
    val streamUrl: String?,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "0") val isNextEpisode: Boolean = false,
    val tmdbId: Int? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
)

fun PlaybackProgressEntity.toModel(): PlaybackProgress {
    return PlaybackProgress(
        mediaKey = mediaKey,
        websiteId = websiteId,
        title = title,
        pageUrl = pageUrl,
        streamUrl = streamUrl,
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAt = updatedAt,
        isNextEpisode = isNextEpisode,
        tmdbId = tmdbId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
    )
}

fun PlaybackProgress.toEntity(): PlaybackProgressEntity {
    return PlaybackProgressEntity(
        mediaKey = mediaKey,
        websiteId = websiteId,
        title = title,
        pageUrl = pageUrl,
        streamUrl = streamUrl,
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAt = updatedAt,
        isNextEpisode = isNextEpisode,
        tmdbId = tmdbId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
    )
}
