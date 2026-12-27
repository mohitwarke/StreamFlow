package com.streamflow.app.browser

import com.streamflow.app.playback.PlaybackDecisionState
import java.net.URI

/**
 * Stateful, pure-Kotlin observer that processes intercepted WebView media & subtitle requests
 * and produces updated [BrowserState] snapshots without touching Android framework APIs directly.
 */
class MediaRequestObserver {

    fun processRequest(
        currentState: BrowserState,
        requestUrl: String?,
        requestHeaders: Map<String, String>,
        userAgent: String,
        cookieProvider: (String) -> String? = { null },
    ): BrowserState {
        if (requestUrl.isNullOrBlank()) return currentState

        if (StreamUrlClassifier.isBlobOrMseUrl(requestUrl)) {
            return if (currentState.detectedMediaStream == null) {
                currentState.copy(decisionState = PlaybackDecisionState.NO_DIRECT_STREAM_EXPOSED)
            } else {
                currentState
            }
        }

        val detectedSub = ExternalPlayerLauncher.detectSubtitleTrack(requestUrl)
        var updatedState = currentState
        if (detectedSub != null && updatedState.detectedSubtitles.none { it.url == detectedSub.url }) {
            val updatedSubs = updatedState.detectedSubtitles + detectedSub
            updatedState = updatedState.copy(
                detectedSubtitles = updatedSubs,
                detectedMediaStream = updatedState.detectedMediaStream?.copy(subtitleTracks = updatedSubs),
            )
        }

        val acceptHeader = (requestHeaders["Accept"] ?: requestHeaders["accept"]).orEmpty()
        if (StreamUrlClassifier.isDirectPlayableCandidate(requestUrl, acceptHeader)) {
            val prevUrl = updatedState.detectedMediaStream?.url
            if (StreamUrlClassifier.shouldReplace(prevUrl, requestUrl)) {
                val referer = requestHeaders["Referer"]
                    ?: requestHeaders["referer"]
                    ?: updatedState.currentUrl.takeIf { it.isNotBlank() }
                val origin = requestHeaders["Origin"]
                    ?: requestHeaders["origin"]
                    ?: referer?.let(::extractOrigin)
                val cookie = cookieProvider(requestUrl)

                updatedState = updatedState.copy(
                    decisionState = PlaybackDecisionState.COMPATIBLE_STREAM_DETECTED,
                    detectedMediaStream = DetectedMediaStream(
                        url = requestUrl,
                        refererUrl = referer,
                        originUrl = origin,
                        cookieHeader = cookie,
                        userAgent = userAgent,
                        subtitleTracks = updatedState.detectedSubtitles,
                    ),
                )
            }
        }

        return updatedState
    }

    private fun extractOrigin(referer: String): String? {
        return runCatching {
            val uri = URI(referer)
            if (uri.scheme != null && uri.host != null) "${uri.scheme}://${uri.host}" else null
        }.getOrNull()
    }
}
