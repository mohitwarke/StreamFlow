package com.streamflow.app.integrations.playback

import com.streamflow.app.browser.BrowserLaunchRequest
import com.streamflow.app.browser.BrowserPolicy
import com.streamflow.app.integrations.embeds.EmbedRequest
import com.streamflow.app.integrations.embeds.EmbedUrlResolver
import com.streamflow.app.playback.PlaybackDecisionState
import com.streamflow.app.playback.PlaybackRequest
import com.streamflow.app.playback.PlaybackResult

class WebViewPlaybackProvider : NativePlaybackProvider {

    override val providerId: String = "webview-fallback"
    override val displayName: String = "WebView Player"

    override fun supports(request: PlaybackRequest): Boolean {
        return request.embedProvider != null || !request.webPageUrl.isNullOrBlank()
    }

    override suspend fun resolve(request: PlaybackRequest): PlaybackResult {
        val embed = request.embedProvider
        if (embed != null) {
            val resolvedUrl = EmbedUrlResolver.resolve(
                provider = embed,
                request = EmbedRequest(
                    contentType = request.contentType,
                    tmdbId = request.tmdbId,
                    imdbId = request.imdbId,
                    season = request.season,
                    episode = request.episode,
                ),
            ) ?: return PlaybackResult.Unavailable(
                reason = "${embed.name} is unavailable for ${request.title}",
                state = PlaybackDecisionState.NO_DIRECT_STREAM_EXPOSED,
            )

            return PlaybackResult.WebViewFallback(
                launchRequest = BrowserLaunchRequest(
                    websiteId = request.websiteId,
                    title = "${request.title} — ${embed.name}",
                    url = resolvedUrl,
                    preferredUserAgent = request.preferredUserAgent,
                    renderMode = embed.renderMode,
                    resumePositionMs = request.resumePositionMs,
                    isEmbedPlayer = true,
                ),
                reason = PlaybackDecisionState.MONITORING_REQUESTS,
            )
        }

        val pageUrl = request.webPageUrl?.trim()
        if (!BrowserPolicy.isNavigationAllowed(pageUrl) || pageUrl.isNullOrBlank()) {
            return PlaybackResult.Unavailable(
                reason = "Invalid or unsupported URL",
                state = PlaybackDecisionState.DETECTION_FAILED,
            )
        }

        return PlaybackResult.WebViewFallback(
            launchRequest = BrowserLaunchRequest(
                websiteId = request.websiteId,
                title = request.title,
                url = pageUrl,
                preferredUserAgent = request.preferredUserAgent,
                renderMode = request.renderMode,
                resumePositionMs = request.resumePositionMs,
                isEmbedPlayer = false,
            ),
            reason = PlaybackDecisionState.MONITORING_REQUESTS,
        )
    }
}
