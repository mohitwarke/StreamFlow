package com.streamflow.app.integrations.core

/**
 * Declares what a content source legitimately supports so StreamFlow never advertises
 * unavailable qualities, tracks, or native catalogue features.
 */
data class SourceCapabilities(
    val supportsNativeCatalogue: Boolean = false,
    val supportsSearch: Boolean = false,
    val supportsSeriesEpisodes: Boolean = false,
    val supportsDirectNativePlayback: Boolean = false,
    val requiresWebViewFallback: Boolean = true,
)
