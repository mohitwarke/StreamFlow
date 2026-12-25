package com.streamflow.app.integrations.core

enum class ContentType {
    MOVIE,
    SERIES,
    LIVE_CHANNEL,
}

data class StreamContent(
    val id: String,
    val title: String,
    val posterUrl: String? = null,
    val description: String? = null,
    val contentType: ContentType = ContentType.MOVIE,
    val sourceId: String,
    val releaseYear: Int? = null,
)

data class PlaybackSource(
    val streamUrl: String,
    val title: String,
    val refererUrl: String? = null,
    val originUrl: String? = null,
    val cookieHeader: String? = null,
    val userAgent: String? = null,
)
