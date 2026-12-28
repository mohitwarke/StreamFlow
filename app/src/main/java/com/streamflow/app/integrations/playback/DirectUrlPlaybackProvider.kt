package com.streamflow.app.integrations.playback

import com.streamflow.app.browser.BrowserPolicy
import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.playback.PlaybackCompatibilityChecker
import com.streamflow.app.playback.PlaybackDecisionState
import com.streamflow.app.playback.PlaybackRequest
import com.streamflow.app.playback.PlaybackResult

class DirectUrlPlaybackProvider : NativePlaybackProvider {

    override val providerId: String = "direct-url"
    override val displayName: String = "Direct Native Stream"

    override fun supports(request: PlaybackRequest): Boolean {
        return !request.directStreamUrl.isNullOrBlank()
    }

    override suspend fun resolve(request: PlaybackRequest): PlaybackResult {
        val rawUrl = request.directStreamUrl?.trim()
        if (rawUrl.isNullOrEmpty()) {
            return PlaybackResult.Unavailable("No direct stream URL provided", PlaybackDecisionState.NO_DIRECT_STREAM_EXPOSED)
        }
        val state = PlaybackCompatibilityChecker.decideState(rawUrl, request.directStreamMimeType)
        if (state != PlaybackDecisionState.COMPATIBLE_STREAM_DETECTED) {
            return PlaybackResult.Unavailable(
                reason = "Stream format is not directly compatible with Media3 ($state)",
                state = state,
            )
        }
        val ua = request.userAgent
            ?: BrowserPolicy.userAgentFor(request.preferredUserAgent ?: UserAgentMode.DESKTOP)
        val stream = DetectedMediaStream(
            url = rawUrl,
            refererUrl = request.refererUrl,
            originUrl = request.originUrl,
            cookieHeader = request.cookieHeader,
            userAgent = ua,
            extraHeaders = request.extraHeaders,
            subtitleTracks = request.subtitleTracks,
            mimeType = request.directStreamMimeType,
        )
        return PlaybackResult.NativeStream(
            title = request.title,
            stream = stream,
            resumePositionMs = request.resumePositionMs,
            fallbackWebUrl = request.webPageUrl,
        )
    }
}
