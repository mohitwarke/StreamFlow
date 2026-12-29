package com.streamflow.app.data.model

import androidx.compose.runtime.Immutable
import com.streamflow.app.core.common.UrlValidator

@Immutable
data class PlaybackProgress(
    val mediaKey: String,
    val websiteId: String?,
    val title: String,
    val pageUrl: String,
    val streamUrl: String?,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val isNextEpisode: Boolean = false,
    val tmdbId: Int? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
) {
    val hasNextEpisodeTaken: Boolean
        get() = isNextEpisode && tmdbId != null && seasonNumber != null && episodeNumber != null

    val nextEpisodeLabel: String?
        get() = if (hasNextEpisodeTaken) "S${seasonNumber}E${episodeNumber}" else null

    val displayHost: String
        get() = if (pageUrl.startsWith("streamflow://", ignoreCase = true)) {
            streamUrl?.takeIf { it.isNotBlank() }?.let { UrlValidator.extractDisplayHost(it) }
                ?: "StreamFlow"
        } else {
            UrlValidator.extractDisplayHost(pageUrl)
        }

    val progressFraction: Float
        get() = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val remainingMinutes: Int
        get() = if (durationMs > positionMs) {
            (((durationMs - positionMs) / 60_000L).toInt()).coerceAtLeast(1)
        } else {
            0
        }

    val isInProgress: Boolean
        get() = isNextEpisode || (positionMs >= MIN_RESUME_POSITION_MS &&
            (durationMs <= 0L || progressFraction < COMPLETED_THRESHOLD))

    companion object {
        const val MIN_RESUME_POSITION_MS = 10_000L
        const val COMPLETED_THRESHOLD = 0.94f
    }
}
