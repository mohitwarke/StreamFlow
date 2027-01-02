package com.streamflow.app.browser

import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteRenderMode
import com.streamflow.app.playback.PlaybackDecisionState

enum class SpatialDirection(val jsName: String) {
    UP("up"),
    DOWN("down"),
    LEFT("left"),
    RIGHT("right"),
}

enum class MediaKeyAction(val jsName: String) {
    PLAY_PAUSE("play_pause"),
    FAST_FORWARD("fast_forward"),
    REWIND("rewind"),
}

data class BrowserLaunchRequest(
    val websiteId: String?,
    val title: String,
    val url: String,
    val preferredUserAgent: UserAgentMode? = null,
    val renderMode: WebsiteRenderMode = WebsiteRenderMode.LITE_WEB,
    val resumePositionMs: Long = 0L,
    val isEmbedPlayer: Boolean = false,
)

data class DetectedSubtitleTrack(
    val url: String,
    val label: String,
    val language: String?,
    val mimeType: String,
    val headers: Map<String, String> = emptyMap(),
)

data class DetectedMediaStream(
    val url: String,
    val refererUrl: String?,
    val originUrl: String?,
    val cookieHeader: String?,
    val userAgent: String,
    val extraHeaders: Map<String, String> = emptyMap(),
    val subtitleTracks: List<DetectedSubtitleTrack> = emptyList(),
    val mimeType: String? = null,
)

data class BrowserState(
    val currentUrl: String = "",
    val pageTitle: String = "",
    val isLoading: Boolean = true,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isFullscreenVideo: Boolean = false,
    val renderProcessCrashed: Boolean = false,
    val errorMessage: String? = null,
    val detectedMediaStream: DetectedMediaStream? = null,
    val detectedSubtitles: List<DetectedSubtitleTrack> = emptyList(),
    val decisionState: PlaybackDecisionState = PlaybackDecisionState.NO_VIDEO_STARTED,
)
