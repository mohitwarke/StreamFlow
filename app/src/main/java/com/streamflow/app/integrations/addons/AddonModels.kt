package com.streamflow.app.integrations.addons

import androidx.compose.runtime.Immutable
import com.streamflow.app.browser.DetectedSubtitleTrack
import com.streamflow.app.playback.PlaybackDecisionState

data class AddonCatalogDescriptor(
    val type: String,
    val id: String,
    val name: String,
)

data class AddonManifest(
    val id: String,
    val name: String,
    val description: String = "",
    val version: String = "",
    val baseUrl: String,
    val manifestUrl: String,
    val resources: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    val idPrefixes: Set<String> = emptySet(),
    val catalogs: List<AddonCatalogDescriptor> = emptyList(),
) {
    val supportsCatalog: Boolean get() = "catalog" in resources && catalogs.isNotEmpty()
    val supportsStream: Boolean get() = "stream" in resources
    val supportsMeta: Boolean get() = "meta" in resources

    fun supportsContentType(isSeries: Boolean): Boolean {
        if (types.isEmpty()) return true
        return if (isSeries) {
            "series" in types || "tv" in types
        } else {
            "movie" in types
        }
    }

    fun supportsPrefix(prefix: String): Boolean {
        if (idPrefixes.isEmpty()) return true
        return idPrefixes.any { prefix.startsWith(it, ignoreCase = true) }
    }
}

@Immutable
data class ResolvedStreamCandidate(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    /** Additional providers that returned the same URL and were merged into this candidate. */
    val mergedSourceNames: List<String> = emptyList(),
    val title: String,
    val subtitle: String? = null,
    val url: String,
    val qualityLabel: String? = null,
    val formatLabel: String? = null,
    val priorityScore: Int = 0,
    val refererUrl: String? = null,
    val originUrl: String? = null,
    val userAgent: String? = null,
    val cookieHeader: String? = null,
    val extraHeaders: Map<String, String> = emptyMap(),
    val subtitleTracks: List<DetectedSubtitleTrack> = emptyList(),
    val decisionState: PlaybackDecisionState = PlaybackDecisionState.COMPATIBLE_STREAM_DETECTED,
    val language: String? = null,
    val size: String? = null,
    val mimeType: String? = null,
    val hasMultiAudio: Boolean = false,
    val subtitleCount: Int = 0,
) {
    /** Primary provider plus any merged duplicate providers, for transparent source attribution. */
    val displaySourceName: String
        get() = (listOf(sourceName) + mergedSourceNames)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" + ")
}
