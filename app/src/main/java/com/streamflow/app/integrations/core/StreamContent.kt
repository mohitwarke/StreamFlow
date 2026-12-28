package com.streamflow.app.integrations.core

import androidx.compose.runtime.Immutable

enum class ContentType(val label: String) {
    MOVIE("Movie"),
    SERIES("Series"),
    EPISODE("Episode"),
    LIVE_CHANNEL("Live TV"),
}

@Immutable
data class StreamContent(
    val id: String,
    val title: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val description: String? = null,
    val contentType: ContentType = ContentType.MOVIE,
    val sourceId: String,
    val sourceName: String = "Native",
    val category: String = "Featured",
    val releaseYear: Int? = null,
    val rating: Double? = null,
    val imdbRating: Double? = null,
    val tmdbId: Int? = null,
    val imdbId: String? = null,
    val imdbEpisodeId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val runtimeMinutes: Int? = null,
    val genres: List<String> = emptyList(),
    val alternativeTitles: List<String> = emptyList(),
    val streamUrl: String? = null,
) {
    fun toIdentity(): ContentIdentity = ContentIdentity(
        imdbId = ImdbIdParser.normalize(imdbId),
        tmdbId = tmdbId?.takeIf { it > 0 },
        contentType = contentType.toIdentityType(),
        imdbEpisodeId = ImdbIdParser.normalize(imdbEpisodeId),
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        alternativeTitles = alternativeTitles,
    )
}

data class PlaybackSource(
    val streamUrl: String,
    val title: String,
    val refererUrl: String? = null,
    val originUrl: String? = null,
    val cookieHeader: String? = null,
    val userAgent: String? = null,
)
