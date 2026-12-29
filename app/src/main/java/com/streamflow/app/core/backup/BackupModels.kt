package com.streamflow.app.core.backup

data class BackupWebsite(
    val id: String,
    val name: String,
    val url: String,
    val category: String,
    val isFavorite: Boolean,
    val lastVisitedAt: Long?,
    val accentColorHex: Long,
    val faviconUrl: String?,
    val isPreloaded: Boolean,
    val createdAt: Long,
    val preferredUserAgent: String?,
    val renderMode: String,
)

data class BackupWatchlistItem(
    val contentId: String,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val posterUrl: String?,
    val description: String?,
    val contentType: String,
    val category: String,
    val releaseYear: Int?,
    val streamUrl: String?,
    val addedAt: Long,
)

data class BackupNativeSource(
    val id: String,
    val name: String,
    val playlistUrl: String,
    val addedAt: Long,
)

data class BackupHistoryItem(
    val id: String,
    val websiteId: String?,
    val title: String,
    val url: String,
    val visitedAt: Long,
)

data class BackupPlaybackProgress(
    val mediaKey: String,
    val websiteId: String?,
    val title: String,
    val pageUrl: String,
    val streamUrl: String?,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val isNextEpisode: Boolean,
    val tmdbId: Int?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
)

/**
 * Non-secret user preferences. TMDB API keys, Debrid keys, and plugin credentials are never
 * part of this model and therefore can never be written into an exported backup.
 */
data class BackupPreferences(
    val userAgentMode: String? = null,
    val blockPopups: Boolean? = null,
    val clearCacheOnExit: Boolean? = null,
    val tvPerformanceMode: Boolean? = null,
    val lowRenderMode: Boolean? = null,
    val screenTransitions: Boolean? = null,
    val themeMode: String? = null,
    val defaultVideoQuality: String? = null,
    val preferredAudioLanguage: String? = null,
    val preferredSubtitleLanguage: String? = null,
    val subtitleTextScale: String? = null,
    val subtitleStylePreset: String? = null,
    val autoLaunchNativePlayer: Boolean? = null,
    val disabledScraperIds: List<String>? = null,
    val enabledPluginIds: List<String>? = null,
    val searchHistory: List<String>? = null,
    val seriesAudioTrackPrefs: Map<String, String> = emptyMap(),
    val seriesSubtitleTrackPrefs: Map<String, String> = emptyMap(),
)

data class BackupPayload(
    val version: Int = BackupCodec.CURRENT_VERSION,
    val appVersion: String = "",
    val exportedAt: Long = 0L,
    val websites: List<BackupWebsite> = emptyList(),
    val watchlist: List<BackupWatchlistItem> = emptyList(),
    val nativeSources: List<BackupNativeSource> = emptyList(),
    val history: List<BackupHistoryItem> = emptyList(),
    val playbackProgress: List<BackupPlaybackProgress> = emptyList(),
    val preferences: BackupPreferences = BackupPreferences(),
)

data class BackupImportSummary(
    val websites: Int = 0,
    val watchlist: Int = 0,
    val nativeSources: Int = 0,
    val history: Int = 0,
    val playbackProgress: Int = 0,
    val skipped: Int = 0,
)
