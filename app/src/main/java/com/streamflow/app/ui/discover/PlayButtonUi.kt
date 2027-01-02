package com.streamflow.app.ui.discover

import androidx.compose.runtime.Immutable

/**
 * Presentation state for the Details primary Play button.
 *
 * Keeps the discovered quality visible in every phase (finding, checking, verifying, ready)
 * instead of replacing the whole label with a loading message.
 */
@Immutable
data class PlayButtonContent(
    val label: String,
    val qualityBadge: String? = null,
    val status: String? = null,
    val showSpinner: Boolean = false,
)

internal fun buildPlayButtonContent(
    isSeriesLike: Boolean,
    season: Int,
    episode: Int,
    isPendingPlay: Boolean,
    isPreparingPlayback: Boolean,
    waitCapReached: Boolean,
    candidateCount: Int,
    completedSources: Int,
    totalSources: Int,
    qualityLabel: String?,
    hasMultiAudio: Boolean,
    compact: Boolean,
): PlayButtonContent {
    val label = if (isSeriesLike) "Play S${season}E${episode}" else "Play"
    val quality = qualityLabel?.trim()?.takeIf { it.isNotEmpty() }
    val progress = if (totalSources > 0) "$completedSources/$totalSources" else null

    if (isPendingPlay) {
        val status = when {
            waitCapReached && candidateCount == 0 -> {
                if (compact) "Skip" else "Skip to Embed"
            }
            compact -> when {
                // Once the quality badge is visible it carries the state; drop the secondary
                // text so source/watchlist/trailer/info actions stay on a 360 dp row.
                quality != null -> null
                progress != null -> "Skip $progress"
                else -> "Finding… · Skip"
            }
            progress != null -> "Checking $progress · Skip"
            else -> "Finding Best Source · Skip"
        }
        return PlayButtonContent(
            label = label,
            qualityBadge = quality,
            status = status,
            showSpinner = true,
        )
    }

    if (isPreparingPlayback) {
        return PlayButtonContent(
            label = label,
            qualityBadge = quality,
            status = if (compact) null else "Verifying Stream…",
            showSpinner = true,
        )
    }

    return PlayButtonContent(
        label = label,
        qualityBadge = quality,
        status = if (!compact && hasMultiAudio) "Multi-Audio" else null,
    )
}

/** Picks the best quality currently announced by any resolved candidate. */
internal fun bestKnownQualityLabel(qualityLabels: Sequence<String?>): String? =
    qualityLabels.firstOrNull { !it.isNullOrBlank() }?.trim()
