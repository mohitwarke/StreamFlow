package com.streamflow.app.data.repository

import com.streamflow.app.core.common.UrlValidationResult
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.core.database.HistoryDao
import com.streamflow.app.core.database.HistoryEntity
import com.streamflow.app.core.database.PlaybackProgressDao
import com.streamflow.app.core.database.PlaybackProgressEntity
import com.streamflow.app.core.database.WebsiteDao
import com.streamflow.app.core.database.toEntity
import com.streamflow.app.core.database.toModel
import com.streamflow.app.core.datastore.SeedStateStore
import com.streamflow.app.data.local.PreloadedWebsites
import com.streamflow.app.data.model.HistoryEntry
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.data.model.WebsiteRenderMode
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface WebsiteRepository {
    fun observeWebsites(): Flow<List<WebsiteItem>>
    fun observeHistory(limit: Int = 50): Flow<List<HistoryEntry>>
    fun observeContinueWatching(limit: Int = 20): Flow<List<PlaybackProgress>>
    suspend fun ensurePreloadedWebsites()
    suspend fun addWebsite(
        name: String,
        rawUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
        preferredUserAgent: UserAgentMode? = null,
        renderMode: WebsiteRenderMode = WebsiteRenderMode.LITE_WEB,
    ): Result<WebsiteItem>
    suspend fun updateWebsite(
        id: String,
        name: String,
        rawUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
        preferredUserAgent: UserAgentMode? = null,
        renderMode: WebsiteRenderMode = WebsiteRenderMode.LITE_WEB,
    ): Result<WebsiteItem>
    suspend fun deleteWebsite(id: String)
    suspend fun setFavorite(id: String, isFavorite: Boolean)
    suspend fun recordVisit(websiteId: String?, title: String, url: String)
    suspend fun savePlaybackProgress(
        websiteId: String?,
        title: String,
        pageUrl: String,
        streamUrl: String?,
        positionMs: Long,
        durationMs: Long,
    )
    suspend fun saveNextEpisodeProgress(
        previousMediaKey: String,
        nextMediaKey: String,
        title: String,
        tmdbId: Int?,
        seasonNumber: Int,
        episodeNumber: Int,
    ) {}
    suspend fun getPlaybackProgress(pageUrl: String): PlaybackProgress?
    suspend fun removePlaybackProgress(mediaKey: String)
    suspend fun clearHistory()
}

class LocalWebsiteRepository(
    private val websiteDao: WebsiteDao,
    private val historyDao: HistoryDao,
    private val playbackProgressDao: PlaybackProgressDao,
    private val seedStateStore: SeedStateStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : WebsiteRepository {

    private val accentPalette = listOf(
        0xFF1E3A5F,
        0xFF3B1D5E,
        0xFF14453D,
        0xFF5C2D16,
        0xFF1E3A8A,
        0xFF4C1D3D,
    )

    override fun observeWebsites(): Flow<List<WebsiteItem>> {
        return websiteDao.observeAll().map { entities ->
            entities.map { it.toModel() }
        }
    }

    override fun observeHistory(limit: Int): Flow<List<HistoryEntry>> {
        return historyDao.observeRecent(limit).map { entities ->
            entities.map { it.toModel() }
        }
    }

    override fun observeContinueWatching(limit: Int): Flow<List<PlaybackProgress>> {
        return playbackProgressDao.observeRecent(limit).map { entities ->
            val models = entities.map { it.toModel() }.filter { it.isInProgress }
            // Collapse any legacy multi-proxy native rows that share the same title into one entry.
            val seenNativeTitles = HashSet<String>()
            models.filter { progress ->
                if (progress.websiteId != null) {
                    true
                } else {
                    val norm = progress.title.trim().lowercase()
                    norm.isEmpty() || seenNativeTitles.add(norm)
                }
            }
        }
    }

    override suspend fun ensurePreloadedWebsites() {
        val currentVersion = seedStateStore.getPreloadedSeedVersion()
        if (currentVersion >= CURRENT_SEED_VERSION) return

        val baseTime = clock()
        if (currentVersion < 1 && websiteDao.count() == 0) {
            val v1 = PreloadedWebsites.v1Defaults().mapIndexed { index, item ->
                item.toEntity(createdAt = baseTime - index * 1_000L)
            }
            websiteDao.insertAll(v1)
        }
        if (currentVersion < 2) {
            val v2 = PreloadedWebsites.v2Defaults().mapIndexed { index, item ->
                item.toEntity(createdAt = baseTime - (100 + index) * 1_000L)
            }
            websiteDao.insertAll(v2)
        }
        seedStateStore.setPreloadedSeedVersion(CURRENT_SEED_VERSION)
    }

    override suspend fun addWebsite(
        name: String,
        rawUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
        preferredUserAgent: UserAgentMode?,
        renderMode: WebsiteRenderMode,
    ): Result<WebsiteItem> {
        val validation = UrlValidator.validateAndNormalize(rawUrl)
        if (validation is UrlValidationResult.Invalid) {
            return Result.failure(IllegalArgumentException(validation.reason))
        }
        val normalizedUrl = (validation as UrlValidationResult.Valid).normalizedUrl
        val resolvedName = name.trim().ifEmpty { UrlValidator.extractDisplayHost(normalizedUrl) }
        val count = websiteDao.count()

        val item = WebsiteItem(
            id = UUID.randomUUID().toString(),
            name = resolvedName,
            url = normalizedUrl,
            category = category,
            isFavorite = isFavorite,
            accentColorHex = accentPalette[count % accentPalette.size],
            faviconUrl = UrlValidator.buildFaviconUrl(normalizedUrl),
            isPreloaded = false,
            preferredUserAgent = preferredUserAgent,
            renderMode = renderMode,
        )
        websiteDao.insert(item.toEntity(createdAt = clock()))
        return Result.success(item)
    }

    override suspend fun updateWebsite(
        id: String,
        name: String,
        rawUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
        preferredUserAgent: UserAgentMode?,
        renderMode: WebsiteRenderMode,
    ): Result<WebsiteItem> {
        val validation = UrlValidator.validateAndNormalize(rawUrl)
        if (validation is UrlValidationResult.Invalid) {
            return Result.failure(IllegalArgumentException(validation.reason))
        }
        val existing = websiteDao.getById(id)
            ?: return Result.failure(NoSuchElementException("Website not found"))

        val normalizedUrl = (validation as UrlValidationResult.Valid).normalizedUrl
        val resolvedName = name.trim().ifEmpty { UrlValidator.extractDisplayHost(normalizedUrl) }
        val faviconUrl = UrlValidator.buildFaviconUrl(normalizedUrl)

        websiteDao.updateMetadata(
            id = id,
            name = resolvedName,
            url = normalizedUrl,
            category = category.name,
            isFavorite = isFavorite,
            faviconUrl = faviconUrl,
            preferredUserAgent = preferredUserAgent?.name,
            renderMode = renderMode.name,
        )

        val updated = existing.toModel().copy(
            name = resolvedName,
            url = normalizedUrl,
            category = category,
            isFavorite = isFavorite,
            faviconUrl = faviconUrl,
            preferredUserAgent = preferredUserAgent,
            renderMode = renderMode,
        )
        return Result.success(updated)
    }

    override suspend fun deleteWebsite(id: String) {
        websiteDao.deleteById(id)
    }

    override suspend fun setFavorite(id: String, isFavorite: Boolean) {
        websiteDao.setFavorite(id, isFavorite)
    }

    override suspend fun recordVisit(websiteId: String?, title: String, url: String) {
        val now = clock()
        if (websiteId != null) {
            websiteDao.updateLastVisited(websiteId, now)
        }
        // Deduplicate by URL so repeated visits move cleanly to the top of History.
        historyDao.deleteByUrl(url)
        historyDao.insert(
            HistoryEntity(
                id = UUID.randomUUID().toString(),
                websiteId = websiteId,
                title = title.trim().ifEmpty { UrlValidator.extractDisplayHost(url) },
                url = url,
                visitedAt = now,
            ),
        )
        historyDao.pruneOld(keepCount = MAX_HISTORY_ENTRIES)
    }

    override suspend fun savePlaybackProgress(
        websiteId: String?,
        title: String,
        pageUrl: String,
        streamUrl: String?,
        positionMs: Long,
        durationMs: Long,
    ) {
        val key = normalizeMediaKey(pageUrl)
        if (key.isBlank()) return

        // If user finished watching (>=94%), remove from Continue Watching cleanly.
        if (durationMs > 0L && positionMs.toFloat() / durationMs.toFloat() >= PlaybackProgress.COMPLETED_THRESHOLD) {
            playbackProgressDao.deleteByMediaKey(key)
            return
        }
        if (positionMs < PlaybackProgress.MIN_RESUME_POSITION_MS) return

        val cleanTitle = title.trim().ifEmpty { UrlValidator.extractDisplayHost(pageUrl) }
        playbackProgressDao.upsert(
            PlaybackProgressEntity(
                mediaKey = key,
                websiteId = websiteId,
                title = cleanTitle,
                pageUrl = pageUrl,
                streamUrl = streamUrl,
                positionMs = positionMs,
                durationMs = durationMs.coerceAtLeast(0L),
                updatedAt = clock(),
            ),
        )
        if (websiteId == null && cleanTitle.isNotBlank()) {
            playbackProgressDao.deleteDuplicateNativeEntries(
                keepMediaKey = key,
                title = cleanTitle,
            )
        }
        playbackProgressDao.pruneOld(keepCount = MAX_CONTINUE_WATCHING)
    }

    override suspend fun saveNextEpisodeProgress(
        previousMediaKey: String,
        nextMediaKey: String,
        title: String,
        tmdbId: Int?,
        seasonNumber: Int,
        episodeNumber: Int,
    ) {
        val prevKey = normalizeMediaKey(previousMediaKey)
        val nextKey = normalizeMediaKey(nextMediaKey)
        if (nextKey.isBlank()) return
        if (prevKey.isNotBlank() && prevKey != nextKey) {
            playbackProgressDao.deleteByMediaKey(prevKey)
        }
        val cleanTitle = title.trim().ifEmpty { "Series" }
        playbackProgressDao.upsert(
            PlaybackProgressEntity(
                mediaKey = nextKey,
                websiteId = null,
                title = cleanTitle,
                pageUrl = nextKey,
                streamUrl = null,
                positionMs = 0L,
                durationMs = 0L,
                updatedAt = clock(),
                isNextEpisode = true,
                tmdbId = tmdbId,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
            ),
        )
        playbackProgressDao.deleteDuplicateNativeEntries(
            keepMediaKey = nextKey,
            title = cleanTitle,
        )
        playbackProgressDao.pruneOld(keepCount = MAX_CONTINUE_WATCHING)
    }

    override suspend fun getPlaybackProgress(pageUrl: String): PlaybackProgress? {
        val key = normalizeMediaKey(pageUrl)
        if (key.isBlank()) return null
        return playbackProgressDao.getByMediaKey(key)?.toModel()?.takeIf { it.isInProgress }
    }

    override suspend fun removePlaybackProgress(mediaKey: String) {
        playbackProgressDao.deleteByMediaKey(mediaKey)
    }

    override suspend fun clearHistory() {
        historyDao.clearAll()
        playbackProgressDao.clearAll()
        websiteDao.clearAllLastVisited()
    }

    private fun normalizeMediaKey(pageUrl: String): String {
        return pageUrl.trim().substringBefore('#').trimEnd('/')
    }

    companion object {
        const val MAX_HISTORY_ENTRIES = 100
        const val MAX_CONTINUE_WATCHING = 25
        const val CURRENT_SEED_VERSION = 2
    }
}
