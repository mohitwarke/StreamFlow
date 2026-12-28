package com.streamflow.app.playback

import com.streamflow.app.browser.DetectedSubtitleTrack
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteRenderMode
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.embeds.EmbedProvider

enum class PlaybackDecisionState {
    NO_VIDEO_STARTED,
    MONITORING_REQUESTS,
    COMPATIBLE_STREAM_DETECTED,
    UNSUPPORTED_FORMAT,
    NO_DIRECT_STREAM_EXPOSED,
    PROTECTED_PLAYBACK_CONFIRMED,
    DETECTION_FAILED,
    NATIVE_PLAYER_INIT_FAILED,
}

enum class StreamFormat {
    HLS,
    DASH,
    MP4,
    WEBM,
    MKV,
    BLOB_OR_MSE,
    PROTECTED_DRM,
    UNKNOWN,
}

data class PlaybackRequest(
    val title: String,
    val contentType: ContentType = ContentType.MOVIE,
    val directStreamUrl: String? = null,
    val directStreamMimeType: String? = null,
    val embedProvider: EmbedProvider? = null,
    val tmdbId: Int? = null,
    val imdbId: String? = null,
    val season: Int = 1,
    val episode: Int = 1,
    val websiteId: String? = null,
    val webPageUrl: String? = null,
    val preferredUserAgent: UserAgentMode? = null,
    val renderMode: WebsiteRenderMode = WebsiteRenderMode.LITE_WEB,
    val resumePositionMs: Long = 0L,
    val refererUrl: String? = null,
    val originUrl: String? = null,
    val cookieHeader: String? = null,
    val userAgent: String? = null,
    val extraHeaders: Map<String, String> = emptyMap(),
    val subtitleTracks: List<DetectedSubtitleTrack> = emptyList(),
)
