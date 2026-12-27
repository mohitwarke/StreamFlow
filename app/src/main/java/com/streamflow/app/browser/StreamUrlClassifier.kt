package com.streamflow.app.browser

import com.streamflow.app.playback.PlaybackCompatibilityChecker
import com.streamflow.app.playback.StreamFormat

/**
 * Classifies and ranks intercepted media URLs and Accept headers for native Media3 playback
 * vs WebView fallback. Never treats blob:/data:/mediastream: URLs as direct playable streams.
 */
object StreamUrlClassifier {

    fun isBlobOrMseUrl(rawUrl: String?): Boolean {
        val lower = rawUrl?.trim()?.lowercase() ?: return false
        return lower.startsWith("blob:") ||
            lower.startsWith("data:") ||
            lower.startsWith("mediastream:")
    }

    fun classify(rawUrl: String?, acceptHeader: String? = null): StreamFormat {
        if (isBlobOrMseUrl(rawUrl)) return StreamFormat.BLOB_OR_MSE
        val accept = acceptHeader?.lowercase().orEmpty()
        if (accept.contains("mpegurl")) return StreamFormat.HLS
        if (accept.contains("dash+xml")) return StreamFormat.DASH
        return PlaybackCompatibilityChecker.classifyFormat(rawUrl, acceptHeader)
    }

    fun isDirectPlayableCandidate(rawUrl: String?, acceptHeader: String? = null): Boolean {
        if (rawUrl.isNullOrBlank() || isBlobOrMseUrl(rawUrl)) return false
        val accept = acceptHeader?.lowercase().orEmpty()
        val isMediaAccept = accept.contains("mpegurl") || accept.contains("dash+xml")
        return ExternalPlayerLauncher.isDirectMediaUrl(rawUrl) ||
            (isMediaAccept && BrowserPolicy.isNavigationAllowed(rawUrl))
    }

    fun rankCandidate(rawUrl: String?): Int = ExternalPlayerLauncher.streamPriorityScore(rawUrl)

    fun shouldReplace(previousUrl: String?, candidateUrl: String): Boolean {
        return ExternalPlayerLauncher.shouldReplaceDetectedStream(previousUrl, candidateUrl)
    }
}
