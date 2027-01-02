package com.streamflow.app.data.repository

import com.streamflow.app.BuildConfig
import com.streamflow.app.core.common.UrlValidationResult
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.core.database.NativeSourceDao
import com.streamflow.app.core.database.NativeSourceEntity
import com.streamflow.app.core.database.WatchlistDao
import com.streamflow.app.core.database.toStreamContent
import com.streamflow.app.core.database.toWatchlistEntity
import com.streamflow.app.integrations.addons.AddonHttpException
import com.streamflow.app.integrations.addons.AddonJsonParser
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.integrations.addons.StremioAddonClient
import com.streamflow.app.integrations.catalog.CatalogFeedType
import com.streamflow.app.integrations.catalog.CatalogMerger
import com.streamflow.app.integrations.catalog.CatalogProviderRegistry
import com.streamflow.app.integrations.catalog.VidSrcCatalogClient
import com.streamflow.app.integrations.core.CatalogSearch
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.ImdbIdParser
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.debrid.DebridConfig
import com.streamflow.app.integrations.imdb.ImdbCatalogRepository
import com.streamflow.app.integrations.imdb.ImdbCatalogSearchClient
import com.streamflow.app.integrations.plugins.PluginManager
import com.streamflow.app.integrations.providers.M3uPlaylistParser
import com.streamflow.app.integrations.providers.OpenCatalogSourceAdapter
import com.streamflow.app.integrations.scrapers.NativeScrapers
import com.streamflow.app.integrations.scrapers.ScrapeRequest
import com.streamflow.app.integrations.scrapers.ScraperProbeResult
import com.streamflow.app.integrations.scrapers.ScraperProbeRunner
import com.streamflow.app.integrations.scrapers.ScraperProviderInfo
import com.streamflow.app.integrations.providers.TmdbCatalogClient
import com.streamflow.app.integrations.providers.TmdbContentDetails
import com.streamflow.app.integrations.providers.TmdbEpisodeDetails
import com.streamflow.app.playback.PlaybackCompatibilityChecker
import com.streamflow.app.playback.ProviderOutcome
import com.streamflow.app.playback.SourceResolutionUpdate
import com.streamflow.app.playback.SourceResolver
import com.streamflow.app.playback.StreamCandidateProvider
import com.streamflow.app.playback.StreamFormat
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.transformWhile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NativeSourceInfo(
    val id: String,
    val name: String,
    val playlistUrl: String,
) {
    val isAddon: Boolean get() = id.startsWith(ADDON_ID_PREFIX)
    val isM3u: Boolean get() = !isAddon

    companion object {
        const val ADDON_ID_PREFIX = "addon-"
    }
}

data class NativeCatalogLoadResult(
    val items: List<StreamContent>,
    val errorMessage: String? = null,
    val page: Int = 1,
    val totalPages: Int = 1,
) {
    val hasMore: Boolean get() = page < totalPages
}

data class AddonProbeResult(
    val sourceId: String,
    val isHealthy: Boolean,
    val message: String,
    val latencyMs: Long,
)

interface NativeCatalogRepository {
    fun observeWatchlist(): Flow<List<StreamContent>>
    fun observeNativeSources(): Flow<List<NativeSourceInfo>>
    suspend fun loadCatalog(sources: List<NativeSourceInfo>, tmdbApiKey: String = ""): NativeCatalogLoadResult
    suspend fun searchTmdb(query: String, tmdbApiKey: String): List<StreamContent>
    suspend fun fetchCategoryCatalog(tmdbApiKey: String, categoryName: String): List<StreamContent> = emptyList()
    suspend fun fetchCategoryCatalogResult(
        tmdbApiKey: String,
        categoryName: String,
        contentType: ContentType? = null,
        page: Int = 1,
    ): NativeCatalogLoadResult = NativeCatalogLoadResult(
        items = fetchCategoryCatalog(tmdbApiKey, categoryName),
        page = page,
        totalPages = page,
    )
    suspend fun fetchTrailerUrl(tmdbApiKey: String, tmdbId: Int, contentType: ContentType): String?
    suspend fun fetchContentDetails(tmdbApiKey: String, content: StreamContent): TmdbContentDetails?
    suspend fun fetchHeroArtwork(tmdbApiKey: String, content: StreamContent): com.streamflow.app.integrations.providers.TmdbDetailsArtwork? = null
    suspend fun fetchSeasonEpisodes(tmdbApiKey: String, tmdbId: Int, seasonNumber: Int): List<TmdbEpisodeDetails>
    suspend fun fetchRelatedContent(tmdbApiKey: String, content: StreamContent): List<StreamContent> = emptyList()
    fun scraperProviders(): List<ScraperProviderInfo> = emptyList()
    fun scraperProbeLabels(): Map<String, String> = emptyMap()
    suspend fun probeScrapers(
        providerIds: Collection<String>? = null,
        debridConfig: DebridConfig = DebridConfig.NONE,
        onResult: suspend (ScraperProbeResult) -> Unit = {},
    ): List<ScraperProbeResult> = emptyList()
    suspend fun validateDebridKey(providerId: String, apiKey: String): Boolean = false
    fun resolveStreams(
        content: StreamContent,
        sources: List<NativeSourceInfo>,
        season: Int = 1,
        episode: Int = 1,
        disabledScraperIds: Set<String> = emptySet(),
        debridConfig: DebridConfig = DebridConfig.NONE,
        enabledPluginIds: Set<String> = emptySet(),
    ): Flow<SourceResolutionUpdate> = flowOf(SourceResolutionUpdate())
    suspend fun probeAddon(source: NativeSourceInfo): AddonProbeResult = AddonProbeResult(
        sourceId = source.id,
        isHealthy = false,
        message = "Not supported",
        latencyMs = 0L,
    )
    suspend fun toggleWatchlist(item: StreamContent, currentlyInWatchlist: Boolean)
    suspend fun addM3uSource(name: String, rawUrl: String): Result<NativeSourceInfo>
    suspend fun addAddonSource(name: String, rawManifestUrl: String): Result<NativeSourceInfo> =
        Result.failure(UnsupportedOperationException("Addons not supported"))
    suspend fun deleteNativeSource(id: String)
    fun evictResolutionCacheFor(content: StreamContent, season: Int = 1, episode: Int = 1) {}
    fun clearResolutionCache() {}
}

class LocalNativeCatalogRepository(
    private val watchlistDao: WatchlistDao,
    private val nativeSourceDao: NativeSourceDao,
    private val openAdapter: OpenCatalogSourceAdapter = OpenCatalogSourceAdapter(),
    private val addonClient: StremioAddonClient = StremioAddonClient(),
    private val nativeScrapers: NativeScrapers = NativeScrapers(),
    private val pluginManager: PluginManager? = null,
    private val scraperConcurrency: Int = LocalNativeCatalogRepository.SCRAPER_CONCURRENCY,
    private val pluginConcurrency: Int = SourceResolver.DEFAULT_MAX_PLUGIN_CONCURRENCY,
    private val sourceResolver: SourceResolver = SourceResolver(
        maxConcurrency = scraperConcurrency,
        maxPluginConcurrency = pluginConcurrency,
    ),
    private val clock: () -> Long = { System.currentTimeMillis() },
) : NativeCatalogRepository {

    private data class CachedResolution(
        val update: SourceResolutionUpdate,
        val expiresAtMs: Long,
    )

    /**
     * Persistent per-resolution session. Provider work runs in [resolutionScope] independently of UI
     * collectors: leaving Details for the player can drop the collector for longer than a timeout and
     * reattaching later still receives the latest snapshot while only unfinished providers continue.
     */
    private class ResolutionSession {
        val flow = MutableSharedFlow<SourceResolutionUpdate>(
            replay = 1,
            extraBufferCapacity = 32,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
        private val lock = Any()
        private var job: Job? = null
        private var cancelled = false
        private val terminalSent = AtomicBoolean(false)

        fun attach(job: Job) {
            val shouldCancel = synchronized(lock) {
                if (cancelled) true else {
                    this.job = job
                    false
                }
            }
            if (shouldCancel) job.cancel()
        }

        fun isCancelled(): Boolean = synchronized(lock) { cancelled }

        /** Emits the single terminal snapshot; returns false if another terminal already won. */
        fun emitTerminalUpdate(update: SourceResolutionUpdate): Boolean {
            if (!terminalSent.compareAndSet(false, true)) return false
            flow.tryEmit(update)
            return true
        }

        fun emitTerminal() {
            val last = flow.replayCache.lastOrNull() ?: SourceResolutionUpdate()
            emitTerminalUpdate(
                last.copy(
                    completedSources = last.totalSources,
                    isSearching = false,
                ),
            )
        }

        fun cancelAndTerminate() {
            val running = synchronized(lock) {
                cancelled = true
                job
            }
            running?.cancel()
            emitTerminal()
        }
    }

    private val resolutionCacheLock = Any()
    private val resolutionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightResolutions = ConcurrentHashMap<String, ResolutionSession>()
    private val resolutionCache = object : LinkedHashMap<String, CachedResolution>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedResolution>?): Boolean =
            size > MAX_RESOLUTION_CACHE_ENTRIES
    }

    private fun getCachedResolution(cacheKey: String): SourceResolutionUpdate? = synchronized(resolutionCacheLock) {
        val entry = resolutionCache[cacheKey]
        if (entry != null && clock() < entry.expiresAtMs) entry.update else {
            if (entry != null) resolutionCache.remove(cacheKey)
            null
        }
    }

    private fun cacheResolutionLocked(cacheKey: String, update: SourceResolutionUpdate) {
        val hasDebridLink = update.candidates.any {
            it.sourceName.contains("RD", ignoreCase = true) ||
                it.sourceName.contains("Torrentio", ignoreCase = true)
        }
        val ttl = when {
            update.candidates.isEmpty() -> EMPTY_RESOLUTION_CACHE_TTL_MS
            hasDebridLink -> DEBRID_RESOLUTION_CACHE_TTL_MS
            else -> RESOLUTION_CACHE_TTL_MS
        }
        resolutionCache[cacheKey] = CachedResolution(
            update = update,
            expiresAtMs = clock() + ttl,
        )
    }

    private fun cancelSessions(matches: (String) -> Boolean) {
        val keys = inFlightResolutions.keys.filter(matches)
        for (key in keys) {
            inFlightResolutions.remove(key)?.cancelAndTerminate()
        }
    }

    private fun resolutionCacheKey(
        content: StreamContent,
        sources: List<NativeSourceInfo>,
        season: Int,
        episode: Int,
        disabledScraperIds: Set<String>,
        debridConfig: DebridConfig,
        enabledPluginIds: Set<String>,
    ): String {
        val directPart = content.streamUrl?.trim()?.takeIf { it.isNotEmpty() }
        val stableId = when {
            directPart != null -> "direct:${content.sourceId}:${directPart.hashCode()}"
            content.tmdbId != null && content.tmdbId > 0 -> "tmdb:${content.tmdbId}"
            !content.imdbId.isNullOrBlank() -> "imdb:${content.imdbId.trim().lowercase()}"
            else -> "title:${content.sourceId}:${content.title.trim().lowercase()}:${content.releaseYear ?: 0}"
        }
        val pluginVersions = pluginManager?.state?.value?.plugins
            ?.filter { it.id in enabledPluginIds }
            ?.sortedBy { it.id }
            ?.joinToString(",") { "${it.id}@${it.version}" }
            ?: enabledPluginIds.sorted().joinToString(",")
        val configSig = buildString {
            append(disabledScraperIds.sorted().joinToString(","))
            append('|')
            append(debridConfig.preferredProviderId)
            append(':')
            append(debridConfig.apiKeys.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value.hashCode()}" })
            append('|')
            append(pluginVersions)
            append('|')
            append(sources.filter { it.isAddon }.map { it.playlistUrl }.sorted().joinToString(","))
        }.hashCode()
        return "$stableId|${content.contentType.name}|s$season|e$episode|cfg:$configSig"
    }

    private fun contentIdentityPrefix(content: StreamContent, season: Int, episode: Int): String {
        val directPart = content.streamUrl?.trim()?.takeIf { it.isNotEmpty() }
        val stableId = when {
            directPart != null -> "direct:${content.sourceId}:${directPart.hashCode()}"
            content.tmdbId != null && content.tmdbId > 0 -> "tmdb:${content.tmdbId}"
            !content.imdbId.isNullOrBlank() -> "imdb:${content.imdbId.trim().lowercase()}"
            else -> "title:${content.sourceId}:${content.title.trim().lowercase()}:${content.releaseYear ?: 0}"
        }
        return "$stableId|${content.contentType.name}|s$season|e$episode|"
    }

    override fun evictResolutionCacheFor(content: StreamContent, season: Int, episode: Int) {
        val prefix = contentIdentityPrefix(content, season, episode)
        // Keep cache eviction and session cancellation atomic with terminal cache inserts so a
        // finishing session cannot re-populate stale entries after an eviction.
        synchronized(resolutionCacheLock) {
            resolutionCache.entries.removeIf { it.key.startsWith(prefix) }
            cancelSessions { it.startsWith(prefix) }
        }
    }

    override fun clearResolutionCache() {
        addonClient.clearManifestCache()
        synchronized(resolutionCacheLock) {
            resolutionCache.clear()
            cancelSessions { true }
        }
    }

    @Volatile
    private var latestTmdbApiKey: String = BuildConfig.TMDB_API_KEY

    init {
        com.streamflow.app.integrations.scrapers.ScraperHttp.tmdbApiKeyProvider = { latestTmdbApiKey }
    }

    private val vidSrcClient = VidSrcCatalogClient(
        tmdbApiKeyProvider = { latestTmdbApiKey },
    )
    private val catalogRegistry = CatalogProviderRegistry(listOf(vidSrcClient))
    private val imdbRepository = ImdbCatalogRepository(
        ImdbCatalogSearchClient(tmdbApiKeyProvider = { latestTmdbApiKey }),
    )

    override fun observeWatchlist(): Flow<List<StreamContent>> {
        return watchlistDao.observeAll().map { entities ->
            entities.map { it.toStreamContent() }
        }
    }

    override fun observeNativeSources(): Flow<List<NativeSourceInfo>> {
        return nativeSourceDao.observeAll().map { entities ->
            entities.map { NativeSourceInfo(it.id, it.name, it.playlistUrl) }
        }
    }

    override suspend fun loadCatalog(
        sources: List<NativeSourceInfo>,
        tmdbApiKey: String,
    ): NativeCatalogLoadResult = coroutineScope {
        latestTmdbApiKey = tmdbApiKey.trim()

        val tmdbDeferred = async {
            if (latestTmdbApiKey.isNotEmpty()) {
                try {
                    TmdbCatalogClient.fetchDiscoverRows(latestTmdbApiKey)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
        }
        val vidSrcDeferred = async {
            try {
                catalogRegistry.fetchAllFeeds(
                    feeds = listOf(
                        CatalogFeedType.LATEST_MOVIES,
                        CatalogFeedType.RECENTLY_ADDED_MOVIES,
                        CatalogFeedType.LATEST_TV,
                        CatalogFeedType.LATEST_EPISODES,
                    ),
                    page = 1,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
        val imdbDeferred = async {
            try {
                imdbRepository.getTopRated(page = 1).items
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
        val openDeferred = async {
            openAdapter.getMovies().getOrDefault(emptyList())
        }
        val m3uDeferred = async {
            val m3uItems = mutableListOf<StreamContent>()
            for (source in sources.filter { it.isM3u }) {
                try {
                    val playlistText = fetchM3uTextBounded(source.playlistUrl) ?: continue
                    val parsed = withContext(Dispatchers.Default) {
                        M3uPlaylistParser.parse(
                            rawContent = playlistText,
                            sourceId = source.id,
                            sourceName = source.name,
                        )
                    }
                    m3uItems.addAll(parsed)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    continue
                }
            }
            m3uItems
        }
        val addonDeferred = async {
            val addonItems = mutableListOf<StreamContent>()
            for (source in sources.filter { it.isAddon }) {
                try {
                    val manifest = addonClient.fetchManifest(source.playlistUrl).getOrNull() ?: continue
                    for (catalog in manifest.catalogs.take(MAX_CATALOGS_PER_ADDON)) {
                        addonItems.addAll(addonClient.fetchCatalog(manifest, catalog))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    continue
                }
            }
            addonItems
        }

        val tmdbResult = tmdbDeferred.await()
        val addonItems = addonDeferred.await()
        val vidSrcItems = vidSrcDeferred.await()
        val imdbItems = imdbDeferred.await()
        val openItems = openDeferred.await()
        val m3uItems = m3uDeferred.await()
        val merged = withContext(Dispatchers.Default) {
            CatalogMerger.mergeByCategory(
                tmdbResult?.items.orEmpty(),
                addonItems,
                vidSrcItems,
                imdbItems,
                openItems,
                m3uItems,
            )
        }
        NativeCatalogLoadResult(items = merged, errorMessage = tmdbResult?.errorMessage)
    }

    override fun scraperProviders(): List<ScraperProviderInfo> = nativeScrapers.providerInfos()

    override fun scraperProbeLabels(): Map<String, String> = nativeScrapers.probeTargetLabels()

    override suspend fun probeScrapers(
        providerIds: Collection<String>?,
        debridConfig: DebridConfig,
        onResult: suspend (ScraperProbeResult) -> Unit,
    ): List<ScraperProbeResult> = ScraperProbeRunner(nativeScrapers).probeAll(
        providerIds = providerIds,
        debridConfig = debridConfig,
        onResult = onResult,
    )

    override suspend fun validateDebridKey(providerId: String, apiKey: String): Boolean =
        nativeScrapers.validateDebridKey(providerId, apiKey)

    override fun resolveStreams(
        content: StreamContent,
        sources: List<NativeSourceInfo>,
        season: Int,
        episode: Int,
        disabledScraperIds: Set<String>,
        debridConfig: DebridConfig,
        enabledPluginIds: Set<String>,
    ): Flow<SourceResolutionUpdate> {
        val cacheKey = resolutionCacheKey(
            content = content,
            sources = sources,
            season = season,
            episode = episode,
            disabledScraperIds = disabledScraperIds,
            debridConfig = debridConfig,
            enabledPluginIds = enabledPluginIds,
        )
        getCachedResolution(cacheKey)?.let { cached ->
            return flowOf(cached)
        }

        val session: ResolutionSession = inFlightResolutions[cacheKey] ?: run {
            val created = ResolutionSession()
            val winner = inFlightResolutions.putIfAbsent(cacheKey, created)
            if (winner != null) {
                winner
            } else {
                // A session may have completed between the cache check and reserving this key.
                getCachedResolution(cacheKey)?.let { cached ->
                    inFlightResolutions.remove(cacheKey, created)
                    return flowOf(cached)
                }

                val providers = buildResolutionProviders(
                    content = content,
                    sources = sources,
                    season = season,
                    episode = episode,
                    disabledScraperIds = disabledScraperIds,
                    debridConfig = debridConfig,
                    enabledPluginIds = enabledPluginIds,
                )

                fun finish(update: SourceResolutionUpdate) {
                    val active = synchronized(resolutionCacheLock) {
                        if (created.isCancelled()) {
                            false
                        } else {
                            cacheResolutionLocked(cacheKey, update)
                            inFlightResolutions.remove(cacheKey, created)
                            true
                        }
                    }
                    if (active) created.emitTerminalUpdate(update)
                }

                val job = resolutionScope.launch {
                    try {
                        sourceResolver.resolve(providers).collect { update ->
                            if (!update.isSearching) {
                                finish(update)
                            } else if (!created.isCancelled()) {
                                created.flow.emit(update)
                            }
                        }
                    } catch (e: CancellationException) {
                        inFlightResolutions.remove(cacheKey, created)
                        created.emitTerminal()
                        throw e
                    } catch (_: Exception) {
                        val last = created.flow.replayCache.lastOrNull()
                        val fallback = (last ?: SourceResolutionUpdate()).copy(
                            completedSources = last?.totalSources ?: 0,
                            isSearching = false,
                        )
                        finish(fallback)
                    }
                }
                created.attach(job)
                created
            }
        }

        return session.flow.transformWhile { update ->
            emit(update)
            update.isSearching
        }
    }

    private fun buildResolutionProviders(
        content: StreamContent,
        sources: List<NativeSourceInfo>,
        season: Int,
        episode: Int,
        disabledScraperIds: Set<String>,
        debridConfig: DebridConfig,
        enabledPluginIds: Set<String>,
    ): List<StreamCandidateProvider> {
        val providers = mutableListOf<StreamCandidateProvider>()

        val directUrl = content.streamUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (directUrl != null && PlaybackCompatibilityChecker.isNativePlaybackCompatible(directUrl)) {
            val format = PlaybackCompatibilityChecker.classifyFormat(directUrl)
            providers.add(
                object : StreamCandidateProvider {
                    override val providerId: String = content.sourceId
                    override val displayName: String = content.sourceName
                    override val budgetMs: Long = 1_500L
                    override val isPriority: Boolean = true
                    override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> = listOf(
                        ResolvedStreamCandidate(
                            id = "direct-${content.id}",
                            sourceId = content.sourceId,
                            sourceName = content.sourceName,
                            title = "${content.sourceName} Direct",
                            subtitle = content.category,
                            url = directUrl,
                            formatLabel = when (format) {
                                StreamFormat.HLS -> "HLS"
                                StreamFormat.DASH -> "DASH"
                                StreamFormat.MP4 -> "MP4"
                                StreamFormat.WEBM -> "WebM"
                                StreamFormat.MKV -> "MKV"
                                else -> "Direct"
                            },
                            priorityScore = 60,
                        ),
                    )
                },
            )
        }

        for (source in sources.filter { it.isAddon }) {
            providers.add(
                object : StreamCandidateProvider {
                    override val providerId: String = source.id
                    override val displayName: String = source.name
                    override val budgetMs: Long = 8_000L
                    override val supportsRetry: Boolean = true
                    override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> =
                        (fetchOutcome() as? ProviderOutcome.Success)?.candidates.orEmpty()

                    override suspend fun fetchOutcome(): ProviderOutcome {
                        val manifestRes = addonClient.fetchManifest(source.playlistUrl)
                        val manifest = manifestRes.getOrElse { err ->
                            return when (err) {
                                is AddonHttpException -> ProviderOutcome.HttpError(err.statusCode, err.message)
                                else -> ProviderOutcome.NetworkError(err.message)
                            }
                        }
                        return addonClient.fetchStreamsOutcome(manifest, content, season, episode)
                    }
                },
            )
        }

        if (content.contentType != ContentType.LIVE_CHANNEL) {
            val enabledScraperIds = nativeScrapers.providers
                .map { it.id }
                .filterNot { it in disabledScraperIds }
                .toSet()
            val requestProvider: suspend () -> ScrapeRequest? = { resolveScrapeRequest(content, season, episode) }
            providers.addAll(
                nativeScrapers.candidateProviders(
                    enabledIds = enabledScraperIds,
                    debridConfig = debridConfig,
                    requestProvider = requestProvider,
                ),
            )
            providers.addAll(
                pluginManager?.candidateProviders(
                    enabledPluginIds = enabledPluginIds,
                    requestProvider = requestProvider,
                ).orEmpty(),
            )
        }
        return providers
    }

    private suspend fun resolveScrapeRequest(
        content: StreamContent,
        season: Int,
        episode: Int,
    ): ScrapeRequest? {
        val isMovie = content.contentType == ContentType.MOVIE
        val isSeries = content.contentType == ContentType.SERIES || content.contentType == ContentType.EPISODE
        if (!isMovie && !isSeries) return null
        val tmdbId = content.tmdbId?.takeIf { it > 0 }?.toString()
            ?: content.imdbId?.let { imdb ->
                val key = latestTmdbApiKey
                if (key.isBlank()) null else kotlinx.coroutines.withTimeoutOrNull(3_500L) {
                    TmdbCatalogClient.findByImdbId(key, imdb)?.tmdbId?.takeIf { it > 0 }
                }
            }?.toString()
            ?: ""
        val title = content.title.trim()
        val imdbId = content.imdbId?.trim().orEmpty()
        if (tmdbId.isBlank() && imdbId.isBlank() && title.isBlank()) return null
        return ScrapeRequest(
            tmdbId = tmdbId,
            mediaType = if (isMovie) "movie" else "tv",
            season = season.coerceAtLeast(1),
            episode = episode.coerceAtLeast(1),
            title = title,
            year = content.releaseYear?.takeIf { it > 0 },
            imdbId = imdbId,
        )
    }

    override suspend fun searchTmdb(query: String, tmdbApiKey: String): List<StreamContent> {
        val cleanKey = tmdbApiKey.trim()
        latestTmdbApiKey = cleanKey
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return emptyList()

        val results = mutableListOf<StreamContent>()
        val imdbId = ImdbIdParser.normalize(cleanQuery)
        if (imdbId != null) {
            imdbRepository.lookupByImdbId(imdbId)?.let { results.add(it) }
        }

        val numericId = cleanQuery.toIntOrNull()?.takeIf { it > 0 }
        if (numericId != null && cleanKey.isNotEmpty()) {
            TmdbCatalogClient.fetchMovieDetails(cleanKey, numericId)?.let { d ->
                results.add(
                    StreamContent(
                        id = "tmdb-movie-${d.tmdbId}",
                        title = d.title,
                        posterUrl = d.posterUrl,
                        backdropUrl = d.backdropUrl,
                        description = d.overview,
                        contentType = ContentType.MOVIE,
                        sourceId = "tmdb",
                        sourceName = "TMDB",
                        category = "TMDB Lookup",
                        releaseYear = d.releaseYear,
                        rating = d.voteAverage,
                        tmdbId = d.tmdbId,
                        imdbId = d.imdbId,
                        runtimeMinutes = d.runtimeMinutes,
                        genres = d.genres,
                    ),
                )
            }
        }

        if (cleanKey.isNotEmpty() && cleanQuery.length >= 2 && imdbId == null) {
            val genre = CatalogSearch.canonicalGenre(cleanQuery)
            val intent = CatalogSearch.queryIntent(cleanQuery)
            val structured = when {
                genre != null -> TmdbCatalogClient.fetchCategoryCatalogResult(
                    apiKey = cleanKey,
                    categoryName = genre,
                    contentTypeFilter = when (intent) {
                        CatalogSearch.QueryIntent.ANIME_SERIES -> ContentType.SERIES
                        CatalogSearch.QueryIntent.ANIME_MOVIE -> ContentType.MOVIE
                        else -> null
                    },
                    pagesPerType = 2,
                ).items
                intent == CatalogSearch.QueryIntent.SERIES ->
                    TmdbCatalogClient.fetchTypeBrowse(cleanKey, ContentType.SERIES, pages = 2)
                intent == CatalogSearch.QueryIntent.MOVIE ->
                    TmdbCatalogClient.fetchTypeBrowse(cleanKey, ContentType.MOVIE, pages = 2)
                else -> emptyList()
            }
            if (structured.isNotEmpty()) {
                results.addAll(structured)
            } else {
                results.addAll(TmdbCatalogClient.searchMulti(cleanKey, cleanQuery))
            }
        }
        return withContext(Dispatchers.Default) {
            CatalogMerger.mergeByCategory(results)
        }
    }

    override suspend fun fetchTrailerUrl(
        tmdbApiKey: String,
        tmdbId: Int,
        contentType: ContentType,
    ): String? {
        if (tmdbApiKey.isBlank()) return null
        return TmdbCatalogClient.fetchYoutubeTrailerUrl(tmdbApiKey, tmdbId, contentType)
    }

    override suspend fun fetchContentDetails(
        tmdbApiKey: String,
        content: StreamContent,
    ): TmdbContentDetails? {
        val cleanKey = tmdbApiKey.trim()
        if (cleanKey.isEmpty()) return null
        val tmdbId = content.tmdbId?.takeIf { it > 0 }
            ?: content.imdbId?.let { TmdbCatalogClient.findByImdbId(cleanKey, it)?.tmdbId }
            ?: TmdbCatalogClient.findByTitleAndYear(
                apiKey = cleanKey,
                title = content.title,
                contentType = content.contentType,
                releaseYear = content.releaseYear,
            )
            ?: return null
        return if (content.contentType == ContentType.SERIES || content.contentType == ContentType.EPISODE) {
            TmdbCatalogClient.fetchTvDetails(cleanKey, tmdbId)
        } else {
            TmdbCatalogClient.fetchMovieDetails(cleanKey, tmdbId)
        }
    }

    override suspend fun fetchHeroArtwork(
        tmdbApiKey: String,
        content: StreamContent,
    ): com.streamflow.app.integrations.providers.TmdbDetailsArtwork? {
        val cleanKey = tmdbApiKey.trim()
        val tmdbId = content.tmdbId?.takeIf { it > 0 } ?: return null
        if (cleanKey.isEmpty()) return null
        return TmdbCatalogClient.fetchDetailsArtwork(
            apiKey = cleanKey,
            tmdbId = tmdbId,
            contentType = content.contentType,
            fallbackPosterUrl = content.posterUrl,
            fallbackBackdropUrl = content.backdropUrl,
            fallbackImdbId = content.imdbId,
        )
    }

    override suspend fun fetchSeasonEpisodes(
        tmdbApiKey: String,
        tmdbId: Int,
        seasonNumber: Int,
    ): List<TmdbEpisodeDetails> {
        if (tmdbApiKey.isBlank() || tmdbId <= 0) return emptyList()
        return TmdbCatalogClient.fetchTvSeasonEpisodes(tmdbApiKey, tmdbId, seasonNumber)
    }

    override suspend fun fetchRelatedContent(
        tmdbApiKey: String,
        content: StreamContent,
    ): List<StreamContent> {
        val cleanKey = tmdbApiKey.trim()
        if (cleanKey.isEmpty()) return emptyList()
        val tmdbId = content.tmdbId?.takeIf { it > 0 }
            ?: content.imdbId?.let { TmdbCatalogClient.findByImdbId(cleanKey, it)?.tmdbId }
            ?: return emptyList()
        return TmdbCatalogClient.fetchRelated(cleanKey, tmdbId, content.contentType)
            .filter { it.id != content.id && it.tmdbId != content.tmdbId }
    }

    override suspend fun fetchCategoryCatalog(tmdbApiKey: String, categoryName: String): List<StreamContent> =
        fetchCategoryCatalogResult(tmdbApiKey, categoryName, contentType = null).items

    override suspend fun fetchCategoryCatalogResult(
        tmdbApiKey: String,
        categoryName: String,
        contentType: ContentType?,
        page: Int,
    ): NativeCatalogLoadResult {
        val cleanKey = tmdbApiKey.trim().ifEmpty { BuildConfig.TMDB_API_KEY }
        if (cleanKey.isEmpty()) {
            return NativeCatalogLoadResult(
                items = emptyList(),
                errorMessage = "TMDB API key is missing.",
                page = page,
                totalPages = 1,
            )
        }
        val result = if (page <= 1) {
            TmdbCatalogClient.fetchCategoryCatalogResult(
                apiKey = cleanKey,
                categoryName = categoryName,
                contentTypeFilter = contentType,
                pagesPerType = 2,
            )
        } else {
            TmdbCatalogClient.fetchCategoryPage(
                apiKey = cleanKey,
                categoryName = categoryName,
                contentTypeFilter = contentType,
                page = page,
            )
        }
        return NativeCatalogLoadResult(
            items = result.items,
            errorMessage = result.errorMessage,
            page = result.page,
            totalPages = result.totalPages,
        )
    }

    override suspend fun toggleWatchlist(item: StreamContent, currentlyInWatchlist: Boolean) {
        if (currentlyInWatchlist) {
            watchlistDao.deleteById(item.id)
        } else {
            watchlistDao.upsert(item.toWatchlistEntity(addedAt = clock()))
        }
    }

    override suspend fun addM3uSource(name: String, rawUrl: String): Result<NativeSourceInfo> {
        val validation = UrlValidator.validateAndNormalize(rawUrl)
        if (validation is UrlValidationResult.Invalid) {
            return Result.failure(IllegalArgumentException(validation.reason))
        }
        val normalizedUrl = (validation as UrlValidationResult.Valid).normalizedUrl
        val resolvedName = name.trim().ifEmpty { UrlValidator.extractDisplayHost(normalizedUrl) }
        val info = NativeSourceInfo(
            id = "m3u-${UUID.randomUUID()}",
            name = resolvedName,
            playlistUrl = normalizedUrl,
        )
        nativeSourceDao.upsert(
            NativeSourceEntity(
                id = info.id,
                name = info.name,
                playlistUrl = info.playlistUrl,
                addedAt = clock(),
            ),
        )
        return Result.success(info)
    }

    override suspend fun addAddonSource(name: String, rawManifestUrl: String): Result<NativeSourceInfo> {
        val normalized = AddonJsonParser.normalizeManifestUrl(rawManifestUrl)
            ?: return Result.failure(IllegalArgumentException("Enter a valid http:// or https:// addon manifest URL."))
        val manifestResult = addonClient.fetchManifest(normalized, forceRefresh = true)
        val manifest = manifestResult.getOrElse { return Result.failure(it) }
        val resolvedName = name.trim().ifEmpty { manifest.name }
        val info = NativeSourceInfo(
            id = "${NativeSourceInfo.ADDON_ID_PREFIX}${UUID.randomUUID()}",
            name = resolvedName,
            playlistUrl = manifest.manifestUrl,
        )
        nativeSourceDao.upsert(
            NativeSourceEntity(
                id = info.id,
                name = info.name,
                playlistUrl = info.playlistUrl,
                addedAt = clock(),
            ),
        )
        return Result.success(info)
    }

    override suspend fun probeAddon(source: NativeSourceInfo): AddonProbeResult {
        val startMs = clock()
        val result = addonClient.fetchManifest(source.playlistUrl, forceRefresh = true)
        val elapsed = (clock() - startMs).coerceAtLeast(0L)
        return result.fold(
            onSuccess = { manifest ->
                val caps = manifest.resources.ifEmpty { setOf("unknown") }.joinToString(" · ")
                AddonProbeResult(
                    sourceId = source.id,
                    isHealthy = true,
                    message = "v${manifest.version.ifBlank { "1" }} • $caps (${elapsed}ms)",
                    latencyMs = elapsed,
                )
            },
            onFailure = { err ->
                AddonProbeResult(
                    sourceId = source.id,
                    isHealthy = false,
                    message = err.message ?: "Unreachable",
                    latencyMs = elapsed,
                )
            },
        )
    }

    override suspend fun deleteNativeSource(id: String) {
        nativeSourceDao.deleteById(id)
    }

    private suspend fun fetchM3uTextBounded(urlString: String): String? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "StreamFlow/1.0")
            }
            if (connection.responseCode !in 200..299) return@withContext null

            val sb = StringBuilder()
            BufferedReader(InputStreamReader(connection.inputStream)).use { reader ->
                val buffer = CharArray(4096)
                var totalRead = 0
                while (totalRead < MAX_PLAYLIST_CHARS) {
                    currentCoroutineContext().ensureActive()
                    val count = reader.read(buffer)
                    if (count <= 0) break
                    val toAppend = minOf(count, MAX_PLAYLIST_CHARS - totalRead)
                    sb.append(buffer, 0, toAppend)
                    totalRead += toAppend
                }
            }
            sb.toString()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val MAX_PLAYLIST_CHARS = 750_000
        private const val MAX_CATALOGS_PER_ADDON = 2
        private const val MAX_RESOLUTION_CACHE_ENTRIES = 24
        private const val RESOLUTION_CACHE_TTL_MS = 5 * 60_000L
        private const val DEBRID_RESOLUTION_CACHE_TTL_MS = 2 * 60_000L
        private const val EMPTY_RESOLUTION_CACHE_TTL_MS = 30_000L
        const val SCRAPER_CONCURRENCY = 10
    }
}
