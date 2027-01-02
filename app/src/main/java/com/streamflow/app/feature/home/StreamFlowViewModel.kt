package com.streamflow.app.feature.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.streamflow.app.browser.BrowserPolicy
import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.core.backup.BackupRepository
import com.streamflow.app.core.common.AppContainer
import com.streamflow.app.core.common.AppUpdateChecker
import com.streamflow.app.core.common.AppUpdateDownloadState
import com.streamflow.app.core.common.AppUpdateInstaller
import com.streamflow.app.core.common.AppUpdateNotifier
import com.streamflow.app.core.common.AppUpdateResult
import com.streamflow.app.data.model.AppThemeMode
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.DefaultVideoQuality
import com.streamflow.app.data.model.HistoryEntry
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.data.model.PreferredAudioLanguage
import com.streamflow.app.data.model.PreferredSubtitleLanguage
import com.streamflow.app.data.model.SubtitleStylePreset
import com.streamflow.app.data.model.SubtitleTextScale
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.data.model.WebsiteRenderMode
import com.streamflow.app.data.repository.AddonProbeResult
import com.streamflow.app.data.repository.NativeCatalogLoadResult
import com.streamflow.app.data.repository.NativeCatalogRepository
import com.streamflow.app.data.repository.NativeSourceInfo
import com.streamflow.app.data.repository.PreferencesRepository
import com.streamflow.app.data.repository.WebsiteRepository
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.debrid.DebridConfig
import com.streamflow.app.integrations.debrid.DebridProviders
import com.streamflow.app.integrations.embeds.EmbedProvider
import com.streamflow.app.integrations.plugins.PluginManager
import com.streamflow.app.integrations.plugins.PluginRepositoryState
import com.streamflow.app.integrations.providers.TmdbCatalogClient
import com.streamflow.app.integrations.providers.TmdbContentDetails
import com.streamflow.app.integrations.providers.TmdbEpisodeDetails
import com.streamflow.app.integrations.scrapers.ScraperProviderInfo
import com.streamflow.app.integrations.trakt.TraktDeviceCode
import com.streamflow.app.integrations.trakt.TraktManager
import com.streamflow.app.integrations.trakt.TraktPollResult
import com.streamflow.app.playback.DirectPlaybackLaunch
import com.streamflow.app.playback.PlaybackCompatibilityChecker
import com.streamflow.app.playback.PlaybackManager
import com.streamflow.app.playback.PlaybackRequest
import com.streamflow.app.playback.PlaybackResult
import com.streamflow.app.playback.ProviderDiagnostics
import com.streamflow.app.playback.ProviderHealthTracker
import com.streamflow.app.playback.SourceHealthProbe
import com.streamflow.app.playback.SourceResolutionUpdate
import com.streamflow.app.playback.canonicalProgressKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class ResumeCandidatesReadyException : Exception()

data class TraktUiState(
    val deviceCode: TraktDeviceCode? = null,
    val isPolling: Boolean = false,
    val error: String? = null,
)

data class RecommendationsState(
    val items: List<StreamContent> = emptyList(),
    val isPersonalized: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
) {
    val shelfTitle: String
        get() = if (isPersonalized) "Recommended For You" else "Top Rated"
}

data class StreamFlowUiState(
    val websites: List<WebsiteItem> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val continueWatching: List<PlaybackProgress> = emptyList(),
    val watchlist: List<StreamContent> = emptyList(),
    val nativeSources: List<NativeSourceInfo> = emptyList(),
    val nativeScraperProviders: List<ScraperProviderInfo> = emptyList(),
    val scraperHealth: Map<String, ProviderDiagnostics> = emptyMap(),
    val probingScrapers: Map<String, String> = emptyMap(),
    val pluginState: PluginRepositoryState = PluginRepositoryState(),
    val nativeCatalog: List<StreamContent> = emptyList(),
    val isLoadingCatalog: Boolean = false,
    val catalogError: String? = null,
    val recommendations: RecommendationsState = RecommendationsState(),
    val preferences: BrowserPreferences = BrowserPreferences(),
    val statusMessage: String? = null,
    val isOnline: Boolean = true,
    val isCheckingUpdate: Boolean = false,
    val availableUpdate: AppUpdateResult.UpdateAvailable? = null,
    val showUpdateDialog: Boolean = false,
    val updateDownload: AppUpdateDownloadState = AppUpdateDownloadState.Idle,
    val trakt: TraktUiState = TraktUiState(),
) {
    val isUpdateReadyToInstall: Boolean
        get() = updateDownload is AppUpdateDownloadState.ReadyToInstall
    val recentlyVisited: List<WebsiteItem>
        get() = websites
            .filter { it.lastVisitedAt != null }
            .sortedByDescending { it.lastVisitedAt }

    val favorites: List<WebsiteItem>
        get() = websites.filter { it.isFavorite }

    val streamingWebsites: List<WebsiteItem>
        get() = websites.filter {
            it.category == WebsiteCategory.STREAMING ||
                it.category == WebsiteCategory.LIVE_TV ||
                it.category == WebsiteCategory.ANIME ||
                it.category == WebsiteCategory.CUSTOM
        }

    val officialWebsites: List<WebsiteItem>
        get() = websites.filter { it.category == WebsiteCategory.OFFICIAL }
}

private data class NativeCatalogSnapshot(
    val watchlist: List<StreamContent> = emptyList(),
    val sources: List<NativeSourceInfo> = emptyList(),
    val catalog: List<StreamContent> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

class StreamFlowViewModel(
    private val websiteRepository: WebsiteRepository,
    private val preferencesRepository: PreferencesRepository,
    private val nativeCatalogRepository: NativeCatalogRepository? = null,
    private val playbackManager: PlaybackManager = PlaybackManager(),
    private val pluginManager: PluginManager? = null,
    private val isOnlineFlow: StateFlow<Boolean> = MutableStateFlow(true),
    private val backupRepository: BackupRepository? = null,
    private val watchNextSync: suspend (List<PlaybackProgress>) -> Unit = {},
    private val traktManager: TraktManager? = null,
    private val appContext: Context? = null,
) : ViewModel() {

    private val scraperProviders: List<ScraperProviderInfo> =
        nativeCatalogRepository?.scraperProviders().orEmpty()
    private val pluginStateFlow: Flow<PluginRepositoryState> =
        pluginManager?.state ?: flowOf(PluginRepositoryState())
    private val pluginState = pluginStateFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = PluginRepositoryState(),
    )
    private val statusMessage = MutableStateFlow<String?>(null)
    private val scraperHealth = MutableStateFlow<Map<String, ProviderDiagnostics>>(emptyMap())
    private val probingScrapers = MutableStateFlow<Map<String, String>>(emptyMap())
    private var scraperProbesCompleted: Boolean = false
    private var scraperProbeJob: Job? = null
    private var scraperProbeGeneration: Long = 0L
    private val isCheckingUpdate = MutableStateFlow(false)
    private val availableUpdate = MutableStateFlow<AppUpdateResult.UpdateAvailable?>(null)
    private val showUpdateDialog = MutableStateFlow(false)
    private val updateDownload = MutableStateFlow<AppUpdateDownloadState>(AppUpdateDownloadState.Idle)
    private var updateDownloadJob: Job? = null
    private val traktState = MutableStateFlow(TraktUiState())
    private var traktPollJob: Job? = null
    private var lastAutoUpdateCheckAtMs: Long = 0L
    private var lastAutoUpdateAttemptAtMs: Long = 0L
    private var lastAutoUpdateSucceeded: Boolean = false
    private var dismissedUpdateDialogVersion: String? = null
    private val recommendationsState = MutableStateFlow(RecommendationsState())
    private var recommendationsJob: Job? = null
    private var lastRecommendationSeedKey: String? = null
    private val nativeCatalogItems = MutableStateFlow<List<StreamContent>>(emptyList())
    private val isLoadingCatalog = MutableStateFlow(false)
    private val catalogError = MutableStateFlow<String?>(null)
    private var catalogLoadJob: Job? = null
    private var catalogRefreshToken: Long = 0L

    // Live background source resolution while video playback is active.
    private val _livePlaybackCandidates = MutableStateFlow<List<ResolvedStreamCandidate>>(emptyList())
    val livePlaybackCandidates: StateFlow<List<ResolvedStreamCandidate>> = _livePlaybackCandidates
    private val _isResolvingMoreSources = MutableStateFlow(false)
    val isResolvingMoreSources: StateFlow<Boolean> = _isResolvingMoreSources
    private val _liveBetterSourceNotice = MutableStateFlow<String?>(null)
    val liveBetterSourceNotice: StateFlow<String?> = _liveBetterSourceNotice
    private var liveSourceJob: Job? = null

    private val nativeSnapshotFlow = if (nativeCatalogRepository != null) {
        combine(
            nativeCatalogRepository.observeWatchlist(),
            nativeCatalogRepository.observeNativeSources(),
            nativeCatalogItems,
            isLoadingCatalog,
            catalogError,
        ) { watchlist, sources, catalog, loading, error ->
            NativeCatalogSnapshot(watchlist, sources, catalog, loading, error)
        }
    } else {
        MutableStateFlow(NativeCatalogSnapshot())
    }

    val uiState: StateFlow<StreamFlowUiState> = combine(
        websiteRepository.observeWebsites(),
        websiteRepository.observeHistory(),
        websiteRepository.observeContinueWatching(),
        preferencesRepository.observePreferences(),
        nativeSnapshotFlow,
    ) { websites, history, continueWatching, preferences, nativeSnap ->
        StreamFlowUiState(
            websites = websites,
            history = history,
            continueWatching = continueWatching,
            watchlist = nativeSnap.watchlist,
            nativeSources = nativeSnap.sources,
            nativeScraperProviders = scraperProviders.map { provider ->
                if (provider.requiresDebrid) {
                    provider.copy(isAvailable = preferences.hasDebridKey)
                } else {
                    provider
                }
            },
            nativeCatalog = nativeSnap.catalog,
            isLoadingCatalog = nativeSnap.isLoading,
            catalogError = nativeSnap.error,
            preferences = preferences,
            statusMessage = null,
        )
    }.combine(pluginState) { state, plugins ->
        state.copy(pluginState = plugins)
    }.combine(statusMessage) { state, message ->
        state.copy(statusMessage = message)
    }.combine(isOnlineFlow) { state, online ->
        state.copy(isOnline = online)
    }.combine(isCheckingUpdate) { state, checking ->
        state.copy(isCheckingUpdate = checking)
    }.combine(availableUpdate) { state, update ->
        state.copy(availableUpdate = update)
    }.combine(showUpdateDialog) { state, show ->
        state.copy(showUpdateDialog = show)
    }.combine(updateDownload) { state, download ->
        state.copy(updateDownload = download)
    }.combine(recommendationsState) { state, recs ->
        state.copy(recommendations = recs)
    }.combine(traktState) { state, trakt ->
        state.copy(trakt = trakt)
    }.combine(scraperHealth) { state, health ->
        state.copy(scraperHealth = health)
    }.combine(probingScrapers) { state, probing ->
        state.copy(probingScrapers = probing)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = StreamFlowUiState(isOnline = isOnlineFlow.value),
    )

    init {
        viewModelScope.launch {
            websiteRepository.ensurePreloadedWebsites()
        }
        viewModelScope.launch {
            pluginManager?.initialize()
        }
        syncWatchNextRow()
        viewModelScope.launch {
            var wasOffline = !isOnlineFlow.value
            isOnlineFlow.collect { online ->
                if (!online) {
                    wasOffline = true
                } else if (wasOffline) {
                    wasOffline = false
                    statusMessage.value = "Back online! Refreshing catalog…"
                    refreshNativeCatalog()
                    checkForAppUpdateAutomatically()
                }
            }
        }
        refreshNativeCatalog()
        // Silently check GitHub Releases shortly after launch so users get an automatic update popup.
        viewModelScope.launch {
            kotlinx.coroutines.delay(1_200L)
            if (isOnlineFlow.value) {
                checkForAppUpdateAutomatically()
            }
        }
    }

    fun refreshNativeCatalog() {
        val repo = nativeCatalogRepository ?: return
        catalogLoadJob?.cancel()
        val token = ++catalogRefreshToken
        catalogLoadJob = viewModelScope.launch {
            isLoadingCatalog.value = true
            catalogError.value = null
            try {
                val sources = withContext(Dispatchers.IO) { repo.observeNativeSources().first() }
                val tmdbKey = withContext(Dispatchers.IO) {
                    preferencesRepository.observePreferences().first().tmdbApiKey
                }
                val result = repo.loadCatalog(sources, tmdbKey)
                if (token == catalogRefreshToken) {
                    // Avoid state churn/recomposition when periodic auto-refresh returns the same catalog.
                    if (nativeCatalogItems.value != result.items) {
                        nativeCatalogItems.value = result.items
                    }
                    catalogError.value = if (!isOnlineFlow.value && result.items.isEmpty()) {
                        null
                    } else {
                        result.errorMessage
                    }
                    // Load bounded personalized recommendations asynchronously so home rendering is never blocked.
                    refreshRecommendations(force = false)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token == catalogRefreshToken) {
                    catalogError.value = if (!isOnlineFlow.value) {
                        null
                    } else {
                        e.message ?: "Unable to load catalog"
                    }
                }
            } finally {
                if (token == catalogRefreshToken) {
                    isLoadingCatalog.value = false
                }
            }
        }
    }

    private suspend fun currentTmdbApiKey(): String {
        return preferencesRepository.observePreferences().first().tmdbApiKey
    }

    suspend fun searchTmdbOnline(query: String): List<StreamContent> {
        val repo = nativeCatalogRepository ?: return emptyList()
        return withContext(Dispatchers.IO) {
            repo.searchTmdb(query, currentTmdbApiKey())
        }
    }

    fun refreshRecommendations(force: Boolean = false) {
        val repo = nativeCatalogRepository ?: return
        recommendationsJob?.cancel()
        recommendationsJob = viewModelScope.launch {
            val tmdbKey = currentTmdbApiKey()
            val watchlistSeeds = uiState.value.watchlist
                .filter { (it.tmdbId ?: 0) > 0 || !it.imdbId.isNullOrBlank() }
                .take(2)
            val seeds = if (watchlistSeeds.isNotEmpty()) {
                watchlistSeeds
            } else {
                // Match Continue Watching entries back to catalog items with TMDB IDs.
                val catalogByTitle = uiState.value.nativeCatalog.associateBy { it.title.lowercase() }
                uiState.value.continueWatching
                    .mapNotNull { cw -> catalogByTitle[cw.title.lowercase()] }
                    .filter { (it.tmdbId ?: 0) > 0 || !it.imdbId.isNullOrBlank() }
                    .distinctBy { TmdbCatalogClient.stableContentKey(it) }
                    .take(2)
            }
            if (tmdbKey.isBlank() || seeds.isEmpty() || !isOnlineFlow.value) {
                lastRecommendationSeedKey = null
                recommendationsState.value = RecommendationsState(
                    items = emptyList(),
                    isPersonalized = false,
                    isLoading = false,
                    errorMessage = null,
                )
                return@launch
            }
            val seedKey = seeds.joinToString("|") { TmdbCatalogClient.stableContentKey(it) }
            if (!force && seedKey == lastRecommendationSeedKey && recommendationsState.value.items.isNotEmpty()) {
                return@launch
            }
            recommendationsState.value = recommendationsState.value.copy(isLoading = true, errorMessage = null)
            try {
                val seedKeys = seeds.mapTo(mutableSetOf()) { TmdbCatalogClient.stableContentKey(it) }
                val collected = mutableListOf<StreamContent>()
                for (seed in seeds) {
                    collected.addAll(repo.fetchRelatedContent(tmdbKey, seed).take(10))
                }
                val deduped = collected
                    .filter { TmdbCatalogClient.stableContentKey(it) !in seedKeys }
                    .filter { !it.posterUrl.isNullOrBlank() }
                    .distinctBy { TmdbCatalogClient.stableContentKey(it) }
                    .take(16)
                lastRecommendationSeedKey = seedKey
                recommendationsState.value = RecommendationsState(
                    items = deduped,
                    isPersonalized = deduped.isNotEmpty(),
                    isLoading = false,
                    errorMessage = null,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                recommendationsState.value = RecommendationsState(
                    items = emptyList(),
                    isPersonalized = false,
                    isLoading = false,
                    errorMessage = e.message ?: "Could not load recommendations",
                )
            }
        }
    }

    suspend fun fetchCategoryCatalog(categoryName: String): List<StreamContent> {
        return fetchCategoryCatalogResult(categoryName, contentType = null).items
    }

    suspend fun fetchCategoryCatalogResult(
        categoryName: String,
        contentType: ContentType?,
        page: Int = 1,
    ): NativeCatalogLoadResult {
        val repo = nativeCatalogRepository ?: return NativeCatalogLoadResult(emptyList())
        return repo.fetchCategoryCatalogResult(currentTmdbApiKey(), categoryName, contentType, page)
    }

    fun recordSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        viewModelScope.launch {
            preferencesRepository.addSearchQuery(clean)
        }
    }

    fun removeSearchQuery(query: String) {
        viewModelScope.launch {
            preferencesRepository.removeSearchQuery(query)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            preferencesRepository.clearSearchHistory()
        }
    }

    suspend fun fetchTrailerUrl(content: StreamContent): String? {
        val repo = nativeCatalogRepository ?: return null
        val tmdbId = content.tmdbId ?: return null
        return repo.fetchTrailerUrl(currentTmdbApiKey(), tmdbId, content.contentType)
    }

    suspend fun fetchContentDetails(content: StreamContent): TmdbContentDetails? {
        val repo = nativeCatalogRepository ?: return null
        return repo.fetchContentDetails(currentTmdbApiKey(), content)
    }

    suspend fun fetchHeroArtwork(content: StreamContent): com.streamflow.app.integrations.providers.TmdbDetailsArtwork? {
        val repo = nativeCatalogRepository ?: return null
        return repo.fetchHeroArtwork(currentTmdbApiKey(), content)
    }

    suspend fun fetchOnlineSubtitles(
        content: StreamContent,
        season: Int? = null,
        episode: Int? = null,
        streamTitleHint: String? = null,
    ): List<com.streamflow.app.integrations.subtitles.OnlineSubtitle> {
        val apiKey = currentTmdbApiKey().trim()
        val imdbId = content.imdbId?.takeIf { it.isNotBlank() }
            ?: if (apiKey.isNotEmpty() && content.tmdbId != null && content.tmdbId > 0) {
                com.streamflow.app.integrations.providers.TmdbCatalogClient
                    .fetchExternalIds(apiKey, content.tmdbId, content.contentType)
                    ?.imdbId
            } else {
                null
            }
        if (imdbId.isNullOrBlank()) return emptyList()
        val preferredLang = uiState.value.preferences.preferredSubtitleLanguage.languageCode
        return com.streamflow.app.integrations.subtitles.OpenSubtitlesClient.shared.fetchSubtitles(
            imdbId = imdbId,
            contentType = content.contentType,
            season = season,
            episode = episode,
            preferredLanguageCode = preferredLang,
            streamTitleHint = streamTitleHint,
        )
    }

    suspend fun fetchSeasonEpisodes(tmdbId: Int, seasonNumber: Int): List<TmdbEpisodeDetails> {
        val repo = nativeCatalogRepository ?: return emptyList()
        return repo.fetchSeasonEpisodes(currentTmdbApiKey(), tmdbId, seasonNumber)
    }

    suspend fun fetchRelatedContent(content: StreamContent): List<StreamContent> {
        val repo = nativeCatalogRepository ?: return emptyList()
        val tmdbRelated = try {
            repo.fetchRelatedContent(currentTmdbApiKey(), content)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        if (tmdbRelated.isNotEmpty()) return tmdbRelated

        // Offline / missing-TMDB fallback: match titles from the already-loaded catalog by genre,
        // then by the same category or content type.
        val catalog = uiState.value.nativeCatalog
        val genres = content.genres.map { it.lowercase() }.toSet()
        val candidates = catalog.asSequence()
            .filter { it.id != content.id && it.tmdbId != content.tmdbId }
            .filter { it.contentType == content.contentType || it.contentType == ContentType.SERIES || it.contentType == ContentType.MOVIE }
            .distinctBy { it.tmdbId ?: it.id }
            .toList()
        if (genres.isNotEmpty()) {
            val genreMatches = candidates.filter { item ->
                item.genres.any { it.lowercase() in genres }
            }.sortedByDescending { item ->
                item.genres.count { it.lowercase() in genres }
            }.take(16)
            if (genreMatches.isNotEmpty()) return genreMatches
        }
        return candidates
            .filter { it.category == content.category && !it.category.equals("Open Cinema", ignoreCase = true) }
            .take(16)
    }

    fun toggleWatchlist(item: StreamContent) {
        val repo = nativeCatalogRepository ?: return
        viewModelScope.launch {
            val currentlySaved = uiState.value.watchlist.any { it.id == item.id }
            repo.toggleWatchlist(item, currentlySaved)
            statusMessage.value = if (currentlySaved) {
                "Removed ${item.title} from Watchlist"
            } else {
                "Added ${item.title} to Watchlist"
            }
            refreshRecommendations(force = false)
        }
    }

    fun refreshAllSources() {
        val repo = nativeCatalogRepository
        val manager = pluginManager
        viewModelScope.launch {
            statusMessage.value = "Refreshing sources & probing providers…"
            repo?.clearResolutionCache()
            scraperProbeJob?.cancel()
            scraperProbesCompleted = false
            scraperProbeGeneration++
            probingScrapers.value = emptyMap()
            ProviderHealthTracker.shared.clearDiagnostics()
            scraperHealth.value = emptyMap()
            SourceHealthProbe.clearAll()
            refreshNativeCatalog()
            val repos = uiState.value.pluginState.repositories
            var refreshedCount = 0
            var failedCount = 0
            if (manager != null && repos.isNotEmpty()) {
                repos.forEach { pluginRepo ->
                    manager.refreshRepository(pluginRepo.url)
                        .onSuccess { refreshedCount++ }
                        .onFailure { failedCount++ }
                }
            }
            statusMessage.value = when {
                repos.isEmpty() -> "Sources refreshed"
                failedCount == 0 -> "Refreshed catalog & $refreshedCount plugin repo(s)"
                else -> "Refreshed $refreshedCount repo(s), $failedCount failed"
            }
        }
    }

    /**
     * Direct Sources Hub smoke probes. Auto-probes are cached for the session; [force] re-tests every
     * provider and bypasses lookup caches. Diagnostics are recorded without touching breaker state.
     */
    fun probeScrapers(force: Boolean = false) {
        val repo = nativeCatalogRepository ?: return
        if (!force && scraperProbesCompleted) return
        if (!force && scraperProbeJob?.isActive == true) return
        val providerIds = scraperProviders.map { it.id }
        if (providerIds.isEmpty()) return
        scraperProbeJob?.cancel()
        val generation = ++scraperProbeGeneration
        val labels = repo.scraperProbeLabels()
        probingScrapers.value = providerIds.associateWith { id -> labels[id].orEmpty() }
        val preferences = uiState.value.preferences
        val debridConfig = DebridConfig(
            apiKeys = preferences.debridApiKeys,
            preferredProviderId = preferences.preferredDebridProviderId,
        )
        scraperProbeJob = viewModelScope.launch {
            try {
                repo.probeScrapers(
                    providerIds = providerIds,
                    debridConfig = debridConfig,
                    onResult = { result ->
                        if (generation == scraperProbeGeneration) {
                            probingScrapers.value = probingScrapers.value - result.providerId
                            refreshScraperHealth()
                        }
                    },
                )
                if (generation == scraperProbeGeneration) {
                    scraperProbesCompleted = true
                    probingScrapers.value = emptyMap()
                    refreshScraperHealth()
                }
            } finally {
                if (generation == scraperProbeGeneration) {
                    probingScrapers.value = emptyMap()
                }
            }
        }
    }

    fun addM3uSource(name: String, rawUrl: String) {
        val repo = nativeCatalogRepository ?: return
        viewModelScope.launch {
            repo.addM3uSource(name, rawUrl).onSuccess { added ->
                repo.clearResolutionCache()
                statusMessage.value = "Added M3U source: ${added.name}"
                refreshNativeCatalog()
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Unable to add M3U playlist"
            }
        }
    }

    fun addAddonSource(name: String, rawManifestUrl: String) {
        val repo = nativeCatalogRepository ?: return
        viewModelScope.launch {
            statusMessage.value = "Verifying addon manifest…"
            repo.addAddonSource(name, rawManifestUrl).onSuccess { added ->
                repo.clearResolutionCache()
                statusMessage.value = "Added addon: ${added.name}"
                refreshNativeCatalog()
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Unable to add addon"
            }
        }
    }

    fun resolveStreamsForContent(
        content: StreamContent,
        season: Int = 1,
        episode: Int = 1,
    ): Flow<SourceResolutionUpdate> {
        val repo = nativeCatalogRepository ?: return flowOf(SourceResolutionUpdate())
        val preferences = uiState.value.preferences
        return repo.resolveStreams(
            content = content,
            sources = uiState.value.nativeSources,
            season = season,
            episode = episode,
            disabledScraperIds = preferences.disabledScraperIds,
            debridConfig = DebridConfig(
                apiKeys = preferences.debridApiKeys,
                preferredProviderId = preferences.preferredDebridProviderId,
            ),
            enabledPluginIds = preferences.enabledPluginIds,
        ).onEach { refreshScraperHealth() }
    }

    private fun refreshScraperHealth() {
        val snapshot = ProviderHealthTracker.shared.allDiagnostics().associateBy { it.providerId }
        if (scraperHealth.value != snapshot) {
            scraperHealth.value = snapshot
        }
    }

    fun addPluginRepository(rawUrl: String) {
        val manager = pluginManager ?: return
        viewModelScope.launch {
            statusMessage.value = "Fetching plugin repository…"
            manager.addRepository(rawUrl).onSuccess { repo ->
                nativeCatalogRepository?.clearResolutionCache()
                statusMessage.value = "Added plugin repository: ${repo.name}"
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Unable to add plugin repository"
            }
        }
    }

    fun refreshPluginRepository(repoUrl: String) {
        val manager = pluginManager ?: return
        viewModelScope.launch {
            statusMessage.value = "Refreshing plugin repository…"
            manager.refreshRepository(repoUrl).onSuccess { repo ->
                nativeCatalogRepository?.clearResolutionCache()
                statusMessage.value = "Refreshed plugin repository: ${repo.name}"
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Unable to refresh plugin repository"
            }
        }
    }

    fun removePluginRepository(repoUrl: String) {
        val manager = pluginManager ?: return
        viewModelScope.launch {
            val pluginIds = uiState.value.pluginState.plugins
                .filter { it.repositoryUrl == repoUrl }
                .map { it.id }
            manager.removeRepository(repoUrl)
            pluginIds.forEach { pluginId ->
                preferencesRepository.setPluginEnabled(pluginId, false)
            }
            nativeCatalogRepository?.clearResolutionCache()
            statusMessage.value = "Removed plugin repository"
        }
    }

    fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        val manager = pluginManager ?: return
        val name = uiState.value.pluginState.plugins.firstOrNull { it.id == pluginId }?.name ?: pluginId
        viewModelScope.launch {
            if (enabled) {
                val descriptor = uiState.value.pluginState.plugins.firstOrNull { it.id == pluginId }
                if (descriptor?.installed != true) {
                    statusMessage.value = "Installing $name plugin…"
                    val result = manager.installPlugin(pluginId)
                    if (result.isFailure) {
                        statusMessage.value = result.exceptionOrNull()?.message ?: "Unable to install $name"
                        return@launch
                    }
                }
                preferencesRepository.setPluginEnabled(pluginId, true)
                nativeCatalogRepository?.clearResolutionCache()
                statusMessage.value = "$name plugin enabled"
            } else {
                preferencesRepository.setPluginEnabled(pluginId, false)
                nativeCatalogRepository?.clearResolutionCache()
                statusMessage.value = "$name plugin disabled"
            }
        }
    }

    fun setScraperEnabled(providerId: String, enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setScraperEnabled(providerId, enabled)
            nativeCatalogRepository?.clearResolutionCache()
            val name = scraperProviders.firstOrNull { it.id == providerId }?.name ?: providerId
            statusMessage.value = if (enabled) {
                "$name scraper enabled"
            } else {
                "$name scraper disabled"
            }
        }
    }

    fun saveDebridApiKey(providerId: String, rawApiKey: String) {
        val provider = DebridProviders.byId(providerId) ?: return
        val key = rawApiKey.trim()
        viewModelScope.launch {
            if (key.isEmpty()) {
                preferencesRepository.setDebridApiKey(provider.id, "")
                nativeCatalogRepository?.clearResolutionCache()
                statusMessage.value = "${provider.displayName} API key cleared"
                return@launch
            }
            statusMessage.value = "Validating ${provider.displayName} API key…"
            val valid = nativeCatalogRepository?.validateDebridKey(provider.id, key) ?: false
            if (!valid) {
                statusMessage.value = "Invalid ${provider.displayName} API key or service unreachable"
                return@launch
            }
            preferencesRepository.setDebridApiKey(provider.id, key)
            nativeCatalogRepository.clearResolutionCache()
            statusMessage.value = "${provider.displayName} connected — Torrentio debrid ready"
        }
    }

    fun setPreferredDebridProvider(providerId: String) {
        val provider = DebridProviders.byId(providerId) ?: return
        viewModelScope.launch {
            preferencesRepository.setPreferredDebridProvider(provider.id)
            nativeCatalogRepository?.clearResolutionCache()
            statusMessage.value = "${provider.displayName} set as preferred debrid provider"
        }
    }

    suspend fun preparePlaybackQueue(
        rawCandidates: List<ResolvedStreamCandidate>,
        preferred: ResolvedStreamCandidate? = null,
    ): List<ResolvedStreamCandidate> {
        if (rawCandidates.isEmpty()) return emptyList()
        // Prioritize native Media3-compatible streams so unsupported/HTML/blob entries never
        // waste probe slots or trigger "Native Player Could Not Open Stream" before valid ones.
        val compatible = rawCandidates.filter {
            PlaybackCompatibilityChecker.isNativePlaybackCompatible(it.url, it.mimeType)
        }
        val pool = compatible.ifEmpty { rawCandidates }
        if (preferred != null) {
            // Explicit user selection starts directly without blocking on probing other candidates first.
            return listOf(preferred) + pool
                .filterNot { it.url == preferred.url || SourceHealthProbe.isRecentlyFailed(it) }
        }
        // Probe up to 4 top native-capable candidates in parallel (bounded 3-way semaphore, 2s timeout)
        // so dead top links are skipped BEFORE Media3 opens.
        val head = pool.take(AUTO_PLAY_PROBE_COUNT)
        val tail = pool.drop(AUTO_PLAY_PROBE_COUNT)
            .filterNot { SourceHealthProbe.isRecentlyFailed(it) }
        val probedHead = SourceHealthProbe.filterAndOrderPlayable(head)
        return (probedHead + tail).distinctBy { it.url }
    }

    /**
     * Resumes a saved `streamflow://native/...` Continue Watching entry reliably:
     * 1. Verifies the saved `streamUrl` is native-compatible AND still reachable (signed CDN links expire).
     * 2. Always returns a [DirectPlaybackLaunch] carrying real `tmdbId`/`imdbId`/episode metadata so live
     *    background resolution attaches fresh backup servers automatically.
     * 3. If the saved URL expired or lacks compatibility, resolves fresh native sources immediately
     *    and opens the first verified playable stream at the saved `positionMs`.
     * Returns `null` when no native stream is reachable (caller should open Details instead).
     */
    suspend fun resolveResumePlayback(
        progress: PlaybackProgress,
        content: StreamContent,
    ): DirectPlaybackLaunch? {
        val season = content.seasonNumber
        val episode = content.episodeNumber
        val savedUrl = progress.streamUrl?.trim()?.takeIf { it.isNotBlank() }
        val ua = BrowserPolicy.userAgentFor(uiState.value.preferences.userAgentMode)

        if (savedUrl != null &&
            PlaybackCompatibilityChecker.isNativePlaybackCompatible(savedUrl) &&
            SourceHealthProbe.isUrlReachable(savedUrl)
        ) {
            return DirectPlaybackLaunch(
                content = content,
                stream = DetectedMediaStream(
                    url = savedUrl,
                    refererUrl = null,
                    originUrl = null,
                    cookieHeader = null,
                    userAgent = ua,
                ),
                resumePositionMs = progress.positionMs,
                mediaKey = progress.mediaKey,
                displayTitle = progress.title,
                seasonNumber = season,
                episodeNumber = episode,
            )
        }

        // Saved URL expired/dead/incompatible -> fetch fresh native-capable streams right now.
        if (content.tmdbId == null && content.imdbId.isNullOrBlank()) {
            return null
        }
        val freshCandidates = mutableListOf<ResolvedStreamCandidate>()
        kotlinx.coroutines.withTimeoutOrNull(6_500L) {
            try {
                resolveStreamsForContent(
                    content = content,
                    season = season ?: 1,
                    episode = episode ?: 1,
                ).collect { update ->
                    val nativeOnly = update.candidates.filter {
                        PlaybackCompatibilityChecker.isNativePlaybackCompatible(it.url, it.mimeType)
                    }
                    if (nativeOnly.isNotEmpty()) {
                        freshCandidates.clear()
                        freshCandidates.addAll(nativeOnly)
                        val hasStrong = nativeOnly.any {
                            it.hasMultiAudio || it.qualityLabel in setOf("4K", "1440P", "1080P")
                        }
                        if (!update.isSearching || (hasStrong && nativeOnly.size >= 2)) {
                            throw ResumeCandidatesReadyException()
                        }
                    } else if (!update.isSearching) {
                        throw ResumeCandidatesReadyException()
                    }
                }
            } catch (_: ResumeCandidatesReadyException) {
                // Early exit once usable native candidates arrived or resolution finished.
            }
        }
        if (freshCandidates.isEmpty()) return null
        val (res, orderedQueue) = resolveQueuePlayback(
            content = content,
            rawCandidates = freshCandidates,
            preferred = null,
            season = season,
            episode = episode,
        )
        return when (res) {
            is PlaybackResult.NativeStream -> DirectPlaybackLaunch(
                content = content,
                stream = res.stream,
                candidates = orderedQueue,
                initialCandidateIndex = 0,
                resumePositionMs = progress.positionMs,
                mediaKey = progress.mediaKey,
                displayTitle = progress.title,
                seasonNumber = season,
                episodeNumber = episode,
            )
            else -> null
        }
    }

    /**
     * Resolves the next episode (`S{season}E{episode + 1}`) for in-player Next Episode playback.
     * Checks TMDB episode metadata when available so season finales return `null` cleanly.
     */
    suspend fun resolveNextEpisodePlayback(
        launch: DirectPlaybackLaunch,
    ): DirectPlaybackLaunch? {
        val content = launch.content
        val season = launch.seasonNumber ?: return null
        val currentEp = launch.episodeNumber ?: return null
        val nextEp = currentEp + 1
        val tmdbId = content.tmdbId?.takeIf { it > 0 }
        if (tmdbId != null) {
            val seasonEpisodes = runCatching { fetchSeasonEpisodes(tmdbId, season) }.getOrNull().orEmpty()
            if (seasonEpisodes.isNotEmpty() && seasonEpisodes.none { it.episodeNumber == nextEp }) {
                return null
            }
        }
        val nextTitle = "${content.title} • S${season}E${nextEp}"
        val nextKey = content.canonicalProgressKey(season, nextEp)
        val freshCandidates = mutableListOf<ResolvedStreamCandidate>()
        kotlinx.coroutines.withTimeoutOrNull(6_500L) {
            try {
                resolveStreamsForContent(
                    content = content,
                    season = season,
                    episode = nextEp,
                ).collect { update ->
                    val nativeOnly = update.candidates.filter {
                        PlaybackCompatibilityChecker.isNativePlaybackCompatible(it.url, it.mimeType)
                    }
                    if (nativeOnly.isNotEmpty()) {
                        freshCandidates.clear()
                        freshCandidates.addAll(nativeOnly)
                        val hasStrong = nativeOnly.any {
                            it.hasMultiAudio || it.qualityLabel in setOf("4K", "1440P", "1080P")
                        }
                        if (!update.isSearching || (hasStrong && nativeOnly.size >= 2)) {
                            throw ResumeCandidatesReadyException()
                        }
                    } else if (!update.isSearching) {
                        throw ResumeCandidatesReadyException()
                    }
                }
            } catch (_: ResumeCandidatesReadyException) {
                // Early exit once usable native candidates arrived or resolution finished.
            }
        }
        if (freshCandidates.isEmpty()) return null
        val (res, orderedQueue) = resolveQueuePlayback(
            content = content,
            rawCandidates = freshCandidates,
            preferred = null,
            season = season,
            episode = nextEp,
        )
        return when (res) {
            is PlaybackResult.NativeStream -> DirectPlaybackLaunch(
                content = content.copy(seasonNumber = season, episodeNumber = nextEp),
                stream = res.stream,
                candidates = orderedQueue,
                initialCandidateIndex = 0,
                resumePositionMs = 0L,
                mediaKey = nextKey,
                displayTitle = nextTitle,
                seasonNumber = season,
                episodeNumber = nextEp,
            )
            else -> null
        }
    }

    suspend fun resolveQueuePlayback(
        content: StreamContent,
        rawCandidates: List<ResolvedStreamCandidate>,
        preferred: ResolvedStreamCandidate? = null,
        season: Int? = content.seasonNumber,
        episode: Int? = content.episodeNumber,
    ): Pair<PlaybackResult, List<ResolvedStreamCandidate>> {
        val ordered = preparePlaybackQueue(rawCandidates, preferred)
        for (candidate in ordered) {
            val result = resolveCandidatePlayback(content, candidate, season, episode)
            if (result !is PlaybackResult.Unavailable) {
                val reordered = listOf(candidate) + ordered.filterNot { it.url == candidate.url }
                return result to reordered
            }
        }
        // Only evict cached resolution after every candidate in the queue fails.
        nativeCatalogRepository?.evictResolutionCacheFor(content, season ?: 1, episode ?: 1)
        val fallback = resolveDirectPlayback(content, season, episode)
        return fallback to ordered
    }

    /**
     * Keeps resolving slower providers in the background after playback starts,
     * merging any newly discovered or higher-ranked streams into [livePlaybackCandidates]
     * without interrupting the active stream.
     */
    fun startLiveSourceResolution(
        content: StreamContent,
        season: Int?,
        episode: Int?,
        initialCandidates: List<ResolvedStreamCandidate>,
        activeUrl: String,
    ) {
        liveSourceJob?.cancel()
        _livePlaybackCandidates.value = initialCandidates
        _liveBetterSourceNotice.value = null
        val initialTopScore = initialCandidates
            .filter { it.url == activeUrl }
            .maxOfOrNull { it.priorityScore }
            ?: initialCandidates.firstOrNull()?.priorityScore
            ?: Int.MIN_VALUE

        liveSourceJob = viewModelScope.launch {
            _isResolvingMoreSources.value = true
            try {
                resolveStreamsForContent(
                    content = content,
                    season = season ?: 1,
                    episode = episode ?: 1,
                ).collect { update ->
                    // Background updates arrive while the player is rendering; merge/rank off the main thread.
                    val (merged, bestNew) = withContext(Dispatchers.Default) {
                        val mergedByUrl = LinkedHashMap<String, ResolvedStreamCandidate>()
                        _livePlaybackCandidates.value.forEach { mergedByUrl[it.url] = it }
                        update.candidates
                            .filter { PlaybackCompatibilityChecker.isNativePlaybackCompatible(it.url, it.mimeType) }
                            .forEach { cand ->
                                val prev = mergedByUrl[cand.url]
                                if (prev == null || cand.priorityScore > prev.priorityScore) {
                                    mergedByUrl[cand.url] = cand
                                }
                            }
                        val activeCand = mergedByUrl[activeUrl]
                        val rest = mergedByUrl.values
                            .filterNot { it.url == activeUrl }
                            .sortedByDescending { it.priorityScore }
                        val ordered = buildList {
                            if (activeCand != null) add(activeCand)
                            addAll(rest)
                        }
                        ordered to rest.firstOrNull()
                    }
                    _livePlaybackCandidates.value = merged
                    _isResolvingMoreSources.value = update.isSearching

                    if (bestNew != null && bestNew.priorityScore > initialTopScore + 15) {
                        val badge = buildString {
                            bestNew.qualityLabel?.let { append("$it ") }
                            if (bestNew.hasMultiAudio) append("Multi-Audio ")
                        }.trim().ifEmpty { bestNew.sourceName }
                        _liveBetterSourceNotice.value = "Better source found: $badge (Quality → Sources)"
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal background update; current playback keeps running smoothly.
            } finally {
                _isResolvingMoreSources.value = false
            }
        }
    }

    fun stopLiveSourceResolution() {
        liveSourceJob?.cancel()
        liveSourceJob = null
        _isResolvingMoreSources.value = false
        _liveBetterSourceNotice.value = null
        _livePlaybackCandidates.value = emptyList()
    }

    suspend fun resolveCandidatePlayback(
        content: StreamContent,
        candidate: ResolvedStreamCandidate,
        season: Int? = content.seasonNumber,
        episode: Int? = content.episodeNumber,
    ): PlaybackResult {
        val mediaKey = content.canonicalProgressKey(season, episode)
        val resumeMs = getSavedResumePositionMs(mediaKey).takeIf { it > 0L }
            ?: getSavedResumePositionMs(candidate.url)
        return playbackManager.resolve(
            PlaybackRequest(
                title = content.title,
                contentType = content.contentType,
                directStreamUrl = candidate.url,
                directStreamMimeType = candidate.mimeType,
                refererUrl = candidate.refererUrl,
                originUrl = candidate.originUrl,
                cookieHeader = candidate.cookieHeader,
                userAgent = candidate.userAgent,
                extraHeaders = candidate.extraHeaders,
                subtitleTracks = candidate.subtitleTracks,
                preferredUserAgent = uiState.value.preferences.userAgentMode,
                resumePositionMs = resumeMs,
            ),
        )
    }

    suspend fun probeAddonSource(source: NativeSourceInfo): AddonProbeResult? {
        val repo = nativeCatalogRepository ?: return null
        return repo.probeAddon(source)
    }

    fun deleteNativeSource(source: NativeSourceInfo) {
        val repo = nativeCatalogRepository ?: return
        viewModelScope.launch {
            repo.deleteNativeSource(source.id)
            repo.clearResolutionCache()
            statusMessage.value = "Removed source: ${source.name}"
            refreshNativeCatalog()
        }
    }

    fun addWebsite(
        name: String,
        rawUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
        preferredUserAgent: UserAgentMode? = null,
        renderMode: WebsiteRenderMode = WebsiteRenderMode.LITE_WEB,
    ) {
        viewModelScope.launch {
            websiteRepository.addWebsite(
                name = name,
                rawUrl = rawUrl,
                category = category,
                isFavorite = isFavorite,
                preferredUserAgent = preferredUserAgent,
                renderMode = renderMode,
            ).onSuccess { added ->
                statusMessage.value = "Added ${added.name}"
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Unable to add website"
            }
        }
    }

    fun updateWebsite(
        id: String,
        name: String,
        rawUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
        preferredUserAgent: UserAgentMode? = null,
        renderMode: WebsiteRenderMode = WebsiteRenderMode.LITE_WEB,
    ) {
        viewModelScope.launch {
            websiteRepository.updateWebsite(
                id = id,
                name = name,
                rawUrl = rawUrl,
                category = category,
                isFavorite = isFavorite,
                preferredUserAgent = preferredUserAgent,
                renderMode = renderMode,
            ).onSuccess { updated ->
                statusMessage.value = "Updated ${updated.name}"
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Unable to update website"
            }
        }
    }

    fun deleteWebsite(website: WebsiteItem) {
        viewModelScope.launch {
            websiteRepository.deleteWebsite(website.id)
            statusMessage.value = "Removed ${website.name}"
        }
    }

    fun toggleFavorite(website: WebsiteItem) {
        viewModelScope.launch {
            val nextFav = !website.isFavorite
            websiteRepository.setFavorite(website.id, nextFav)
            statusMessage.value = if (nextFav) {
                "Added ${website.name} to Favorites"
            } else {
                "Removed ${website.name} from Favorites"
            }
        }
    }

    fun recordVisit(website: WebsiteItem) {
        viewModelScope.launch {
            websiteRepository.recordVisit(
                websiteId = website.id,
                title = website.name,
                url = website.url,
            )
        }
    }

    fun recordPageVisit(websiteId: String?, title: String, url: String) {
        viewModelScope.launch {
            websiteRepository.recordVisit(
                websiteId = websiteId,
                title = title,
                url = url,
            )
        }
    }

    private fun syncWatchNextRow() {
        viewModelScope.launch {
            val entries = runCatching { websiteRepository.observeContinueWatching().first() }.getOrNull()
            if (entries != null) runCatching { watchNextSync(entries) }
        }
    }

    fun savePlaybackProgress(
        websiteId: String?,
        title: String,
        pageUrl: String,
        streamUrl: String?,
        positionMs: Long,
        durationMs: Long,
    ) {
        viewModelScope.launch {
            websiteRepository.savePlaybackProgress(
                websiteId = websiteId,
                title = title,
                pageUrl = pageUrl,
                streamUrl = streamUrl,
                positionMs = positionMs,
                durationMs = durationMs,
            )
            syncWatchNextRow()
        }
    }

    /**
     * Saves native player progress. When a series episode finishes (>=94%), removes the finished
     * episode and queues the next episode as an "Up Next" Continue Watching card.
     */
    fun saveNativePlaybackProgress(
        launch: com.streamflow.app.playback.DirectPlaybackLaunch,
        positionMs: Long,
        durationMs: Long,
    ) {
        viewModelScope.launch {
            val content = launch.content
            val season = launch.seasonNumber
            val episode = launch.episodeNumber
            val completed = durationMs > 0L &&
                positionMs.toFloat() / durationMs.toFloat() >= PlaybackProgress.COMPLETED_THRESHOLD
            val isSeriesEpisode = (content.contentType == ContentType.SERIES ||
                content.contentType == ContentType.EPISODE) &&
                season != null && episode != null
            if (completed && isSeriesEpisode) {
                val nextEpisode = episode + 1
                val nextKey = content.copy(
                    seasonNumber = season,
                    episodeNumber = nextEpisode,
                ).canonicalProgressKey(season = season, episode = nextEpisode)
                websiteRepository.saveNextEpisodeProgress(
                    previousMediaKey = launch.mediaKey,
                    nextMediaKey = nextKey,
                    title = content.title,
                    tmdbId = content.tmdbId?.takeIf { it > 0 },
                    seasonNumber = season,
                    episodeNumber = nextEpisode,
                )
            } else {
                websiteRepository.savePlaybackProgress(
                    websiteId = null,
                    title = launch.displayTitle,
                    pageUrl = launch.mediaKey,
                    streamUrl = launch.stream.url,
                    positionMs = positionMs,
                    durationMs = durationMs,
                )
            }
            runCatching {
                traktManager?.scrobble(
                    content = content,
                    seasonNumber = season,
                    episodeNumber = episode,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    completed = completed,
                )
            }
            syncWatchNextRow()
        }
    }

    suspend fun getSavedResumePositionMs(pageUrl: String): Long {
        return websiteRepository.getPlaybackProgress(pageUrl)?.positionMs ?: 0L
    }

    fun removeContinueWatching(item: PlaybackProgress) {
        viewModelScope.launch {
            websiteRepository.removePlaybackProgress(item.mediaKey)
            statusMessage.value = "Removed ${item.title} from Continue Watching"
            syncWatchNextRow()
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            websiteRepository.clearHistory()
            statusMessage.value = "Browsing history cleared"
            syncWatchNextRow()
        }
    }

    fun toggleUserAgentMode() {
        viewModelScope.launch {
            val next = when (uiState.value.preferences.userAgentMode) {
                UserAgentMode.DESKTOP -> UserAgentMode.MOBILE
                UserAgentMode.MOBILE -> UserAgentMode.DESKTOP
            }
            preferencesRepository.setUserAgentMode(next)
            statusMessage.value = "User-Agent set to ${next.label}"
        }
    }

    fun toggleBlockPopups() {
        viewModelScope.launch {
            val next = !uiState.value.preferences.blockPopups
            preferencesRepository.setBlockPopups(next)
            statusMessage.value = if (next) {
                "Pop-up & redirect blocking enabled"
            } else {
                "Pop-up blocking disabled"
            }
        }
    }

    fun toggleClearCacheOnExit() {
        viewModelScope.launch {
            val next = !uiState.value.preferences.clearCacheOnExit
            preferencesRepository.setClearCacheOnExit(next)
            statusMessage.value = if (next) {
                "Clear cache on exit enabled"
            } else {
                "Clear cache on exit disabled"
            }
        }
    }

    fun toggleTvPerformanceMode() {
        viewModelScope.launch {
            val next = !uiState.value.preferences.tvPerformanceMode
            preferencesRepository.setTvPerformanceMode(next)
            statusMessage.value = if (next) {
                "TV Performance Mode enabled (reduces GPU blur/animation load)"
            } else {
                "TV Performance Mode disabled"
            }
        }
    }

    fun toggleLowRenderMode() {
        viewModelScope.launch {
            val next = !uiState.value.preferences.lowRenderMode
            preferencesRepository.setLowRenderMode(next)
            statusMessage.value = if (next) {
                "Low Render Mode enabled (blocks third-party image bloat, lighter pages)"
            } else {
                "Low Render Mode disabled"
            }
        }
    }

    fun toggleScreenTransitions() {
        viewModelScope.launch {
            val next = !uiState.value.preferences.screenTransitions
            preferencesRepository.setScreenTransitions(next)
            statusMessage.value = if (next) {
                "Screen transitions enabled (smooth 60 fps fades)"
            } else {
                "Screen transitions disabled (instant switching)"
            }
        }
    }

    /**
     * One-tap Performance & Quality preset cycling cleanly across:
     * Smoothness (Low-RAM TV) -> Balanced -> Max Quality.
     */
    fun cyclePerformanceProfile() {
        viewModelScope.launch {
            val prefs = uiState.value.preferences
            val isSmoothness = prefs.tvPerformanceMode && prefs.lowRenderMode &&
                prefs.clearCacheOnExit && prefs.defaultVideoQuality == DefaultVideoQuality.Q_720P
            val isQuality = !prefs.tvPerformanceMode && !prefs.lowRenderMode &&
                prefs.screenTransitions && prefs.defaultVideoQuality == DefaultVideoQuality.AUTO
            when {
                isSmoothness -> {
                    preferencesRepository.setTvPerformanceMode(true)
                    preferencesRepository.setLowRenderMode(false)
                    preferencesRepository.setScreenTransitions(true)
                    preferencesRepository.setClearCacheOnExit(false)
                    preferencesRepository.setDefaultVideoQuality(DefaultVideoQuality.AUTO)
                    statusMessage.value = "Profile: Balanced (smooth UI & Auto quality)"
                }
                isQuality -> {
                    preferencesRepository.setTvPerformanceMode(true)
                    preferencesRepository.setLowRenderMode(true)
                    preferencesRepository.setScreenTransitions(true)
                    preferencesRepository.setClearCacheOnExit(true)
                    preferencesRepository.setDefaultVideoQuality(DefaultVideoQuality.Q_720P)
                    statusMessage.value = "Profile: Smoothness (Low-RAM TV, 720p cap)"
                }
                else -> {
                    preferencesRepository.setTvPerformanceMode(false)
                    preferencesRepository.setLowRenderMode(false)
                    preferencesRepository.setScreenTransitions(true)
                    preferencesRepository.setClearCacheOnExit(false)
                    preferencesRepository.setDefaultVideoQuality(DefaultVideoQuality.AUTO)
                    statusMessage.value = "Profile: Max Quality (full effects & Auto quality)"
                }
            }
        }
    }

    fun markSidebarHintShown() {
        if (uiState.value.preferences.sidebarHintShown) return
        viewModelScope.launch {
            preferencesRepository.setSidebarHintShown(true)
        }
    }

    fun showStatusMessage(message: String) {
        statusMessage.value = message
    }

    /** Starts Trakt device-code authorization using the user's own Trakt API application. */
    fun connectTrakt(clientId: String, clientSecret: String) {
        val manager = traktManager
        if (manager == null) {
            statusMessage.value = "Trakt is unavailable."
            return
        }
        traktPollJob?.cancel()
        traktPollJob = viewModelScope.launch {
            traktState.value = TraktUiState(isPolling = true)
            statusMessage.value = "Requesting Trakt activation code…"
            val deviceCode = manager.requestDeviceCode(clientId, clientSecret).getOrElse { error ->
                val message = error.message ?: "Unable to reach Trakt"
                traktState.value = TraktUiState(error = message)
                statusMessage.value = message
                return@launch
            }
            traktState.value = TraktUiState(deviceCode = deviceCode, isPolling = true)
            val deadline = System.currentTimeMillis() + deviceCode.expiresInSeconds * 1000L
            var intervalMs = deviceCode.intervalSeconds * 1000L
            while (isActive && System.currentTimeMillis() < deadline) {
                delay(intervalMs)
                when (val poll = manager.pollForToken(deviceCode.deviceCode)) {
                    is TraktPollResult.Success -> {
                        val username = manager.completeAuthorization(poll.token)
                        traktState.value = TraktUiState()
                        statusMessage.value = if (username != null) {
                            "Trakt connected as $username"
                        } else {
                            "Trakt connected"
                        }
                        return@launch
                    }
                    TraktPollResult.Pending -> Unit
                    TraktPollResult.SlowDown -> intervalMs += 5_000L
                    is TraktPollResult.Failure -> {
                        traktState.value = TraktUiState(error = poll.message)
                        statusMessage.value = poll.message
                        return@launch
                    }
                }
            }
            traktState.value = TraktUiState(error = "Trakt authorization timed out")
        }
    }

    fun cancelTraktConnect() {
        traktPollJob?.cancel()
        traktPollJob = null
        traktState.value = TraktUiState()
    }

    fun disconnectTrakt() {
        traktPollJob?.cancel()
        traktPollJob = null
        traktState.value = TraktUiState()
        viewModelScope.launch {
            traktManager?.disconnect()
            statusMessage.value = "Trakt disconnected"
        }
    }

    /** Exports user data (no API keys or secrets) as versioned JSON. */
    suspend fun exportBackupJson(): Result<String> {
        val repo = backupRepository ?: return Result.failure(IllegalStateException("Backup is unavailable."))
        return try {
            withContext(Dispatchers.IO) { Result.success(repo.exportBackup()) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun importBackupJson(raw: String) {
        viewModelScope.launch {
            val repo = backupRepository
            if (repo == null) {
                statusMessage.value = "Backup is unavailable."
                return@launch
            }
            val result = try {
                withContext(Dispatchers.IO) { repo.importBackup(raw) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            result.onSuccess { summary ->
                val skippedPart = if (summary.skipped > 0) ", ${summary.skipped} skipped" else ""
                statusMessage.value =
                    "Backup restored: ${summary.websites} sites, ${summary.watchlist} watchlist, " +
                    "${summary.nativeSources} sources, ${summary.playbackProgress} progress$skippedPart"
                refreshNativeCatalog()
                syncWatchNextRow()
            }.onFailure { error ->
                statusMessage.value = "Backup restore failed: ${error.message ?: "Invalid backup file"}"
            }
        }
    }

    /** Remembers the last audio/subtitle track choice for a series across episodes. */
    fun setSeriesTrackPreference(
        seriesKey: String?,
        audioLabel: String? = null,
        subtitleLabel: String? = null,
    ) {
        val key = seriesKey?.trim()?.takeIf { it.isNotEmpty() } ?: return
        viewModelScope.launch {
            preferencesRepository.setSeriesTrackPreference(key, audioLabel, subtitleLabel)
        }
    }

    fun toggleThemeMode() {
        viewModelScope.launch {
            val entries = AppThemeMode.entries
            val next = entries[(entries.indexOf(uiState.value.preferences.themeMode) + 1) % entries.size]
            preferencesRepository.setThemeMode(next)
            statusMessage.value = "Background: ${next.label}"
        }
    }

    fun cycleDefaultVideoQuality() {
        viewModelScope.launch {
            val entries = DefaultVideoQuality.entries
            val next = entries[(entries.indexOf(uiState.value.preferences.defaultVideoQuality) + 1) % entries.size]
            preferencesRepository.setDefaultVideoQuality(next)
            statusMessage.value = "Default Quality: ${next.label}"
        }
    }

    fun cyclePreferredAudioLanguage() {
        viewModelScope.launch {
            val entries = PreferredAudioLanguage.entries
            val next = entries[(entries.indexOf(uiState.value.preferences.preferredAudioLanguage) + 1) % entries.size]
            preferencesRepository.setPreferredAudioLanguage(next)
            statusMessage.value = "Preferred Audio: ${next.label}"
        }
    }

    fun cyclePreferredSubtitleLanguage() {
        viewModelScope.launch {
            val entries = PreferredSubtitleLanguage.entries
            val next = entries[(entries.indexOf(uiState.value.preferences.preferredSubtitleLanguage) + 1) % entries.size]
            preferencesRepository.setPreferredSubtitleLanguage(next)
            statusMessage.value = "Preferred Subtitles: ${next.label}"
        }
    }

    fun cycleSubtitleTextScale() {
        viewModelScope.launch {
            val entries = SubtitleTextScale.entries
            val next = entries[(entries.indexOf(uiState.value.preferences.subtitleTextScale) + 1) % entries.size]
            preferencesRepository.setSubtitleTextScale(next)
            statusMessage.value = "Subtitle Size: ${next.label}"
        }
    }

    fun cycleSubtitleStylePreset() {
        viewModelScope.launch {
            val entries = SubtitleStylePreset.entries
            val next = entries[(entries.indexOf(uiState.value.preferences.subtitleStylePreset) + 1) % entries.size]
            preferencesRepository.setSubtitleStylePreset(next)
            statusMessage.value = "Subtitle Style: ${next.label}"
        }
    }

    fun toggleAutoLaunchNativePlayer() {
        viewModelScope.launch {
            val next = !uiState.value.preferences.autoLaunchNativePlayer
            preferencesRepository.setAutoLaunchNativePlayer(next)
            statusMessage.value = if (next) {
                "Auto-Open Native ExoPlayer enabled"
            } else {
                "Auto-Open Native ExoPlayer disabled"
            }
        }
    }

    suspend fun resolveDirectPlayback(
        content: StreamContent,
        season: Int? = content.seasonNumber,
        episode: Int? = content.episodeNumber,
    ): PlaybackResult {
        val url = content.streamUrl
        val mediaKey = content.canonicalProgressKey(season, episode)
        val resumeMs = getSavedResumePositionMs(mediaKey).takeIf { it > 0L }
            ?: if (!url.isNullOrBlank()) getSavedResumePositionMs(url) else 0L
        return playbackManager.resolve(
            PlaybackRequest(
                title = content.title,
                contentType = content.contentType,
                directStreamUrl = url,
                preferredUserAgent = uiState.value.preferences.userAgentMode,
                resumePositionMs = resumeMs,
            ),
        )
    }

    suspend fun resolveEmbedPlayback(
        content: StreamContent,
        provider: EmbedProvider,
        season: Int,
        episode: Int,
    ): PlaybackResult {
        return playbackManager.resolve(
            PlaybackRequest(
                title = content.title,
                contentType = content.contentType,
                embedProvider = provider,
                tmdbId = content.tmdbId,
                imdbId = content.imdbId,
                season = season,
                episode = episode,
                preferredUserAgent = uiState.value.preferences.userAgentMode,
                renderMode = provider.renderMode,
            ),
        )
    }

    /**
     * Called from launch / foreground resume / reconnect. Throttled, retries failed checks,
     * and automatically opens the update popup when a newer release is found.
     */
    fun checkForAppUpdateAutomatically() {
        if (isCheckingUpdate.value) return
        val now = System.currentTimeMillis()
        val known = availableUpdate.value
        if (known != null && dismissedUpdateDialogVersion != known.latestVersion && !showUpdateDialog.value) {
            showUpdateDialog.value = true
        }
        val interval = if (lastAutoUpdateSucceeded) AUTO_UPDATE_CHECK_INTERVAL_MS else AUTO_UPDATE_RETRY_MS
        if (lastAutoUpdateAttemptAtMs > 0L && now - lastAutoUpdateAttemptAtMs < interval) return
        if (!isOnlineFlow.value) return
        performUpdateCheck(silent = true, automatic = true)
    }

    fun checkForAppUpdate(silent: Boolean = false) {
        if (!silent) {
            // If an update was already detected earlier, re-open the dialog immediately without waiting.
            if (availableUpdate.value != null) {
                dismissedUpdateDialogVersion = null
                showUpdateDialog.value = true
                return
            }
        }
        if (!silent && !isOnlineFlow.value) {
            statusMessage.value = "You're offline — connect to check for updates."
            return
        }
        performUpdateCheck(silent = silent, automatic = false)
    }

    /** Re-opens the update popup when the user taps the "update available" notification. */
    fun openUpdateDialogFromNotification() {
        val known = availableUpdate.value
        if (known != null) {
            dismissedUpdateDialogVersion = null
            showUpdateDialog.value = true
        } else {
            performUpdateCheck(silent = true, automatic = false)
        }
    }

    private fun performUpdateCheck(silent: Boolean, automatic: Boolean) {
        if (isCheckingUpdate.value) return
        isCheckingUpdate.value = true
        lastAutoUpdateAttemptAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            try {
                when (val result = AppUpdateChecker.checkLatestRelease()) {
                    is AppUpdateResult.UpdateAvailable -> {
                        val isNewVersion = availableUpdate.value?.latestVersion != result.latestVersion
                        lastAutoUpdateSucceeded = true
                        lastAutoUpdateCheckAtMs = System.currentTimeMillis()
                        if (isNewVersion) {
                            updateDownloadJob?.cancel()
                            updateDownloadJob = null
                            updateDownload.value = AppUpdateDownloadState.Idle
                            dismissedUpdateDialogVersion = null
                        }
                        availableUpdate.value = result
                        if (!automatic || isNewVersion || dismissedUpdateDialogVersion != result.latestVersion) {
                            showUpdateDialog.value = true
                        }
                    }
                    is AppUpdateResult.UpToDate -> {
                        lastAutoUpdateSucceeded = true
                        lastAutoUpdateCheckAtMs = System.currentTimeMillis()
                        updateDownloadJob?.cancel()
                        updateDownloadJob = null
                        updateDownload.value = AppUpdateDownloadState.Idle
                        dismissedUpdateDialogVersion = null
                        availableUpdate.value = null
                        showUpdateDialog.value = false
                        if (!silent) {
                            statusMessage.value = "You're up to date (v${result.currentVersion})"
                        }
                    }
                    is AppUpdateResult.NoReleasesFound -> {
                        lastAutoUpdateSucceeded = true
                        lastAutoUpdateCheckAtMs = System.currentTimeMillis()
                        if (!silent) {
                            statusMessage.value = "No published updates yet (current: v${result.currentVersion})"
                        }
                    }
                    is AppUpdateResult.Error -> {
                        // Allow a quick retry on the next foreground/reconnect instead of waiting the full interval.
                        lastAutoUpdateSucceeded = false
                        if (!silent) {
                            statusMessage.value = result.message
                        }
                    }
                }
            } finally {
                isCheckingUpdate.value = false
            }
        }
    }

    /** Hides the update popup. Any active download keeps running in the background. */
    fun dismissUpdateDialog() {
        // Keep availableUpdate set so the Settings badge dot stays visible until the user updates.
        dismissedUpdateDialogVersion = availableUpdate.value?.latestVersion
        showUpdateDialog.value = false
    }

    /** Downloads the available update APK in app scope so hiding the popup does not cancel it. */
    fun startUpdateDownload() {
        val update = availableUpdate.value ?: return
        val target = update.apkDownloadUrl ?: return
        val context = appContext ?: return
        if (updateDownloadJob?.isActive == true) return
        dismissedUpdateDialogVersion = null
        updateDownloadJob = viewModelScope.launch {
            updateDownload.value = AppUpdateDownloadState.Downloading(0L, -1L)
            AppUpdateInstaller.downloadApk(
                context = context.applicationContext,
                apkUrl = target,
                expectedSha256Url = update.apkSha256Url,
            ).collect { state ->
                updateDownload.value = state
                if (state is AppUpdateDownloadState.ReadyToInstall) {
                    // If the user hid the popup while downloading, bring it back to ask Install or Later.
                    if (!showUpdateDialog.value) showUpdateDialog.value = true
                    AppUpdateNotifier.notifyUpdateReady(context.applicationContext, update.latestVersion)
                }
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        updateDownload.value = AppUpdateDownloadState.Idle
    }

    /** Launches the package installer for a verified download; false means permission screen was shown. */
    fun installReadyUpdate(): Boolean {
        val state = updateDownload.value as? AppUpdateDownloadState.ReadyToInstall ?: return false
        val context = appContext ?: return false
        return AppUpdateInstaller.launchInstaller(context.applicationContext, state.apkFile)
    }

    private companion object {
        const val AUTO_UPDATE_CHECK_INTERVAL_MS = 30 * 60_000L
        const val AUTO_UPDATE_RETRY_MS = 45_000L
        private const val AUTO_PLAY_PROBE_COUNT = 4
    }

    fun postStatusMessage(message: String) {
        statusMessage.value = message
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    class Factory(private val appContainer: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return StreamFlowViewModel(
                websiteRepository = appContainer.websiteRepository,
                preferencesRepository = appContainer.preferencesRepository,
                nativeCatalogRepository = appContainer.nativeCatalogRepository,
                playbackManager = appContainer.playbackManager,
                pluginManager = appContainer.pluginManager,
                isOnlineFlow = appContainer.networkConnectivityObserver.isOnline,
                backupRepository = appContainer.backupRepository,
                watchNextSync = { entries ->
                    com.streamflow.app.playback.WatchNextPublisher.sync(
                        context = appContainer.appContext,
                        entries = com.streamflow.app.playback.WatchNextPublisher.fromProgress(entries),
                    )
                },
                traktManager = appContainer.traktManager,
                appContext = appContainer.appContext,
            ) as T
        }
    }
}
