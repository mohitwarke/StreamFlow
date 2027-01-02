package com.streamflow.app.ui.mobile

import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil.Coil
import coil.annotation.ExperimentalCoilApi
import com.streamflow.app.StreamFlowApp
import com.streamflow.app.browser.BrowserLaunchRequest
import com.streamflow.app.browser.BrowserScreen
import com.streamflow.app.core.navigation.StreamFlowDestination
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.feature.home.StreamFlowViewModel
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.playback.DirectPlaybackLaunch
import com.streamflow.app.playback.PlaybackResult
import com.streamflow.app.playback.canonicalProgressKey
import com.streamflow.app.player.NativeVideoPlayerScreen
import com.streamflow.app.ui.components.AppUpdateDialog
import com.streamflow.app.ui.components.AppUpdateEffects
import com.streamflow.app.ui.components.JellyTabBarMotion
import com.streamflow.app.ui.discover.NativeContentDetailsScreen
import com.streamflow.app.ui.discover.NativeDiscoverScreen
import com.streamflow.app.ui.search.SearchScreen
import com.streamflow.app.ui.sources.SourcesHubScreen
import com.streamflow.app.ui.theme.LocalScreenTransitionsEnabled
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.mobileEnterTransition
import com.streamflow.app.ui.theme.mobileExitTransition
import com.streamflow.app.ui.theme.resolveScreenTransitionsEnabled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed class MobilePendingConfirmation {
    data class DeleteWebsite(val website: WebsiteItem) : MobilePendingConfirmation()
    data object ClearHistory : MobilePendingConfirmation()
    data object ClearCache : MobilePendingConfirmation()
    data object ClearCookies : MobilePendingConfirmation()
}

@OptIn(ExperimentalCoilApi::class)
@Composable
fun MobileAppRoot(updateDialogSignal: Int = 0) {
    val context = LocalContext.current
    val appContainer = remember(context) {
        (context.applicationContext as StreamFlowApp).appContainer
    }
    val viewModel: StreamFlowViewModel = viewModel(
        factory = StreamFlowViewModel.Factory(appContainer),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Hoist uiState slices so NavHost destination lambdas only recompose when their data changes.
    val availableUpdate = uiState.availableUpdate
    val isUpdateReadyToInstall = uiState.isUpdateReadyToInstall
    val statusMessage = uiState.statusMessage
    val preferences = uiState.preferences
    val websites = uiState.websites
    val history = uiState.history
    val continueWatching = uiState.continueWatching
    val watchlist = uiState.watchlist
    val nativeSources = uiState.nativeSources
    val nativeScraperProviders = uiState.nativeScraperProviders
    val scraperHealth = uiState.scraperHealth
    val probingScrapers = uiState.probingScrapers
    val pluginState = uiState.pluginState
    val nativeCatalog = uiState.nativeCatalog
    val isLoadingCatalog = uiState.isLoadingCatalog
    val catalogError = uiState.catalogError
    val recommendations = uiState.recommendations
    val isOnline = uiState.isOnline
    val isCheckingUpdate = uiState.isCheckingUpdate
    val showUpdateDialog = uiState.showUpdateDialog
    val updateDownload = uiState.updateDownload
    val trakt = uiState.trakt
    val favorites = uiState.favorites
    AppUpdateEffects(
        viewModel = viewModel,
        availableUpdate = availableUpdate,
        dialogRequestSignal = updateDialogSignal,
    )

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: StreamFlowDestination.DISCOVER.route
    val scope = rememberCoroutineScope()

    var activeBrowserRequest by remember { mutableStateOf<BrowserLaunchRequest?>(null) }
    val nativeContentStack = remember { mutableStateListOf<StreamContent>() }
    val selectedNativeContent = nativeContentStack.lastOrNull()
    var activeDirectPlayback by remember { mutableStateOf<DirectPlaybackLaunch?>(null) }
    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingWebsite by remember { mutableStateOf<WebsiteItem?>(null) }
    var pendingConfirmation by remember { mutableStateOf<MobilePendingConfirmation?>(null) }

    LaunchedEffect(statusMessage) {
        if (statusMessage == null) return@LaunchedEffect
        delay(2_800L)
        viewModel.clearStatusMessage()
    }

    val openWebsite: (WebsiteItem) -> Unit = { website ->
        viewModel.recordVisit(website)
        activeBrowserRequest = BrowserLaunchRequest(
            websiteId = website.id,
            title = website.name,
            url = website.url,
            preferredUserAgent = website.preferredUserAgent,
            renderMode = website.renderMode,
        )
    }

    val navigateTo: (StreamFlowDestination) -> Unit = { destination ->
        navController.navigate(destination.route) {
            popUpTo(StreamFlowDestination.DISCOVER.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val currentBrowser = activeBrowserRequest
    val hasAnyOverlay = selectedNativeContent != null || currentBrowser != null || activeDirectPlayback != null
    val isDetailsCovered = currentBrowser != null || activeDirectPlayback != null
    val density = LocalDensity.current
    var floatingTabBarInsetDp by remember { mutableStateOf(88.dp) }
    val transitionsEnabled = remember(context, preferences.screenTransitions) {
        resolveScreenTransitionsEnabled(context, preferences.screenTransitions)
    }
    val liveCandidates by viewModel.livePlaybackCandidates.collectAsStateWithLifecycle()
    val isResolvingMoreSources by viewModel.isResolvingMoreSources.collectAsStateWithLifecycle()
    val liveBetterSourceNotice by viewModel.liveBetterSourceNotice.collectAsStateWithLifecycle()

    val onSelectDiscoverContent: (StreamContent) -> Unit = remember(context) {
        { item ->
            val cachedArt = com.streamflow.app.integrations.providers.TmdbCatalogClient.getCachedDetailsArtwork(item)
            com.streamflow.app.ui.discover.prefetchOfficialTitleLogo(
                context,
                cachedArt?.logoUrl ?: com.streamflow.app.integrations.providers.TmdbCatalogClient.metahubLogoUrl(item.imdbId),
            )
            com.streamflow.app.ui.discover.prefetchDetailsHeroImage(
                context = context,
                imageUrl = cachedArt?.heroPosterUrl,
                isTv = false,
                memoryCache = true,
            )
            nativeContentStack.add(item)
        }
    }
    val onRemoveContinueWatching = remember(viewModel) {
        { item: com.streamflow.app.data.model.PlaybackProgress -> viewModel.removeContinueWatching(item) }
    }
    val onRefreshCatalog = remember(viewModel) { { viewModel.refreshNativeCatalog() } }
    val onSearchTmdbOnline: suspend (String) -> List<StreamContent> = remember(viewModel) {
        { query -> viewModel.searchTmdbOnline(query) }
    }
    val onSaveSearchQuery = remember(viewModel) { { query: String -> viewModel.recordSearchQuery(query) } }
    val onRemoveSearchQuery = remember(viewModel) { { query: String -> viewModel.removeSearchQuery(query) } }
    val onClearSearchHistory = remember(viewModel) { { viewModel.clearSearchHistory() } }
    val onLoadCategoryCatalog: suspend (String) -> List<StreamContent> = remember(viewModel) {
        { category -> viewModel.fetchCategoryCatalog(category) }
    }
    val onLoadCategoryCatalogResult: suspend (String, com.streamflow.app.integrations.core.ContentType?, Int) -> com.streamflow.app.data.repository.NativeCatalogLoadResult = remember(viewModel) {
        { category, type, page -> viewModel.fetchCategoryCatalogResult(category, type, page) }
    }
    val onOpenSearchTab = remember(navController) { { navigateTo(StreamFlowDestination.SEARCH) } }

    CompositionLocalProvider(LocalScreenTransitionsEnabled provides transitionsEnabled) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamFlowColors.Background),
    ) {
        NavHost(
            navController = navController,
            startDestination = StreamFlowDestination.DISCOVER.route,
            enterTransition = { mobileEnterTransition(transitionsEnabled) },
            exitTransition = { mobileExitTransition(transitionsEnabled) },
            popEnterTransition = { mobileEnterTransition(transitionsEnabled) },
            popExitTransition = { mobileExitTransition(transitionsEnabled) },
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = floatingTabBarInsetDp),
        ) {
            composable(StreamFlowDestination.DISCOVER.route) {
                NativeDiscoverScreen(
                    catalog = nativeCatalog,
                    watchlist = watchlist,
                    continueWatching = continueWatching,
                    hasTmdbKey = preferences.hasTmdbApiKey,
                    isLoading = isLoadingCatalog,
                    catalogError = catalogError,
                    isOnline = isOnline,
                    isOverlayCovered = hasAnyOverlay,
                    onLoadHeroArtwork = { item -> viewModel.fetchHeroArtwork(item) },
                    onSelectContent = onSelectDiscoverContent,
                    onResumeContinueWatching = { item ->
                        if (item.hasNextEpisodeTaken) {
                            nativeContentStack.add(
                                StreamContent(
                                    id = "continue-${item.mediaKey}",
                                    title = item.title,
                                    contentType = com.streamflow.app.integrations.core.ContentType.SERIES,
                                    sourceId = "continue",
                                    sourceName = "Continue Watching",
                                    tmdbId = item.tmdbId,
                                    seasonNumber = item.seasonNumber,
                                    episodeNumber = item.episodeNumber,
                                ),
                            )
                        } else if (item.websiteId == null && (item.mediaKey.startsWith("streamflow://native/", ignoreCase = true) || !item.streamUrl.isNullOrBlank())) {
                            val parsedContent = com.streamflow.app.playback.parseNativeProgressKey(
                                mediaKey = item.mediaKey,
                                title = item.title,
                                fallbackStreamUrl = item.streamUrl,
                            ) ?: StreamContent(
                                id = item.mediaKey,
                                title = item.title,
                                sourceId = "continue",
                                sourceName = "Continue Watching",
                                streamUrl = item.streamUrl,
                            )
                            scope.launch {
                                viewModel.postStatusMessage("Checking playable stream for ${parsedContent.title}…")
                                val launch = try {
                                    viewModel.resolveResumePlayback(item, parsedContent)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                                if (launch != null) {
                                    activeDirectPlayback = launch
                                } else {
                                    viewModel.postStatusMessage("Saved link expired — pick a working source")
                                    nativeContentStack.add(parsedContent)
                                }
                            }
                        } else {
                            val linkedSite = item.websiteId?.let { id -> websites.find { it.id == id } }
                            activeBrowserRequest = BrowserLaunchRequest(
                                websiteId = item.websiteId,
                                title = item.title,
                                url = item.pageUrl,
                                preferredUserAgent = linkedSite?.preferredUserAgent,
                                renderMode = linkedSite?.renderMode ?: com.streamflow.app.data.model.WebsiteRenderMode.LITE_WEB,
                                resumePositionMs = item.positionMs,
                            )
                        }
                    },
                    onRemoveContinueWatching = onRemoveContinueWatching,
                    onRefresh = onRefreshCatalog,
                    onSearchTmdb = onSearchTmdbOnline,
                    searchHistory = preferences.searchHistory,
                    onSaveSearchQuery = onSaveSearchQuery,
                    onRemoveSearchQuery = onRemoveSearchQuery,
                    onClearSearchHistory = onClearSearchHistory,
                    onLoadCategory = onLoadCategoryCatalog,
                    onLoadCategoryResult = onLoadCategoryCatalogResult,
                    recommendations = recommendations,
                    onOpenSearch = onOpenSearchTab,
                )
            }
            composable(StreamFlowDestination.SEARCH.route) {
                SearchScreen(
                    catalog = nativeCatalog,
                    hasTmdbKey = preferences.hasTmdbApiKey,
                    isOnline = isOnline,
                    searchHistory = preferences.searchHistory,
                    onSearchTmdb = { query -> viewModel.searchTmdbOnline(query) },
                    onSaveSearchQuery = { query -> viewModel.recordSearchQuery(query) },
                    onRemoveSearchQuery = { query -> viewModel.removeSearchQuery(query) },
                    onClearSearchHistory = { viewModel.clearSearchHistory() },
                    onSelectContent = { nativeContentStack.add(it) },
                    isOverlayCovered = hasAnyOverlay,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            composable(StreamFlowDestination.SOURCES.route) {
                SourcesHubScreen(
                    nativeSources = nativeSources,
                    hasTmdbKey = preferences.hasTmdbApiKey,
                    savedWebsiteCount = websites.size,
                    scraperProviders = nativeScraperProviders,
                    scraperHealth = scraperHealth,
                    probingScrapers = probingScrapers,
                    onProbeScrapers = { force -> viewModel.probeScrapers(force) },
                    disabledScraperIds = preferences.disabledScraperIds,
                    onToggleScraper = { id, enabled -> viewModel.setScraperEnabled(id, enabled) },
                    debridApiKeys = preferences.debridApiKeys,
                    preferredDebridProviderId = preferences.preferredDebridProviderId,
                    onSaveDebridKey = { id, key -> viewModel.saveDebridApiKey(id, key) },
                    onSelectPreferredDebrid = { id -> viewModel.setPreferredDebridProvider(id) },
                    pluginState = pluginState,
                    enabledPluginIds = preferences.enabledPluginIds,
                    onAddPluginRepository = { url -> viewModel.addPluginRepository(url) },
                    onRefreshPluginRepository = { url -> viewModel.refreshPluginRepository(url) },
                    onRemovePluginRepository = { url -> viewModel.removePluginRepository(url) },
                    onTogglePlugin = { id, enabled -> viewModel.setPluginEnabled(id, enabled) },
                    onAddAddonSource = { name, url -> viewModel.addAddonSource(name, url) },
                    onAddM3uSource = { name, url -> viewModel.addM3uSource(name, url) },
                    onDeleteNativeSource = { viewModel.deleteNativeSource(it) },
                    onProbeAddon = { source -> viewModel.probeAddonSource(source) },
                    onOpenWebsites = { navigateTo(StreamFlowDestination.LIBRARY) },
                    onRefreshCatalog = { viewModel.refreshAllSources() },
                )
            }
            composable(StreamFlowDestination.LIBRARY.route) {
                MobileWebsitesScreen(
                    websites = websites,
                    onOpenWebsite = openWebsite,
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onEditWebsite = {
                        editingWebsite = it
                        showAddEditDialog = true
                    },
                    onDeleteWebsite = {
                        pendingConfirmation = MobilePendingConfirmation.DeleteWebsite(it)
                    },
                    onAddWebsiteClick = {
                        editingWebsite = null
                        showAddEditDialog = true
                    },
                )
            }
            composable(StreamFlowDestination.FAVORITES.route) {
                MobileFavoritesScreen(
                    favorites = favorites,
                    onOpenWebsite = openWebsite,
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onEditWebsite = {
                        editingWebsite = it
                        showAddEditDialog = true
                    },
                    onDeleteWebsite = {
                        pendingConfirmation = MobilePendingConfirmation.DeleteWebsite(it)
                    },
                    onBrowseWebsites = { navigateTo(StreamFlowDestination.LIBRARY) },
                )
            }
            composable(StreamFlowDestination.HISTORY.route) {
                MobileHistoryScreen(
                    history = history,
                    onOpenHistoryEntry = { entry ->
                        val linkedSite = entry.websiteId?.let { id -> websites.find { it.id == id } }
                        activeBrowserRequest = BrowserLaunchRequest(
                            websiteId = entry.websiteId,
                            title = entry.title,
                            url = entry.url,
                            preferredUserAgent = linkedSite?.preferredUserAgent,
                            renderMode = linkedSite?.renderMode ?: com.streamflow.app.data.model.WebsiteRenderMode.LITE_WEB,
                        )
                    },
                    onRequestClearHistory = {
                        pendingConfirmation = MobilePendingConfirmation.ClearHistory
                    },
                )
            }
            composable(StreamFlowDestination.SETTINGS.route) {
                MobileSettingsScreen(
                    preferences = preferences,
                    websiteCount = websites.size,
                    historyCount = history.size,
                    onManageWebsites = { navigateTo(StreamFlowDestination.LIBRARY) },
                    onAddWebsite = {
                        editingWebsite = null
                        showAddEditDialog = true
                    },
                    onToggleUserAgent = { viewModel.toggleUserAgentMode() },
                    onToggleBlockPopups = { viewModel.toggleBlockPopups() },
                    onToggleClearCacheOnExit = { viewModel.toggleClearCacheOnExit() },
                    onToggleLowRenderMode = { viewModel.toggleLowRenderMode() },
                    onToggleScreenTransitions = { viewModel.toggleScreenTransitions() },
                    onToggleThemeMode = { viewModel.toggleThemeMode() },
                    onCycleDefaultQuality = { viewModel.cycleDefaultVideoQuality() },
                    onCyclePreferredAudio = { viewModel.cyclePreferredAudioLanguage() },
                    onCyclePreferredSubtitle = { viewModel.cyclePreferredSubtitleLanguage() },
                    onCycleSubtitleScale = { viewModel.cycleSubtitleTextScale() },
                    onCycleSubtitleStyle = { viewModel.cycleSubtitleStylePreset() },
                    onToggleAutoLaunchPlayer = { viewModel.toggleAutoLaunchNativePlayer() },
                    onRequestClearHistory = {
                        pendingConfirmation = MobilePendingConfirmation.ClearHistory
                    },
                    onRequestClearCache = {
                        pendingConfirmation = MobilePendingConfirmation.ClearCache
                    },
                    onRequestClearCookies = {
                        pendingConfirmation = MobilePendingConfirmation.ClearCookies
                    },
                    onOpenHistory = { navigateTo(StreamFlowDestination.HISTORY) },
                    isCheckingUpdate = isCheckingUpdate,
                    hasUpdateAvailable = availableUpdate != null || isUpdateReadyToInstall,
                    updateDownloadState = updateDownload,
                    onCheckForUpdate = { viewModel.checkForAppUpdate() },
                    onExportBackup = { viewModel.exportBackupJson() },
                    onImportBackup = { raw -> viewModel.importBackupJson(raw) },
                    onShowStatus = { message -> viewModel.showStatusMessage(message) },
                    traktState = trakt,
                    onConnectTrakt = { id, secret -> viewModel.connectTrakt(id, secret) },
                    onCancelTraktConnect = { viewModel.cancelTraktConnect() },
                    onDisconnectTrakt = { viewModel.disconnectTrakt() },
                )
            }
        }

        // Floating translucent tvOS-style tab bar; measure actual rendered height + nav bar inset
        // so both gesture and 3-button navigation never obscure Settings or scrollable content.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { size ->
                    val measured = with(density) { size.height.toDp() }
                    if (measured > 0.dp && measured != floatingTabBarInsetDp) {
                        floatingTabBarInsetDp = measured
                    }
                }
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        ) {
            MobileFloatingTabBar(
                currentRoute = currentRoute,
                hasUpdateAvailable = availableUpdate != null || isUpdateReadyToInstall,
                onSelect = navigateTo,
            )
        }

        selectedNativeContent?.let { content ->
            val isSaved = watchlist.any { it.id == content.id }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    },
            ) {
                NativeContentDetailsScreen(
                    content = content,
                    isInWatchlist = isSaved,
                    isOnline = isOnline,
                    isOverlayCovered = isDetailsCovered,
                    onPlay = {
                        scope.launch {
                            try {
                                when (val res = viewModel.resolveDirectPlayback(content)) {
                                    is PlaybackResult.NativeStream -> {
                                        activeDirectPlayback = DirectPlaybackLaunch(
                                            content = content,
                                            stream = res.stream,
                                            resumePositionMs = res.resumePositionMs,
                                        )
                                    }
                                    is PlaybackResult.WebViewFallback -> activeBrowserRequest = res.launchRequest
                                    is PlaybackResult.Unavailable -> viewModel.postStatusMessage(res.reason)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                viewModel.postStatusMessage("Unable to start playback for ${content.title}")
                            }
                        }
                    },
                    onPlayCandidate = { candidate ->
                        scope.launch {
                            try {
                                when (val res = viewModel.resolveCandidatePlayback(content, candidate)) {
                                    is PlaybackResult.NativeStream -> {
                                        activeDirectPlayback = DirectPlaybackLaunch(
                                            content = content,
                                            stream = res.stream,
                                            candidates = listOf(candidate),
                                            resumePositionMs = res.resumePositionMs,
                                        )
                                    }
                                    is PlaybackResult.WebViewFallback -> activeBrowserRequest = res.launchRequest
                                    is PlaybackResult.Unavailable -> viewModel.postStatusMessage(res.reason)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                viewModel.postStatusMessage("Unable to play the selected source")
                            }
                        }
                    },
                    onPlayQueue = { rawCandidates, preferred, seasonNum, episodeNum ->
                        try {
                            val (res, orderedQueue) = viewModel.resolveQueuePlayback(
                                content = content,
                                rawCandidates = rawCandidates,
                                preferred = preferred,
                                season = seasonNum,
                                episode = episodeNum,
                            )
                            val key = content.canonicalProgressKey(seasonNum, episodeNum)
                            val titleLabel = if (seasonNum != null && episodeNum != null) {
                                "${content.title} • S${seasonNum}E${episodeNum}"
                            } else {
                                content.title
                            }
                            when (res) {
                                is PlaybackResult.NativeStream -> {
                                    activeDirectPlayback = DirectPlaybackLaunch(
                                        content = content,
                                        stream = res.stream,
                                        candidates = orderedQueue,
                                        initialCandidateIndex = 0,
                                        resumePositionMs = res.resumePositionMs,
                                        mediaKey = key,
                                        displayTitle = titleLabel,
                                        seasonNumber = seasonNum,
                                        episodeNumber = episodeNum,
                                    )
                                }
                                is PlaybackResult.WebViewFallback -> activeBrowserRequest = res.launchRequest
                                is PlaybackResult.Unavailable -> viewModel.postStatusMessage(res.reason)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            viewModel.postStatusMessage("Unable to start playback for ${content.title}")
                        }
                    },
                    onResolveStreams = { item, season, episode ->
                        viewModel.resolveStreamsForContent(item, season, episode)
                    },
                    onWatchTrailer = {
                        scope.launch {
                            try {
                                val trailerUrl = viewModel.fetchTrailerUrl(content)
                                if (trailerUrl != null) {
                                    val opened = com.streamflow.app.ui.discover.openTrailerInYoutubeApp(context, trailerUrl)
                                    if (!opened) {
                                        viewModel.postStatusMessage("No app found to open trailer for ${content.title}")
                                    }
                                } else {
                                    viewModel.postStatusMessage("No official trailer found for ${content.title}")
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                viewModel.postStatusMessage("Unable to load trailer for ${content.title}")
                            }
                        }
                    },
                    onLaunchEmbed = { provider, season, episode ->
                        scope.launch {
                            try {
                                when (val res = viewModel.resolveEmbedPlayback(content, provider, season, episode)) {
                                    is PlaybackResult.NativeStream -> {
                                        activeDirectPlayback = DirectPlaybackLaunch(
                                            content = content,
                                            stream = res.stream,
                                            resumePositionMs = res.resumePositionMs,
                                        )
                                    }
                                    is PlaybackResult.WebViewFallback -> activeBrowserRequest = res.launchRequest
                                    is PlaybackResult.Unavailable -> viewModel.postStatusMessage(res.reason)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                viewModel.postStatusMessage("Unable to open ${provider.name}")
                            }
                        }
                    },
                    onLoadDetails = { item -> viewModel.fetchContentDetails(item) },
                    onLoadSeasonEpisodes = { tmdbId, seasonNum -> viewModel.fetchSeasonEpisodes(tmdbId, seasonNum) },
                    onOpenSources = {
                        nativeContentStack.clear()
                        navController.navigate(StreamFlowDestination.SOURCES.route) {
                            popUpTo(StreamFlowDestination.DISCOVER.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onToggleWatchlist = { viewModel.toggleWatchlist(content) },
                    onLoadRelated = { relatedSeed -> viewModel.fetchRelatedContent(relatedSeed) },
                    onSelectRelated = { related -> nativeContentStack.add(related) },
                    onBack = {
                        if (nativeContentStack.isNotEmpty()) {
                            nativeContentStack.removeAt(nativeContentStack.lastIndex)
                        }
                    },
                )
            }
        }

        if (currentBrowser != null) {
            val linkedWebsite = currentBrowser.websiteId?.let { id ->
                websites.find { it.id == id }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    },
            ) {
                BrowserScreen(
                    request = currentBrowser,
                    preferences = preferences,
                    isFavorite = linkedWebsite?.isFavorite == true,
                    canToggleFavorite = linkedWebsite != null,
                    onToggleFavorite = {
                        linkedWebsite?.let { viewModel.toggleFavorite(it) }
                    },
                    onPageVisited = { title, url ->
                        viewModel.recordPageVisit(
                            websiteId = currentBrowser.websiteId,
                            title = title,
                            url = url,
                        )
                    },
                    onLookupResumePosition = { pageUrl ->
                        viewModel.getSavedResumePositionMs(pageUrl)
                    },
                    onSavePlaybackProgress = { title, pageUrl, streamUrl, positionMs, durationMs ->
                        viewModel.savePlaybackProgress(
                            websiteId = currentBrowser.websiteId,
                            title = title,
                            pageUrl = pageUrl,
                            streamUrl = streamUrl,
                            positionMs = positionMs,
                            durationMs = durationMs,
                        )
                    },
                    onExitBrowser = {
                        activeBrowserRequest = null
                    },
                )
            }
        }

        activeDirectPlayback?.let { launch ->
            LaunchedEffect(launch.stream.url) {
                if (launch.content.tmdbId != null || !launch.content.imdbId.isNullOrBlank()) {
                    viewModel.startLiveSourceResolution(
                        content = launch.content,
                        season = launch.seasonNumber,
                        episode = launch.episodeNumber,
                        initialCandidates = launch.candidates,
                        activeUrl = launch.stream.url,
                    )
                }
            }
            val effectiveCandidates = if (liveCandidates.size >= launch.candidates.size && liveCandidates.isNotEmpty()) {
                liveCandidates
            } else {
                launch.candidates
            }
            val isSeriesEpisode = (launch.content.contentType == com.streamflow.app.integrations.core.ContentType.SERIES ||
                launch.content.contentType == com.streamflow.app.integrations.core.ContentType.EPISODE) &&
                launch.seasonNumber != null && launch.episodeNumber != null
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    },
            ) {
                NativeVideoPlayerScreen(
                    title = launch.displayTitle,
                    stream = launch.stream,
                    preferences = preferences,
                    initialPositionMs = launch.resumePositionMs,
                    candidates = effectiveCandidates,
                    initialCandidateIndex = launch.initialCandidateIndex,
                    isSearchingMoreSources = isResolvingMoreSources,
                    liveSourceNotice = liveBetterSourceNotice,
                    onLoadOnlineSubtitles = { streamTitleHint ->
                        viewModel.fetchOnlineSubtitles(
                            content = launch.content,
                            season = launch.seasonNumber,
                            episode = launch.episodeNumber,
                            streamTitleHint = streamTitleHint,
                        )
                    },
                    onNextEpisode = if (isSeriesEpisode) {
                        {
                            scope.launch {
                                val nextEpNum = launch.episodeNumber + 1
                                viewModel.postStatusMessage("Loading S${launch.seasonNumber}E$nextEpNum…")
                                val nextLaunch = try {
                                    viewModel.resolveNextEpisodePlayback(launch)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                                if (nextLaunch != null) {
                                    viewModel.stopLiveSourceResolution()
                                    activeDirectPlayback = nextLaunch
                                } else {
                                    viewModel.postStatusMessage("No playable next episode found for S${launch.seasonNumber}E$nextEpNum")
                                }
                            }
                        }
                    } else {
                        null
                    },
                    onProgressSaved = { posMs, durMs ->
                        viewModel.saveNativePlaybackProgress(launch, posMs, durMs)
                    },
                    onClose = {
                        viewModel.stopLiveSourceResolution()
                        activeDirectPlayback = null
                    },
                    seriesKey = launch.content.tmdbId?.takeIf { it > 0 }?.let { "tmdb:$it" }
                        ?: launch.content.id.takeIf { it.isNotBlank() },
                    onTrackPreferenceChanged = { audio, subtitle ->
                        val key = launch.content.tmdbId?.takeIf { it > 0 }?.let { "tmdb:$it" }
                            ?: launch.content.id.takeIf { it.isNotBlank() }
                        viewModel.setSeriesTrackPreference(key, audio, subtitle)
                    },
                )
            }
        }

        statusMessage?.let { message ->
            val toastShape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = floatingTabBarInsetDp + 10.dp)
                    .clip(toastShape)
                    .background(Color(0xFF1C1C21).copy(alpha = 0.96f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), toastShape)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = message,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
    }

    if (showUpdateDialog) {
        availableUpdate?.let { update ->
            AppUpdateDialog(
                update = update,
                downloadState = updateDownload,
                onDownload = { viewModel.startUpdateDownload() },
                onHide = { viewModel.dismissUpdateDialog() },
                onCancelDownload = { viewModel.cancelUpdateDownload() },
                onInstall = { viewModel.installReadyUpdate() },
                onDismiss = { viewModel.dismissUpdateDialog() },
            )
        }
    }

    if (showAddEditDialog) {
        MobileAddEditWebsiteDialog(
            editingWebsite = editingWebsite,
            onDismiss = {
                showAddEditDialog = false
                editingWebsite = null
            },
            onSave = { name, normalizedUrl, category, isFavorite, preferredUserAgent, renderMode ->
                val target = editingWebsite
                if (target == null) {
                    viewModel.addWebsite(
                        name = name,
                        rawUrl = normalizedUrl,
                        category = category,
                        isFavorite = isFavorite,
                        preferredUserAgent = preferredUserAgent,
                        renderMode = renderMode,
                    )
                } else {
                    viewModel.updateWebsite(
                        id = target.id,
                        name = name,
                        rawUrl = normalizedUrl,
                        category = category,
                        isFavorite = isFavorite,
                        preferredUserAgent = preferredUserAgent,
                        renderMode = renderMode,
                    )
                }
                showAddEditDialog = false
                editingWebsite = null
            },
        )
    }

    when (val confirm = pendingConfirmation) {
        is MobilePendingConfirmation.DeleteWebsite -> {
            MobileConfirmDialog(
                title = "Remove Website?",
                message = "Remove ${confirm.website.name} (${confirm.website.displayHost}) from StreamFlow?",
                confirmLabel = "Remove",
                onConfirm = {
                    viewModel.deleteWebsite(confirm.website)
                    pendingConfirmation = null
                },
                onDismiss = { pendingConfirmation = null },
            )
        }
        MobilePendingConfirmation.ClearHistory -> {
            MobileConfirmDialog(
                title = "Clear Browsing History?",
                message = "This removes all locally recorded browsing history and Recently Visited entries.",
                confirmLabel = "Clear",
                onConfirm = {
                    viewModel.clearHistory()
                    pendingConfirmation = null
                },
                onDismiss = { pendingConfirmation = null },
            )
        }
        MobilePendingConfirmation.ClearCache -> {
            MobileConfirmDialog(
                title = "Clear Cache?",
                message = "Removes cached favicons and temporary browser files.",
                confirmLabel = "Clear",
                onConfirm = {
                    val loader = Coil.imageLoader(context)
                    loader.memoryCache?.clear()
                    loader.diskCache?.clear()
                    viewModel.postStatusMessage("Favicon and browser cache cleared")
                    pendingConfirmation = null
                },
                onDismiss = { pendingConfirmation = null },
            )
        }
        MobilePendingConfirmation.ClearCookies -> {
            MobileConfirmDialog(
                title = "Clear Website Data & Cookies?",
                message = "You will be signed out of streaming websites on this device.",
                confirmLabel = "Clear",
                onConfirm = {
                    CookieManager.getInstance().apply {
                        removeAllCookies(null)
                        flush()
                    }
                    WebStorage.getInstance().deleteAllData()
                    viewModel.postStatusMessage("Website cookies & storage cleared")
                    pendingConfirmation = null
                },
                onDismiss = { pendingConfirmation = null },
            )
        }
        null -> Unit
    }
}

@Composable
private fun MobileFloatingTabBar(
    currentRoute: String,
    onSelect: (StreamFlowDestination) -> Unit,
    modifier: Modifier = Modifier,
    hasUpdateAvailable: Boolean = false,
) {
    val destinations = StreamFlowDestination.mobileTabItems
    val barShape = remember { RoundedCornerShape(30.dp) }
    val pillShape = remember { RoundedCornerShape(24.dp) }
    val barBgBrush = remember {
        Brush.verticalGradient(
            listOf(
                Color(0xFF16161C).copy(alpha = 0.94f),
                Color(0xFF0A0A0D).copy(alpha = 0.97f),
            ),
        )
    }
    val barBorderColor = remember { Color.White.copy(alpha = 0.14f) }
    val pillBgColor = remember { Color.White.copy(alpha = 0.18f) }
    val pillBorderColor = remember { Color.White.copy(alpha = 0.16f) }
    val selectedIndex = destinations.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    val haptics = LocalHapticFeedback.current
    val transitionsEnabled = LocalScreenTransitionsEnabled.current
    val jelly = remember(destinations.size) { JellyTabBarMotion(selectedIndex, destinations.size) }
    val barScope = rememberCoroutineScope()
    val latestOnSelect by androidx.compose.runtime.rememberUpdatedState(onSelect)
    val latestSelectedIndex by androidx.compose.runtime.rememberUpdatedState(selectedIndex)
    val pendingNavJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }

    LaunchedEffect(selectedIndex, transitionsEnabled) {
        jelly.selectTab(selectedIndex, animate = transitionsEnabled)
    }
    LaunchedEffect(jelly.isRunning) {
        if (!jelly.isRunning) return@LaunchedEffect
        var lastNanos = 0L
        while (jelly.isRunning) {
            withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) 1.0 / 60.0 else (nanos - lastNanos) / 1_000_000_000.0
                lastNanos = nanos
                jelly.advance(dt)
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(barShape)
            .background(barBgBrush)
            .border(1.dp, barBorderColor, barShape)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .onSizeChanged { size ->
                jelly.updateLayout(size.width.toFloat(), size.height.toFloat(), destinations.size)
            }
            .pointerInput(destinations, transitionsEnabled) {
                var lastHovered = -1
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    lastHovered = -1
                    jelly.beginDrag(down.position.x, down.position.y)
                    var cancelled = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val hovered = jelly.dragTo(change.position.x, change.position.y)
                        if (hovered != lastHovered) {
                            if (lastHovered != -1) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            lastHovered = hovered
                        }
                        if (change.isConsumed) {
                            cancelled = true
                            break
                        }
                    }
                    if (cancelled) {
                        jelly.cancelDrag(latestSelectedIndex)
                    } else {
                        val chosen = jelly.finishDrag(latestSelectedIndex)
                        if (chosen in destinations.indices) {
                            val target = destinations[chosen]
                            if (chosen != latestSelectedIndex) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                // Defer NavHost route swap by 1 frame so the bubbly pill begins gliding
                                // smoothly on GPU before the destination screen composes/measures.
                                pendingNavJob[0]?.cancel()
                                pendingNavJob[0] = barScope.launch {
                                    withFrameNanos { }
                                    latestOnSelect(target)
                                }
                            } else {
                                latestOnSelect(target)
                            }
                        }
                    }
                }
            },
    ) {
        val count = destinations.size.coerceAtLeast(1)
        val gap = 2.dp
        val pillWidth = ((maxWidth - gap * (count - 1)) / count).coerceAtLeast(0.dp)
        // Bubbly elastic pill behind the active tab; reads jelly.frame ONLY inside graphicsLayer (zero recomposition per frame).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            Box(
                modifier = Modifier
                    .width(pillWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val f = jelly.frame
                        val stepPx = (pillWidth + gap).toPx()
                        translationX = stepPx * f.position
                        scaleX = f.pillScaleX
                        scaleY = f.pillScaleY
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                    }
                    .clip(pillShape)
                    .background(pillBgColor)
                    .border(1.dp, pillBorderColor, pillShape),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                destinations.forEachIndexed { idx, destination ->
                    val isSelected = idx == selectedIndex
                    MobileTabBarItem(
                        destination = destination,
                        selected = isSelected,
                        showBadgeDot = hasUpdateAvailable && destination == StreamFlowDestination.SETTINGS,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileTabBarItem(
    destination: StreamFlowDestination,
    selected: Boolean,
    modifier: Modifier = Modifier,
    showBadgeDot: Boolean = false,
) {
    val contentColor by animateColorAsState(
        targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.52f),
        animationSpec = tween(150),
        label = "mobileTabContent",
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier.size(22.dp),
        ) {
            Icon(
                imageVector = destination.icon(),
                contentDescription = destination.label,
                tint = contentColor,
                modifier = Modifier
                    .size(21.dp)
                    .align(Alignment.Center),
            )
            if (showBadgeDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(StreamFlowColors.Primary),
                )
            }
        }
        Text(
            text = destination.label,
            color = contentColor,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

private fun StreamFlowDestination.icon(): ImageVector = when (this) {
    StreamFlowDestination.DISCOVER -> Icons.Filled.Explore
    StreamFlowDestination.SEARCH -> Icons.Filled.Search
    StreamFlowDestination.LIBRARY -> Icons.Filled.Language
    StreamFlowDestination.SOURCES -> Icons.Filled.Extension
    StreamFlowDestination.FAVORITES -> Icons.Filled.Favorite
    StreamFlowDestination.HISTORY -> Icons.Filled.History
    StreamFlowDestination.SETTINGS -> Icons.Filled.Settings
}
