package com.streamflow.app.integrations.core

enum class ContentType(val label: String) {
    MOVIE("Movie"),
    SERIES("Series"),
    LIVE_CHANNEL("Live TV"),
}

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
    val tmdbId: Int? = null,
    val imdbId: String? = null,
    val streamUrl: String? = null,
)

data class PlaybackSource(
    val streamUrl: String,
    val title: String,
    val refererUrl: String? = null,
    val originUrl: String? = null,
    val cookieHeader: String? = null,
    val userAgent: String? = null,
)
