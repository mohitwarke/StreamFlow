package com.streamflow.app.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent

@Entity(tableName = "watchlist")
data class WatchlistEntity(
    @PrimaryKey val contentId: String,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val posterUrl: String?,
    val description: String?,
    val contentType: String,
    val category: String,
    val releaseYear: Int?,
    val streamUrl: String?,
    val addedAt: Long,
)

fun WatchlistEntity.toStreamContent(): StreamContent {
    val resolvedType = ContentType.entries.find { it.name == contentType } ?: ContentType.MOVIE
    val parsedTmdbId = Regex("""^tmdb-(?:movie|series|episode)-(\d+)$""", RegexOption.IGNORE_CASE)
        .matchEntire(contentId)
        ?.groupValues
        ?.getOrNull(1)
        ?.toIntOrNull()
    val parsedImdbId = Regex("""^tt\d{5,}$""", RegexOption.IGNORE_CASE)
        .takeIf { it.matches(contentId) }
        ?.let { contentId }
    return StreamContent(
        id = contentId,
        title = title,
        posterUrl = posterUrl,
        description = description,
        contentType = resolvedType,
        sourceId = sourceId,
        sourceName = sourceName,
        category = category,
        releaseYear = releaseYear,
        tmdbId = parsedTmdbId,
        imdbId = parsedImdbId,
        streamUrl = streamUrl,
    )
}

fun StreamContent.toWatchlistEntity(addedAt: Long = System.currentTimeMillis()): WatchlistEntity {
    return WatchlistEntity(
        contentId = id,
        sourceId = sourceId,
        sourceName = sourceName,
        title = title,
        posterUrl = posterUrl,
        description = description,
        contentType = contentType.name,
        category = category,
        releaseYear = releaseYear,
        streamUrl = streamUrl,
        addedAt = addedAt,
    )
}
