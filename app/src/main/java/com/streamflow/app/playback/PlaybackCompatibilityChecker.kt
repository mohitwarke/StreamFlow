package com.streamflow.app.playback

import com.streamflow.app.browser.BrowserPolicy
import com.streamflow.app.browser.ExternalPlayerLauncher
import java.net.URI

object PlaybackCompatibilityChecker {

    fun classifyFormat(url: String?, mimeType: String? = null): StreamFormat {
        if (url.isNullOrBlank()) return StreamFormat.UNKNOWN
        val trimmed = url.trim()
        val lower = trimmed.lowercase()

        if (lower.startsWith("blob:") || lower.startsWith("data:") || lower.startsWith("mediastream:")) {
            return StreamFormat.BLOB_OR_MSE
        }
        if (!BrowserPolicy.isNavigationAllowed(trimmed)) {
            return StreamFormat.UNKNOWN
        }

        val mime = mimeType?.lowercase().orEmpty()
        if (mime.contains("mpegurl") || lower.contains(".m3u8") || lower.contains("m3u8-proxy") || lower.contains("hls-proxy")) {
            return StreamFormat.HLS
        }
        if (mime.contains("dash+xml") || lower.contains(".mpd")) {
            return StreamFormat.DASH
        }
        val path = runCatching { URI(trimmed).path?.lowercase().orEmpty() }.getOrDefault(lower)
        return when {
            path.endsWith(".mp4") || mime.contains("video/mp4") -> StreamFormat.MP4
            path.endsWith(".webm") || mime.contains("video/webm") -> StreamFormat.WEBM
            path.endsWith(".mkv") || mime.contains("matroska") -> StreamFormat.MKV
            ExternalPlayerLauncher.isDirectMediaUrl(trimmed) -> StreamFormat.HLS
            else -> StreamFormat.UNKNOWN
        }
    }

    fun isNativePlaybackCompatible(
        url: String?,
        mimeType: String? = null,
        isProtectedDrm: Boolean = false,
    ): Boolean {
        if (isProtectedDrm) return false
        return when (classifyFormat(url, mimeType)) {
            StreamFormat.HLS,
            StreamFormat.DASH,
            StreamFormat.MP4,
            StreamFormat.WEBM,
            StreamFormat.MKV,
            -> true
            StreamFormat.BLOB_OR_MSE,
            StreamFormat.PROTECTED_DRM,
            StreamFormat.UNKNOWN,
            -> false
        }
    }

    fun decideState(
        url: String?,
        mimeType: String? = null,
        isProtectedDrm: Boolean = false,
    ): PlaybackDecisionState {
        if (isProtectedDrm) return PlaybackDecisionState.PROTECTED_PLAYBACK_CONFIRMED
        if (url.isNullOrBlank()) return PlaybackDecisionState.NO_DIRECT_STREAM_EXPOSED
        return when (classifyFormat(url, mimeType)) {
            StreamFormat.HLS,
            StreamFormat.DASH,
            StreamFormat.MP4,
            StreamFormat.WEBM,
            StreamFormat.MKV,
            -> PlaybackDecisionState.COMPATIBLE_STREAM_DETECTED
            StreamFormat.BLOB_OR_MSE -> PlaybackDecisionState.NO_DIRECT_STREAM_EXPOSED
            StreamFormat.PROTECTED_DRM -> PlaybackDecisionState.PROTECTED_PLAYBACK_CONFIRMED
            StreamFormat.UNKNOWN -> PlaybackDecisionState.UNSUPPORTED_FORMAT
        }
    }
}
