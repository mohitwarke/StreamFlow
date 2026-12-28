package com.streamflow.app.playback

import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.integrations.core.StreamContent

data class PlaybackSession(
    val decisionState: PlaybackDecisionState = PlaybackDecisionState.NO_VIDEO_STARTED,
    val activeStream: DetectedMediaStream? = null,
    val lastError: String? = null,
)

data class DirectPlaybackLaunch(
    val content: StreamContent,
    val stream: DetectedMediaStream,
    val candidates: List<ResolvedStreamCandidate> = emptyList(),
    val initialCandidateIndex: Int = 0,
    val resumePositionMs: Long = 0L,
    val mediaKey: String = content.canonicalProgressKey(),
    val displayTitle: String = content.title,
)

fun StreamContent.canonicalProgressKey(season: Int? = seasonNumber, episode: Int? = episodeNumber): String {
    val baseId = tmdbId?.takeIf { it > 0 }?.let { "${contentType.name.lowercase()}-$it" }
        ?: imdbId?.takeIf { it.isNotBlank() }
        ?: id
    val epSuffix = if (season != null && episode != null && (contentType.name == "SERIES" || contentType.name == "EPISODE")) {
        "/s${season}e${episode}"
    } else {
        ""
    }
    return "streamflow://native/$baseId$epSuffix"
}
