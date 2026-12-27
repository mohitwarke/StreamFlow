package com.streamflow.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.streamflow.app.core.common.AppContainer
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
import com.streamflow.app.data.repository.NativeCatalogRepository
import com.streamflow.app.data.repository.NativeSourceInfo
import com.streamflow.app.data.repository.PreferencesRepository
import com.streamflow.app.data.repository.WebsiteRepository
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.embeds.EmbedProvider
import com.streamflow.app.integrations.providers.TmdbContentDetails
import com.streamflow.app.integrations.providers.TmdbEpisodeDetails
import com.streamflow.app.playback.PlaybackManager
import com.streamflow.app.playback.PlaybackRequest
import com.streamflow.app.playback.PlaybackResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class StreamFlowUiState(
    val websites: List<WebsiteItem> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val continueWatching: List<PlaybackProgress> = emptyList(),
    val watchlist: List<StreamContent> = emptyList(),
    val nativeSources: List<NativeSourceInfo> = emptyList(),
    val nativeCatalog: List<StreamContent> = emptyList(),
    val isLoadingCatalog: Boolean = false,
    val catalogError: String? = null,
    val preferences: BrowserPreferences = BrowserPreferences(),
    val statusMessage: String? = null,
) {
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
) : ViewModel() {

    private val statusMessage = MutableStateFlow<String?>(null)
    private val nativeCatalogItems = MutableStateFlow<List<StreamContent>>(emptyList())
    private val isLoadingCatalog = MutableStateFlow(false)
    private val catalogError = MutableStateFlow<String?>(null)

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
            nativeCatalog = nativeSnap.catalog,
            isLoadingCatalog = nativeSnap.isLoading,
            catalogError = nativeSnap.error,
            preferences = preferences,
            statusMessage = null,
        )
    }.combine(statusMessage) { state, message ->
        state.copy(statusMessage = message)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = StreamFlowUiState(),
    )

    init {
        viewModelScope.launch {
            websiteRepository.ensurePreloadedWebsites()
        }
        refreshNativeCatalog()
    }

    fun refreshNativeCatalog() {
        val repo = nativeCatalogRepository ?: return
        viewModelScope.launch {
            isLoadingCatalog.value = true
            catalogError.value = null
            try {
                val sources = repo.observeNativeSources().first()
                val tmdbKey = preferencesRepository.observePreferences().first().tmdbApiKey
                val result = repo.loadCatalog(sources, tmdbKey)
                nativeCatalogItems.value = result.items
                catalogError.value = result.errorMessage
            } finally {
                isLoadingCatalog.value = false
            }
        }
    }

    suspend fun searchTmdbOnline(query: String): List<StreamContent> {
        val repo = nativeCatalogRepository ?: return emptyList()
        val key = uiState.value.preferences.tmdbApiKey
        return repo.searchTmdb(query, key)
    }

    suspend fun fetchTrailerUrl(content: StreamContent): String? {
        val repo = nativeCatalogRepository ?: return null
        val tmdbId = content.tmdbId ?: return null
        val key = uiState.value.preferences.tmdbApiKey
        return repo.fetchTrailerUrl(key, tmdbId, content.contentType)
    }

    suspend fun fetchContentDetails(content: StreamContent): TmdbContentDetails? {
        val repo = nativeCatalogRepository ?: return null
        val key = uiState.value.preferences.tmdbApiKey
        return repo.fetchContentDetails(key, content)
    }

    suspend fun fetchSeasonEpisodes(tmdbId: Int, seasonNumber: Int): List<TmdbEpisodeDetails> {
        val repo = nativeCatalogRepository ?: return emptyList()
        val key = uiState.value.preferences.tmdbApiKey
        return repo.fetchSeasonEpisodes(key, tmdbId, seasonNumber)
    }

    fun saveTmdbApiKey(apiKey: String) {
        viewModelScope.launch {
            val trimmed = apiKey.trim()
            preferencesRepository.setTmdbApiKey(trimmed)
            statusMessage.value = if (trimmed.isNotEmpty()) {
                "TMDB API Key saved — loading Discover catalogue…"
            } else {
                "TMDB API Key cleared"
            }
            refreshNativeCatalog()
        }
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
        }
    }

    fun addM3uSource(name: String, rawUrl: String) {
        val repo = nativeCatalogRepository ?: return
        viewModelScope.launch {
            repo.addM3uSource(name, rawUrl).onSuccess { added ->
                statusMessage.value = "Added M3U source: ${added.name}"
                refreshNativeCatalog()
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Unable to add M3U playlist"
            }
        }
    }

    fun deleteNativeSource(source: NativeSourceInfo) {
        val repo = nativeCatalogRepository ?: return
        viewModelScope.launch {
            repo.deleteNativeSource(source.id)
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
        }
    }

    suspend fun getSavedResumePositionMs(pageUrl: String): Long {
        return websiteRepository.getPlaybackProgress(pageUrl)?.positionMs ?: 0L
    }

    fun removeContinueWatching(item: PlaybackProgress) {
        viewModelScope.launch {
            websiteRepository.removePlaybackProgress(item.mediaKey)
            statusMessage.value = "Removed ${item.title} from Continue Watching"
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            websiteRepository.clearHistory()
            statusMessage.value = "Browsing history cleared"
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

    fun toggleThemeMode() {
        viewModelScope.launch {
            val next = when (uiState.value.preferences.themeMode) {
                AppThemeMode.AMOLED_BLACK -> AppThemeMode.DARK_SLATE
                AppThemeMode.DARK_SLATE -> AppThemeMode.AMOLED_BLACK
            }
            preferencesRepository.setThemeMode(next)
            statusMessage.value = "Theme set to ${next.label}"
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

    suspend fun resolveDirectPlayback(content: StreamContent): PlaybackResult {
        val url = content.streamUrl
        val resumeMs = if (!url.isNullOrBlank()) getSavedResumePositionMs(url) else 0L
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
            ) as T
        }
    }
}
