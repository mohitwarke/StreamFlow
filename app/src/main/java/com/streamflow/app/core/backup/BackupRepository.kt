package com.streamflow.app.core.backup

import com.streamflow.app.core.common.UrlValidationResult
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.core.database.HistoryDao
import com.streamflow.app.core.database.HistoryEntity
import com.streamflow.app.core.database.NativeSourceDao
import com.streamflow.app.core.database.NativeSourceEntity
import com.streamflow.app.core.database.PlaybackProgressDao
import com.streamflow.app.core.database.PlaybackProgressEntity
import com.streamflow.app.core.database.WatchlistDao
import com.streamflow.app.core.database.WatchlistEntity
import com.streamflow.app.core.database.WebsiteDao
import com.streamflow.app.core.database.WebsiteEntity
import com.streamflow.app.core.datastore.PreferencesDataStore
import kotlinx.coroutines.flow.first

interface BackupRepository {
    suspend fun exportBackup(): String
    suspend fun importBackup(raw: String): Result<BackupImportSummary>
}

class LocalBackupRepository(
    private val websiteDao: WebsiteDao,
    private val historyDao: HistoryDao,
    private val playbackProgressDao: PlaybackProgressDao,
    private val watchlistDao: WatchlistDao,
    private val nativeSourceDao: NativeSourceDao,
    private val preferencesDataStore: PreferencesDataStore,
    private val appVersion: String,
) : BackupRepository {

    override suspend fun exportBackup(): String {
        val prefs = preferencesDataStore.preferencesFlow.first()
        val payload = BackupPayload(
            appVersion = appVersion,
            exportedAt = System.currentTimeMillis(),
            websites = websiteDao.getAll().map { it.toBackup() },
            watchlist = watchlistDao.getAll().map { it.toBackup() },
            nativeSources = nativeSourceDao.getAll().map { it.toBackup() },
            history = historyDao.getAll().map { it.toBackup() },
            playbackProgress = playbackProgressDao.getAll().map { it.toBackup() },
            preferences = BackupPreferences(
                userAgentMode = prefs.userAgentMode.name,
                blockPopups = prefs.blockPopups,
                clearCacheOnExit = prefs.clearCacheOnExit,
                tvPerformanceMode = prefs.tvPerformanceMode,
                lowRenderMode = prefs.lowRenderMode,
                screenTransitions = prefs.screenTransitions,
                themeMode = prefs.themeMode.name,
                defaultVideoQuality = prefs.defaultVideoQuality.name,
                preferredAudioLanguage = prefs.preferredAudioLanguage.name,
                preferredSubtitleLanguage = prefs.preferredSubtitleLanguage.name,
                subtitleTextScale = prefs.subtitleTextScale.name,
                subtitleStylePreset = prefs.subtitleStylePreset.name,
                autoLaunchNativePlayer = prefs.autoLaunchNativePlayer,
                disabledScraperIds = prefs.disabledScraperIds.toList(),
                enabledPluginIds = prefs.enabledPluginIds.toList(),
                searchHistory = prefs.searchHistory,
                seriesAudioTrackPrefs = prefs.seriesAudioTrackPrefs,
                seriesSubtitleTrackPrefs = prefs.seriesSubtitleTrackPrefs,
            ),
        )
        return BackupCodec.encode(payload)
    }

    override suspend fun importBackup(raw: String): Result<BackupImportSummary> {
        return BackupCodec.decode(raw).mapCatching { payload ->
            var skipped = 0
            var websitesImported = 0
            var watchlistImported = 0
            var nativeSourcesImported = 0
            var historyImported = 0
            var progressImported = 0

            payload.websites.forEach { item ->
                val normalized = when (val result = UrlValidator.validateAndNormalize(item.url)) {
                    is UrlValidationResult.Valid -> result.normalizedUrl
                    is UrlValidationResult.Invalid -> null
                }
                if (normalized == null) {
                    skipped++
                    return@forEach
                }
                websiteDao.insert(
                    WebsiteEntity(
                        id = item.id,
                        name = item.name.take(80),
                        url = normalized,
                        category = item.category,
                        isFavorite = item.isFavorite,
                        lastVisitedAt = item.lastVisitedAt,
                        accentColorHex = item.accentColorHex,
                        faviconUrl = item.faviconUrl,
                        isPreloaded = false,
                        createdAt = item.createdAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                        preferredUserAgent = item.preferredUserAgent,
                        renderMode = item.renderMode,
                    ),
                )
                websitesImported++
            }

            payload.watchlist.forEach { item ->
                watchlistDao.upsert(
                    WatchlistEntity(
                        contentId = item.contentId,
                        sourceId = item.sourceId,
                        sourceName = item.sourceName,
                        title = item.title.take(200),
                        posterUrl = item.posterUrl,
                        description = item.description,
                        contentType = item.contentType,
                        category = item.category,
                        releaseYear = item.releaseYear,
                        streamUrl = item.streamUrl,
                        addedAt = item.addedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    ),
                )
                watchlistImported++
            }

            payload.nativeSources.forEach { item ->
                val normalized = when (val result = UrlValidator.validateAndNormalize(item.playlistUrl)) {
                    is UrlValidationResult.Valid -> result.normalizedUrl
                    is UrlValidationResult.Invalid -> null
                }
                if (normalized == null) {
                    skipped++
                    return@forEach
                }
                nativeSourceDao.upsert(
                    NativeSourceEntity(
                        id = item.id,
                        name = item.name.take(80),
                        playlistUrl = normalized,
                        addedAt = item.addedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    ),
                )
                nativeSourcesImported++
            }

            payload.history.forEach { item ->
                if (item.url.length > MAX_URL_LENGTH) {
                    skipped++
                    return@forEach
                }
                historyDao.insert(
                    HistoryEntity(
                        id = item.id,
                        websiteId = item.websiteId,
                        title = item.title.take(200),
                        url = item.url.take(MAX_URL_LENGTH),
                        visitedAt = item.visitedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    ),
                )
                historyImported++
            }

            payload.playbackProgress.forEach { item ->
                playbackProgressDao.upsert(
                    PlaybackProgressEntity(
                        mediaKey = item.mediaKey.take(MAX_URL_LENGTH),
                        websiteId = item.websiteId,
                        title = item.title.take(200),
                        pageUrl = item.pageUrl.take(MAX_URL_LENGTH),
                        streamUrl = item.streamUrl?.take(MAX_URL_LENGTH),
                        positionMs = item.positionMs,
                        durationMs = item.durationMs,
                        updatedAt = item.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
                        isNextEpisode = item.isNextEpisode,
                        tmdbId = item.tmdbId,
                        seasonNumber = item.seasonNumber,
                        episodeNumber = item.episodeNumber,
                    ),
                )
                progressImported++
            }
            playbackProgressDao.pruneOld(keepCount = 25)
            historyDao.pruneOld(keepCount = 100)

            preferencesDataStore.applyBackupPreferences(payload.preferences)

            BackupImportSummary(
                websites = websitesImported,
                watchlist = watchlistImported,
                nativeSources = nativeSourcesImported,
                history = historyImported,
                playbackProgress = progressImported,
                skipped = skipped,
            )
        }
    }

    private fun WebsiteEntity.toBackup() = BackupWebsite(
        id = id,
        name = name,
        url = url,
        category = category,
        isFavorite = isFavorite,
        lastVisitedAt = lastVisitedAt,
        accentColorHex = accentColorHex,
        faviconUrl = faviconUrl,
        isPreloaded = isPreloaded,
        createdAt = createdAt,
        preferredUserAgent = preferredUserAgent,
        renderMode = renderMode,
    )

    private fun WatchlistEntity.toBackup() = BackupWatchlistItem(
        contentId = contentId,
        sourceId = sourceId,
        sourceName = sourceName,
        title = title,
        posterUrl = posterUrl,
        description = description,
        contentType = contentType,
        category = category,
        releaseYear = releaseYear,
        streamUrl = streamUrl,
        addedAt = addedAt,
    )

    private fun NativeSourceEntity.toBackup() = BackupNativeSource(
        id = id,
        name = name,
        playlistUrl = playlistUrl,
        addedAt = addedAt,
    )

    private fun HistoryEntity.toBackup() = BackupHistoryItem(
        id = id,
        websiteId = websiteId,
        title = title,
        url = url,
        visitedAt = visitedAt,
    )

    private fun PlaybackProgressEntity.toBackup() = BackupPlaybackProgress(
        mediaKey = mediaKey,
        websiteId = websiteId,
        title = title,
        pageUrl = pageUrl,
        streamUrl = streamUrl,
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAt = updatedAt,
        isNextEpisode = isNextEpisode,
        tmdbId = tmdbId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
    )

    private companion object {
        const val MAX_URL_LENGTH = 2_048
    }
}
