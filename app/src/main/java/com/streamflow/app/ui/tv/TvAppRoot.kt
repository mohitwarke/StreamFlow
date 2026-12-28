package com.streamflow.app.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.streamflow.app.playback.PlaybackResult
import com.streamflow.app.player.NativeVideoPlayerScreen
import com.streamflow.app.ui.components.StreamFlowBrandHeader
import com.streamflow.app.ui.discover.NativeContentDetailsScreen
import com.streamflow.app.ui.discover.NativeDiscoverScreen
import com.streamflow.app.ui.sources.SourcesHubScreen
import com.streamflow.app.ui.theme.StreamFlowColors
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
    var selectedNativeContent by remember { mutableStateOf<StreamContent?>(null) }
    var activeDirectPlayback by remember { mutableStateOf<Pair<StreamContent, DetectedMediaStream>?>(null) }
    var directPlaybackResumeMs by remember { mutableLongStateOf(0L) }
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

    activeDirectPlayback?.let { (content, stream) ->
        NativeVideoPlayerScreen(
            title = content.title,
            stream = stream,
            preferences = uiState.preferences,
            initialPositionMs = directPlaybackResumeMs,
            onProgressSaved = { posMs, durMs ->
                viewModel.savePlaybackProgress(
                    websiteId = null,
                    title = content.title,
                    pageUrl = stream.url,
                    streamUrl = stream.url,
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
                                directPlaybackResumeMs = res.resumePositionMs
                                activeDirectPlayback = content to res.stream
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
                                directPlaybackResumeMs = res.resumePositionMs
                                activeDirectPlayback = content to res.stream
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
                                directPlaybackResumeMs = res.resumePositionMs
                                activeDirectPlayback = content to res.stream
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamFlowColors.Background),
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            TvNavigationRail(
                currentRoute = currentRoute,
                onSelectDestination = navigateTo,
            )

            NavHost(
                navController = navController,
                startDestination = StreamFlowDestination.DISCOVER.route,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 36.dp, vertical = 28.dp),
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
                                directPlaybackResumeMs = item.positionMs
                                val pseudo = StreamContent(
                                    id = item.mediaKey,
                                    title = item.title,
                                    sourceId = "continue",
                                    sourceName = "Continue Watching",
                                    streamUrl = item.streamUrl,
                                )
                                activeDirectPlayback = pseudo to DetectedMediaStream(
                                    url = item.streamUrl,
                                    refererUrl = null,
                                    originUrl = null,
                                    cookieHeader = null,
                                    userAgent = BrowserPolicy.userAgentFor(uiState.preferences.userAgentMode),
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
                        onOpenWebsite = openWebsite,
                        onShowWebsiteOptions = { selectedWebsiteForActions = it },
                        onBrowseWebsites = { navigateTo(StreamFlowDestination.LIBRARY) },
                    )
                }
                composable(StreamFlowDestination.HISTORY.route) {
                    TvHistoryScreen(
                        history = uiState.history,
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
        }

        uiState.statusMessage?.let { message ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 24.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StreamFlowColors.SurfaceVariant)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = message,
                    color = StreamFlowColors.OnBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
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
private fun TvNavigationRail(
    currentRoute: String,
    onSelectDestination: (StreamFlowDestination) -> Unit,
) {
    Column(
        modifier = Modifier
            .width(210.dp)
            .fillMaxHeight()
            .background(StreamFlowColors.Surface)
            .padding(horizontal = 16.dp, vertical = 28.dp)
            .focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StreamFlowBrandHeader(
            iconSize = 36.dp,
            fontSize = 21.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))

        StreamFlowDestination.entries.forEach { destination ->
            val selected = currentRoute == destination.route
            Surface(
                onClick = { onSelectDestination(destination) },
                modifier = Modifier.fillMaxWidth(),
                shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (selected) StreamFlowColors.SurfaceVariant else StreamFlowColors.Surface,
                    focusedContainerColor = StreamFlowColors.Primary,
                    contentColor = if (selected) StreamFlowColors.Primary else StreamFlowColors.OnSurface,
                    focusedContentColor = StreamFlowColors.OnPrimary,
                ),
                border = ClickableSurfaceDefaults.border(
                    focusedBorder = Border(
                        border = BorderStroke(2.dp, StreamFlowColors.FocusBorder),
                        shape = RoundedCornerShape(12.dp),
                    ),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = destination.icon(),
                        contentDescription = destination.label,
                    )
                    Text(
                        text = destination.label,
                        fontSize = 16.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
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
