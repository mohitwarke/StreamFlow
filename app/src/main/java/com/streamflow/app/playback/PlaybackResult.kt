package com.streamflow.app.playback

import com.streamflow.app.browser.BrowserLaunchRequest
import com.streamflow.app.browser.DetectedMediaStream

sealed class PlaybackResult {
    data class NativeStream(
        val title: String,
        val stream: DetectedMediaStream,
        val resumePositionMs: Long = 0L,
        val fallbackWebUrl: String? = null,
    ) : PlaybackResult()

    data class WebViewFallback(
        val launchRequest: BrowserLaunchRequest,
        val reason: PlaybackDecisionState,
    ) : PlaybackResult()

    data class Unavailable(
        val reason: String,
        val state: PlaybackDecisionState,
    ) : PlaybackResult()
}
