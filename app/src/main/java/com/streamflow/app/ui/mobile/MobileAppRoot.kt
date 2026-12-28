package com.streamflow.app.ui.mobile

import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
import com.streamflow.app.player.NativeVideoPlayerScreen
import com.streamflow.app.ui.discover.NativeContentDetailsScreen
import com.streamflow.app.ui.discover.NativeDiscoverScreen
import com.streamflow.app.ui.sources.SourcesHubScreen
import com.streamflow.app.ui.theme.StreamFlowColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private sealed class MobilePendingConfirmation {
    data class DeleteWebsite(val website: WebsiteItem) : MobilePendingConfirmation()
    data object ClearHistory : MobilePendingConfirmation()
    data object ClearCache : MobilePendingConfirmation()
    data object ClearCookies : MobilePendingConfirmation()
}

@OptIn(ExperimentalCoilApi::class)
@Composable
fun MobileAppRoot() {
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
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var activeBrowserRequest by remember { mutableStateOf<BrowserLaunchRequest?>(null) }
    var selectedNativeContent by remember { mutableStateOf<StreamContent?>(null) }
    var activeDirectPlayback by remember { mutableStateOf<DirectPlaybackLaunch?>(null) }
    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingWebsite by remember { mutableStateOf<WebsiteItem?>(null) }
    var pendingConfirmation by remember { mutableStateOf<MobilePendingConfirmation?>(null) }

    LaunchedEffect(uiState.statusMessage) {
        val message = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearStatusMessage()
    }

    activeDirectPlayback?.let { launch ->
        NativeVideoPlayerScreen(
            title = launch.content.title,
            stream = launch.stream,
            preferences = uiState.preferences,
            initialPositionMs = launch.resumePositionMs,
            candidates = launch.candidates,
            initialCandidateIndex = launch.initialCandidateIndex,
            onProgressSaved = { posMs, durMs ->
                viewModel.savePlaybackProgress(
                    websiteId = null,
                    title = launch.content.title,
                    pageUrl = launch.stream.url,
                    streamUrl = launch.stream.url,
                    positionMs = posMs,
                    durationMs = durMs,
                )
            },
            onClose = { activeDirectPlayback = null },
        )
        return
    }

    // BrowserScreen must render ABOVE NativeContentDetailsScreen so launching an embed
    // player opens immediately and pressing Back returns cleanly to the movie details screen.
    val currentBrowser = activeBrowserRequest
    if (currentBrowser != null) {
        val linkedWebsite = currentBrowser.websiteId?.let { id ->
            uiState.websites.find { it.id == id }
        }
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
        return
    }

    selectedNativeContent?.let { content ->
        val isSaved = uiState.watchlist.any { it.id == content.id }
        NativeContentDetailsScreen(
            content = content,
            isInWatchlist = isSaved,
            savedWebsites = uiState.websites,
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
            onPlayQueue = { rawCandidates, preferred ->
                try {
                    val (res, orderedQueue) = viewModel.resolveQueuePlayback(content, rawCandidates, preferred)
                    when (res) {
                        is PlaybackResult.NativeStream -> {
                            activeDirectPlayback = DirectPlaybackLaunch(
                                content = content,
                                stream = res.stream,
                                candidates = orderedQueue,
                                initialCandidateIndex = 0,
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
            },
            onResolveStreams = { item, season, episode ->
                viewModel.resolveStreamsForContent(item, season, episode)
            },
            onWatchTrailer = {
                scope.launch {
                    try {
                        val trailerUrl = viewModel.fetchTrailerUrl(content)
                        if (trailerUrl != null) {
                            selectedNativeContent = null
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
                selectedNativeContent = null
                navController.navigate(StreamFlowDestination.SOURCES.route) {
                    popUpTo(StreamFlowDestination.DISCOVER.route) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            onOpenWebsite = { site ->
                selectedNativeContent = null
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
            onBack = { selectedNativeContent = null },
        )
        return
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

    Scaffold(
        containerColor = StreamFlowColors.Background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            val mobileBottomDestinations = listOf(
                StreamFlowDestination.DISCOVER,
                StreamFlowDestination.LIBRARY,
                StreamFlowDestination.SOURCES,
                StreamFlowDestination.HISTORY,
                StreamFlowDestination.SETTINGS,
            )
            NavigationBar(
                containerColor = StreamFlowColors.Surface,
                tonalElevation = 0.dp,
            ) {
                mobileBottomDestinations.forEach { destination ->
                    NavigationBarItem(
                        selected = currentRoute == destination.route,
                        onClick = { navigateTo(destination) },
                        icon = {
                            Icon(
                                imageVector = destination.icon(),
                                contentDescription = destination.label,
                            )
                        },
                        label = { Text(destination.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = Color.White,
                            indicatorColor = Color.White.copy(alpha = 0.14f),
                            unselectedIconColor = StreamFlowColors.Muted,
                            unselectedTextColor = StreamFlowColors.Muted,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = StreamFlowDestination.DISCOVER.route,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding),
        ) {
            composable(StreamFlowDestination.DISCOVER.route) {
                NativeDiscoverScreen(
                    catalog = uiState.nativeCatalog,
                    watchlist = uiState.watchlist,
                    continueWatching = uiState.continueWatching,
                    hasTmdbKey = uiState.preferences.hasTmdbApiKey,
                    isLoading = uiState.isLoadingCatalog,
                    catalogError = uiState.catalogError,
                    onSelectContent = { selectedNativeContent = it },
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
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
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
                MobileWebsitesScreen(
                    websites = uiState.websites,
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
                    favorites = uiState.favorites,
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
                    history = uiState.history,
                    onOpenHistoryEntry = { entry ->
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
                        pendingConfirmation = MobilePendingConfirmation.ClearHistory
                    },
                )
            }
            composable(StreamFlowDestination.SETTINGS.route) {
                MobileSettingsScreen(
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
                    onToggleLowRenderMode = { viewModel.toggleLowRenderMode() },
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
                )
            }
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

private fun StreamFlowDestination.icon(): ImageVector = when (this) {
    StreamFlowDestination.DISCOVER -> Icons.Filled.Explore
    StreamFlowDestination.LIBRARY -> Icons.Filled.Language
    StreamFlowDestination.SOURCES -> Icons.Filled.Extension
    StreamFlowDestination.FAVORITES -> Icons.Filled.Favorite
    StreamFlowDestination.HISTORY -> Icons.Filled.History
    StreamFlowDestination.SETTINGS -> Icons.Filled.Settings
}
