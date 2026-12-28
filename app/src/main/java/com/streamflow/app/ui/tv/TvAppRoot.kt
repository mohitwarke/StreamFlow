package com.streamflow.app.ui.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.Coil
import coil.annotation.ExperimentalCoilApi
import com.streamflow.app.StreamFlowApp
import com.streamflow.app.browser.BrowserLaunchRequest
import com.streamflow.app.browser.BrowserPolicy
import com.streamflow.app.browser.BrowserScreen
import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.core.navigation.StreamFlowDestination
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.feature.home.StreamFlowViewModel
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.embeds.EmbedRequest
import com.streamflow.app.integrations.embeds.EmbedUrlResolver
import com.streamflow.app.playback.DirectPlaybackLaunch
import com.streamflow.app.playback.PlaybackResult
import com.streamflow.app.playback.canonicalProgressKey
import com.streamflow.app.player.NativeVideoPlayerScreen
import com.streamflow.app.ui.components.StreamFlowBrandHeader
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.discover.NativeContentDetailsScreen
import com.streamflow.app.ui.discover.NativeDiscoverScreen
import com.streamflow.app.ui.sources.SourcesHubScreen
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed class PendingConfirmation {
    data class DeleteWebsite(val website: WebsiteItem) : PendingConfirmation()
    data object ClearHistory : PendingConfirmation()
    data object ClearCache : PendingConfirmation()
    data object ClearCookies : PendingConfirmation()
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoilApi::class)
@Composable
fun TvAppRoot() {
    val context = LocalContext.current
    val appContainer = remember(context) {
        (context.applicationContext as StreamFlowApp).appContainer
    }
    val viewModel: StreamFlowViewModel = viewModel(
        factory = StreamFlowViewModel.Factory(appContainer),
    )
    val uiState by viewModel.uiState.collectAsState()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: StreamFlowDestination.DISCOVER.route
    val scope = rememberCoroutineScope()

    var activeBrowserRequest by remember { mutableStateOf<BrowserLaunchRequest?>(null) }
    val nativeContentStack = remember { mutableStateListOf<StreamContent>() }
    val selectedNativeContent = nativeContentStack.lastOrNull()
    var activeDirectPlayback by remember { mutableStateOf<DirectPlaybackLaunch?>(null) }
    var selectedWebsiteForActions by remember { mutableStateOf<WebsiteItem?>(null) }
    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingWebsite by remember { mutableStateOf<WebsiteItem?>(null) }
    var pendingConfirmation by remember { mutableStateOf<PendingConfirmation?>(null) }

    LaunchedEffect(uiState.statusMessage) {
        if (uiState.statusMessage != null) {
            delay(3_000L)
            viewModel.clearStatusMessage()
        }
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

    // Keep base NavHost & Details mounted underneath overlays so scroll offsets and exact card focus are preserved on Back.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamFlowColors.Background),
    ) {
        @Suppress("DEPRECATION")
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties {
                    enter = { if (hasAnyOverlay) FocusRequester.Cancel else FocusRequester.Default }
                },
        ) {
        // Reserve a fixed inset for the collapsed icon rail so expanding the sidebar never shifts content layout.
        NavHost(
            navController = navController,
            startDestination = StreamFlowDestination.DISCOVER.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 88.dp, end = 28.dp, top = 14.dp),
        ) {
                composable(StreamFlowDestination.DISCOVER.route) {
                    NativeDiscoverScreen(
                        catalog = uiState.nativeCatalog,
                        watchlist = uiState.watchlist,
                        continueWatching = uiState.continueWatching,
                        hasTmdbKey = uiState.preferences.hasTmdbApiKey,
                        isLoading = uiState.isLoadingCatalog,
                        catalogError = uiState.catalogError,
                        isOnline = uiState.isOnline,
                        isOverlayCovered = hasAnyOverlay,
                        onSelectContent = { nativeContentStack.add(it) },
                        onResumeContinueWatching = { item ->
                            if (item.websiteId == null && !item.streamUrl.isNullOrBlank()) {
                                val pseudo = StreamContent(
                                    id = item.mediaKey,
                                    title = item.title,
                                    sourceId = "continue",
                                    sourceName = "Continue Watching",
                                    streamUrl = item.streamUrl,
                                )
                                activeDirectPlayback = DirectPlaybackLaunch(
                                    content = pseudo,
                                    stream = DetectedMediaStream(
                                        url = item.streamUrl,
                                        refererUrl = null,
                                        originUrl = null,
                                        cookieHeader = null,
                                        userAgent = BrowserPolicy.userAgentFor(uiState.preferences.userAgentMode),
                                    ),
                                    resumePositionMs = item.positionMs,
                                    mediaKey = item.mediaKey,
                                    displayTitle = item.title,
                                )
                            } else {
                                val linkedSite = item.websiteId?.let { id -> uiState.websites.find { it.id == id } }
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
                        onRemoveContinueWatching = { viewModel.removeContinueWatching(it) },
                        onRefresh = { viewModel.refreshNativeCatalog() },
                        onSearchTmdb = { query -> viewModel.searchTmdbOnline(query) },
                        searchHistory = uiState.preferences.searchHistory,
                        onSaveSearchQuery = { query -> viewModel.recordSearchQuery(query) },
                        onRemoveSearchQuery = { query -> viewModel.removeSearchQuery(query) },
                        onClearSearchHistory = { viewModel.clearSearchHistory() },
                        onLoadCategory = { category -> viewModel.fetchCategoryCatalog(category) },
                    )
                }
                composable(StreamFlowDestination.SOURCES.route) {
                    SourcesHubScreen(
                        nativeSources = uiState.nativeSources,
                        hasTmdbKey = uiState.preferences.hasTmdbApiKey,
                        savedWebsiteCount = uiState.websites.size,
                        scraperProviders = uiState.nativeScraperProviders,
                        disabledScraperIds = uiState.preferences.disabledScraperIds,
                        onToggleScraper = { id, enabled -> viewModel.setScraperEnabled(id, enabled) },
                        debridApiKeys = uiState.preferences.debridApiKeys,
                        preferredDebridProviderId = uiState.preferences.preferredDebridProviderId,
                        onSaveDebridKey = { id, key -> viewModel.saveDebridApiKey(id, key) },
                        onSelectPreferredDebrid = { id -> viewModel.setPreferredDebridProvider(id) },
                        pluginState = uiState.pluginState,
                        enabledPluginIds = uiState.preferences.enabledPluginIds,
                        onAddPluginRepository = { url -> viewModel.addPluginRepository(url) },
                        onRefreshPluginRepository = { url -> viewModel.refreshPluginRepository(url) },
                        onRemovePluginRepository = { url -> viewModel.removePluginRepository(url) },
                        onTogglePlugin = { id, enabled -> viewModel.setPluginEnabled(id, enabled) },
                        onAddAddonSource = { name, url -> viewModel.addAddonSource(name, url) },
                        onAddM3uSource = { name, url -> viewModel.addM3uSource(name, url) },
                        onDeleteNativeSource = { viewModel.deleteNativeSource(it) },
                        onProbeAddon = { source -> viewModel.probeAddonSource(source) },
                        onOpenWebsites = { navigateTo(StreamFlowDestination.LIBRARY) },
                        onRefreshCatalog = { viewModel.refreshNativeCatalog() },
                    )
                }
                composable(StreamFlowDestination.LIBRARY.route) {
                    TvWebsitesScreen(
                        websites = uiState.websites,
                        isOverlayCovered = hasAnyOverlay,
                        onOpenWebsite = openWebsite,
                        onShowWebsiteOptions = { selectedWebsiteForActions = it },
                        onAddWebsiteClick = {
                            editingWebsite = null
                            showAddEditDialog = true
                        },
                    )
                }
                composable(StreamFlowDestination.FAVORITES.route) {
                    TvFavoritesScreen(
                        favorites = uiState.favorites,
                        isOverlayCovered = hasAnyOverlay,
                        onOpenWebsite = openWebsite,
                        onShowWebsiteOptions = { selectedWebsiteForActions = it },
                        onBrowseWebsites = { navigateTo(StreamFlowDestination.LIBRARY) },
                    )
                }
                composable(StreamFlowDestination.HISTORY.route) {
                    TvHistoryScreen(
                        history = uiState.history,
                        isOverlayCovered = hasAnyOverlay,
                        onSelectHistoryEntry = { entry ->
                            val linkedSite = entry.websiteId?.let { id -> uiState.websites.find { it.id == id } }
                            activeBrowserRequest = BrowserLaunchRequest(
                                websiteId = entry.websiteId,
                                title = entry.title,
                                url = entry.url,
                                preferredUserAgent = linkedSite?.preferredUserAgent,
                                renderMode = linkedSite?.renderMode ?: com.streamflow.app.data.model.WebsiteRenderMode.LITE_WEB,
                            )
                        },
                        onRequestClearHistory = {
                            pendingConfirmation = PendingConfirmation.ClearHistory
                        },
                    )
                }
                composable(StreamFlowDestination.SETTINGS.route) {
                    TvSettingsScreen(
                        preferences = uiState.preferences,
                        websiteCount = uiState.websites.size,
                        historyCount = uiState.history.size,
                        onManageWebsites = { navigateTo(StreamFlowDestination.LIBRARY) },
                        onAddWebsite = {
                            editingWebsite = null
                            showAddEditDialog = true
                        },
                        onToggleUserAgent = { viewModel.toggleUserAgentMode() },
                        onToggleBlockPopups = { viewModel.toggleBlockPopups() },
                        onToggleClearCacheOnExit = { viewModel.toggleClearCacheOnExit() },
                        onToggleTvPerformanceMode = { viewModel.toggleTvPerformanceMode() },
                        onToggleLowRenderMode = { viewModel.toggleLowRenderMode() },
                        onToggleThemeMode = { viewModel.toggleThemeMode() },
                        onCycleDefaultQuality = { viewModel.cycleDefaultVideoQuality() },
                        onCyclePreferredAudio = { viewModel.cyclePreferredAudioLanguage() },
                        onCyclePreferredSubtitle = { viewModel.cyclePreferredSubtitleLanguage() },
                        onCycleSubtitleScale = { viewModel.cycleSubtitleTextScale() },
                        onCycleSubtitleStyle = { viewModel.cycleSubtitleStylePreset() },
                        onToggleAutoLaunchPlayer = { viewModel.toggleAutoLaunchNativePlayer() },
                        onRequestClearHistory = {
                            pendingConfirmation = PendingConfirmation.ClearHistory
                        },
                        onRequestClearCache = {
                            pendingConfirmation = PendingConfirmation.ClearCache
                        },
                        onRequestClearCookies = {
                            pendingConfirmation = PendingConfirmation.ClearCookies
                        },
                    )
                }
            }

        // Floating icon-only rail that expands smoothly over content when focused
        TvFloatingSidebar(
            currentRoute = currentRoute,
            quickSites = remember(uiState.websites) {
                val favs = uiState.websites.filter { it.isFavorite }
                (favs + uiState.websites.filterNot { it.isFavorite }).take(4)
            },
            onSelectDestination = navigateTo,
            onOpenWebsite = openWebsite,
            modifier = Modifier.fillMaxSize(),
        )
        }

        selectedNativeContent?.let { content ->
            val isSaved = uiState.watchlist.any { it.id == content.id }
            @Suppress("DEPRECATION")
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {}
                    .focusProperties {
                        enter = { if (isDetailsCovered) FocusRequester.Cancel else FocusRequester.Default }
                    },
            ) {
                NativeContentDetailsScreen(
                    content = content,
                    isInWatchlist = isSaved,
                    savedWebsites = uiState.websites,
                    isOnline = uiState.isOnline,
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
                                    activeBrowserRequest = BrowserLaunchRequest(
                                        websiteId = null,
                                        title = "${content.title} — Trailer",
                                        url = trailerUrl,
                                    )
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
                    onOpenWebsite = { site ->
                        viewModel.recordVisit(site)
                        activeBrowserRequest = BrowserLaunchRequest(
                            websiteId = site.id,
                            title = site.name,
                            url = site.url,
                            preferredUserAgent = site.preferredUserAgent,
                            renderMode = site.renderMode,
                        )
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
                uiState.websites.find { it.id == id }
            }
            Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) {}) {
                BrowserScreen(
                    request = currentBrowser,
                    preferences = uiState.preferences,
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
            Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) {}) {
                NativeVideoPlayerScreen(
                    title = launch.displayTitle,
                    stream = launch.stream,
                    preferences = uiState.preferences,
                    initialPositionMs = launch.resumePositionMs,
                    candidates = launch.candidates,
                    initialCandidateIndex = launch.initialCandidateIndex,
                    onProgressSaved = { posMs, durMs ->
                        viewModel.savePlaybackProgress(
                            websiteId = null,
                            title = launch.displayTitle,
                            pageUrl = launch.mediaKey,
                            streamUrl = launch.stream.url,
                            positionMs = posMs,
                            durationMs = durMs,
                        )
                    },
                    onClose = { activeDirectPlayback = null },
                )
            }
        }

        uiState.statusMessage?.let { message ->
            val toastShape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 28.dp)
                    .clip(toastShape)
                    .background(Color(0xFF1C1C21).copy(alpha = 0.94f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), toastShape)
                    .padding(horizontal = 20.dp, vertical = 11.dp),
            ) {
                Text(
                    text = message,
                    color = Color.White,
                    style = StreamFlowType.meta,
                )
            }
        }
    }

    selectedWebsiteForActions?.let { website ->
        TvWebsiteActionsDialog(
            website = website,
            onDismiss = { selectedWebsiteForActions = null },
            onOpen = {
                selectedWebsiteForActions = null
                openWebsite(website)
            },
            onToggleFavorite = {
                selectedWebsiteForActions = null
                viewModel.toggleFavorite(website)
            },
            onEdit = {
                selectedWebsiteForActions = null
                editingWebsite = website
                showAddEditDialog = true
            },
            onDelete = {
                selectedWebsiteForActions = null
                pendingConfirmation = PendingConfirmation.DeleteWebsite(website)
            },
        )
    }

    if (showAddEditDialog) {
        TvAddEditWebsiteDialog(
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
        is PendingConfirmation.DeleteWebsite -> {
            TvConfirmDialog(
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
        PendingConfirmation.ClearHistory -> {
            TvConfirmDialog(
                title = "Clear Browsing History?",
                message = "This will remove all locally recorded browsing history and Recently Visited entries.",
                confirmLabel = "Clear History",
                onConfirm = {
                    viewModel.clearHistory()
                    pendingConfirmation = null
                },
                onDismiss = { pendingConfirmation = null },
            )
        }
        PendingConfirmation.ClearCache -> {
            TvConfirmDialog(
                title = "Clear Cache?",
                message = "Removes cached favicons and temporary browser files to free storage.",
                confirmLabel = "Clear Cache",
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
        PendingConfirmation.ClearCookies -> {
            TvConfirmDialog(
                title = "Clear Website Data & Cookies?",
                message = "You will be signed out of streaming websites on this TV. Continue?",
                confirmLabel = "Clear Data",
                onConfirm = {
                    android.webkit.CookieManager.getInstance().apply {
                        removeAllCookies(null)
                        flush()
                    }
                    android.webkit.WebStorage.getInstance().deleteAllData()
                    viewModel.postStatusMessage("Website cookies & storage cleared")
                    pendingConfirmation = null
                },
                onDismiss = { pendingConfirmation = null },
            )
        }
        null -> Unit
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TvFloatingSidebar(
    currentRoute: String,
    quickSites: List<WebsiteItem>,
    onSelectDestination: (StreamFlowDestination) -> Unit,
    onOpenWebsite: (WebsiteItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isExpanded by remember { mutableStateOf(false) }
    val sidebarWidth by animateDpAsState(
        targetValue = if (isExpanded) 232.dp else 64.dp,
        animationSpec = spring(
            dampingRatio = 0.84f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "tvSidebarWidth",
    )
    val scrimAlpha by animateFloatAsState(
        targetValue = if (isExpanded) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
        label = "tvSidebarScrim",
    )
    // Smooth label reveal while the rail expands; labels ledger behind the spring.
    val labelAlpha by animateFloatAsState(
        targetValue = if (isExpanded) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
        label = "tvSidebarLabel",
    )

    val timeFormatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    var clockText by remember { mutableStateOf(timeFormatter.format(Date())) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            clockText = timeFormatter.format(Date())
        }
    }

    val sidebarShape = RoundedCornerShape(24.dp)
    val badgeColors = remember {
        listOf(
            Color(0xFF0A84FF),
            Color(0xFF5E5CE6),
            Color(0xFFFF9F0A),
            Color(0xFF30D158),
        )
    }

    Box(modifier = modifier) {
        // Soft dim over content while the rail is expanded, drawn without a blur for Mali-470.
        if (scrimAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = scrimAlpha }
                    .background(Color.Black.copy(alpha = 0.46f)),
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 14.dp, top = 16.dp, bottom = 16.dp)
                .width(sidebarWidth)
                .fillMaxHeight()
                .onFocusChanged { isExpanded = it.hasFocus }
                .graphicsLayer {
                    shadowElevation = if (isExpanded) 28.dp.toPx() else 12.dp.toPx()
                    shape = sidebarShape
                    clip = true
                }
                .clip(sidebarShape)
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color(0xFF28282E).copy(alpha = if (isExpanded) 0.98f else 0.92f),
                            0.45f to Color(0xFF1A1A1F).copy(alpha = if (isExpanded) 0.98f else 0.92f),
                            1f to Color(0xFF121216).copy(alpha = if (isExpanded) 0.99f else 0.94f),
                        ),
                    ),
                )
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = if (isExpanded) 0.18f else 0.10f),
                    shape = sidebarShape,
                )
                .padding(horizontal = if (isExpanded) 12.dp else 8.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState())
                .focusRestorer(),
            horizontalAlignment = if (isExpanded) Alignment.Start else Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Header row: compact mark when collapsed, brand + live clock when expanded
            if (labelAlpha > 0.01f) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = labelAlpha }
                        .padding(horizontal = 6.dp)
                        .padding(bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StreamFlowBrandHeader(
                        iconSize = 26.dp,
                        fontSize = 15.sp,
                    )
                    Text(
                        text = clockText,
                        color = Color.White.copy(alpha = 0.58f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
            if (labelAlpha < 0.99f) {
                Box(
                    modifier = Modifier
                        .graphicsLayer { alpha = 1f - labelAlpha }
                        .padding(bottom = 14.dp)
                        .size(30.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    StreamFlowBrandHeader(
                        iconSize = 26.dp,
                        fontSize = 0.sp,
                        showWordmark = false,
                    )
                }
            }

            // Primary navigation items
            StreamFlowDestination.entries.forEach { destination ->
                TvSidebarItem(
                    label = destination.label,
                    icon = destination.icon(),
                    selected = currentRoute == destination.route,
                    expanded = isExpanded,
                    labelAlpha = labelAlpha,
                    onClick = { onSelectDestination(destination) },
                )
            }

            if (quickSites.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (isExpanded) 6.dp else 8.dp)
                        .height(1.dp)
                        .background(Color.White.copy(alpha = 0.10f)),
                )
                if (labelAlpha > 0.01f) {
                    Text(
                        text = "Channels & Sites",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier
                            .graphicsLayer { alpha = labelAlpha }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
                }
                quickSites.forEachIndexed { idx, site ->
                    TvSidebarSiteItem(
                        name = site.name,
                        badgeColor = badgeColors[idx % badgeColors.size],
                        expanded = isExpanded,
                        labelAlpha = labelAlpha,
                        onClick = { onOpenWebsite(site) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvSidebarItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    expanded: Boolean,
    labelAlpha: Float,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val containerColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color(0xFFF2F2F7)
            selected -> Color.White.copy(alpha = 0.15f)
            else -> Color.Transparent
        },
        animationSpec = tween(160),
        label = "sidebarItemContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.Black
            selected -> Color.White
            else -> Color.White.copy(alpha = 0.80f)
        },
        animationSpec = tween(160),
        label = "sidebarItemContent",
    )
    val iconCircleColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.Black.copy(alpha = 0.08f)
            selected -> Color.White.copy(alpha = 0.14f)
            else -> Color.White.copy(alpha = 0.08f)
        },
        animationSpec = tween(160),
        label = "sidebarItemIconCircle",
    )

    Row(
        modifier = Modifier
            .then(if (expanded) Modifier.fillMaxWidth() else Modifier)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 14.dp,
                focusedScale = 1.03f,
                ringWidth = 0.dp,
            )
            .clip(RoundedCornerShape(14.dp))
            .background(containerColor)
            .tvClickable(onClick = onClick)
            .padding(horizontal = if (expanded) 10.dp else 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.spacedBy(12.dp) else Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(iconCircleColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
        }
        if (expanded && labelAlpha > 0.01f) {
            Text(
                text = label,
                color = contentColor,
                fontSize = 15.sp,
                fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = labelAlpha },
            )
        }
    }
}

@Composable
private fun TvSidebarSiteItem(
    name: String,
    badgeColor: Color,
    expanded: Boolean,
    labelAlpha: Float,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val containerColor by animateColorAsState(
        targetValue = if (isFocused) Color(0xFFF2F2F7) else Color.Transparent,
        animationSpec = tween(160),
        label = "sidebarSiteContainer",
    )
    val textColor by animateColorAsState(
        targetValue = if (isFocused) Color.Black else Color.White.copy(alpha = 0.82f),
        animationSpec = tween(160),
        label = "sidebarSiteText",
    )
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"

    Row(
        modifier = Modifier
            .then(if (expanded) Modifier.fillMaxWidth() else Modifier)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 14.dp,
                focusedScale = 1.03f,
                ringWidth = 0.dp,
            )
            .clip(RoundedCornerShape(14.dp))
            .background(containerColor)
            .tvClickable(onClick = onClick)
            .padding(horizontal = if (expanded) 10.dp else 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.spacedBy(12.dp) else Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(badgeColor),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initial,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        if (expanded && labelAlpha > 0.01f) {
            Text(
                text = name,
                color = textColor,
                fontSize = 14.sp,
                fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = labelAlpha },
            )
        }
    }
}

private fun StreamFlowDestination.icon(): ImageVector = when (this) {
    StreamFlowDestination.DISCOVER -> Icons.Filled.Explore
    StreamFlowDestination.LIBRARY -> Icons.Filled.Language
    StreamFlowDestination.SOURCES -> Icons.Filled.Extension
    StreamFlowDestination.FAVORITES -> Icons.Filled.Favorite
    StreamFlowDestination.HISTORY -> Icons.Filled.History
    StreamFlowDestination.SETTINGS -> Icons.Filled.Settings
}
