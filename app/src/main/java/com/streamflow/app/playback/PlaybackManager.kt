package com.streamflow.app.playback

import com.streamflow.app.integrations.playback.DirectUrlPlaybackProvider
import com.streamflow.app.integrations.playback.PlaybackProviderRegistry
import com.streamflow.app.integrations.playback.WebViewPlaybackProvider

class PlaybackManager(
    private val registry: PlaybackProviderRegistry = PlaybackProviderRegistry(
        listOf(DirectUrlPlaybackProvider(), WebViewPlaybackProvider()),
    ),
) {
    suspend fun resolve(request: PlaybackRequest): PlaybackResult {
        val resolved = registry.resolveFirst(request)
        if (resolved != null) return resolved

        // If direct URL failed compatibility check, fall back to webPageUrl if present
        if (!request.webPageUrl.isNullOrBlank() || request.embedProvider != null) {
            val webOnlyRequest = request.copy(directStreamUrl = null)
            val webResult = registry.resolveFirst(webOnlyRequest)
            if (webResult != null) return webResult
        }

        return PlaybackResult.Unavailable(
            reason = "No compatible native stream or WebView fallback URL available",
            state = PlaybackDecisionState.NO_DIRECT_STREAM_EXPOSED,
        )
    }
}
