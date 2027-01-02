package com.streamflow.app.ui.tv

import androidx.activity.compose.BackHandler
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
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
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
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
import com.streamflow.app.ui.components.AppleTvEaseOut
import com.streamflow.app.ui.components.StreamFlowBrandHeader
import com.streamflow.app.ui.components.pressFeedback
import com.streamflow.app.ui.discover.NativeContentDetailsScreen
import com.streamflow.app.ui.discover.NativeDiscoverScreen
import com.streamflow.app.ui.search.SearchScreen
import com.streamflow.app.ui.sources.SourcesHubScreen
import com.streamflow.app.ui.theme.LocalScreenTransitionsEnabled
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import com.streamflow.app.ui.theme.resolveScreenTransitionsEnabled
import com.streamflow.app.ui.theme.screenEnterTransition
import com.streamflow.app.ui.theme.screenExitTransition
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
fun TvAppRoot(updateDialogSignal: Int = 0) {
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
    var selectedWebsiteForActions by remember { mutableStateOf<WebsiteItem?>(null) }
    var showAddEditDialog by remember { mutableStateOf(false) }
    var editingWebsite by remember { mutableStateOf<WebsiteItem?>(null) }
    var pendingConfirmation by remember { mutableStateOf<PendingConfirmation?>(null) }

    LaunchedEffect(statusMessage) {
        if (statusMessage != null) {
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
    val transitionsEnabled = remember(context, preferences.screenTransitions) {
        resolveScreenTransitionsEnabled(context, preferences.screenTransitions)
    }
    val liveCandidates by viewModel.livePlaybackCandidates.collectAsStateWithLifecycle()
    val isResolvingMoreSources by viewModel.isResolvingMoreSources.collectAsStateWithLifecycle()
    val liveBetterSourceNotice by viewModel.liveBetterSourceNotice.collectAsStateWithLifecycle()

    // Full-bleed edge-to-edge layout on TV (matching Apple TV 1.jpg/2.jpg):
    // Discover stretches corner-to-corner behind a minimal translucent rail that expands into the Apple TV drawer.
    val tvSafeHorizontal = 10.dp
    val tvSafeVertical = 12.dp
    val sidebarCollapsedWidth = 44.dp
    val contentStartInset = tvSafeHorizontal + sidebarCollapsedWidth + 12.dp
    val sidebarDestinations = StreamFlowDestination.tvSidebarItems
    var isSidebarOpen by remember { mutableStateOf(false) }
    var sidebarFocusIndex by remember {
        mutableIntStateOf(
            sidebarDestinations.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0),
        )
    }
    var exitSidebarSignal by remember { mutableIntStateOf(0) }
    var consumeSidebarConfirmKeyUp by remember { mutableStateOf(false) }
    var consumeSidebarBackKeyUp by remember { mutableStateOf(false) }
    val contentAreaRequester = remember { FocusRequester() }
    var sidebarHintVisible by remember { mutableStateOf(false) }
    val dismissSidebarHint = {
        sidebarHintVisible = false
        viewModel.markSidebarHintShown()
    }
    val openSidebar: () -> Unit = {
        if (!hasAnyOverlay && !isSidebarOpen) {
            sidebarFocusIndex = sidebarDestinations
                .indexOfFirst { it.route == currentRoute }
                .coerceAtLeast(0)
            isSidebarOpen = true
            dismissSidebarHint()
        }
    }
    val closeSidebarToContent: () -> Unit = {
        isSidebarOpen = false
        exitSidebarSignal += 1
        scope.launch {
            delay(60L)
            if (currentRoute != StreamFlowDestination.DISCOVER.route) {
                runCatching { contentAreaRequester.requestFocus() }
            }
        }
    }
    val selectSidebarDestination: (StreamFlowDestination) -> Unit = { destination ->
        isSidebarOpen = false
        if (currentRoute != destination.route) {
            navigateTo(destination)
            scope.launch {
                delay(80L)
                if (destination != StreamFlowDestination.DISCOVER) {
                    runCatching { contentAreaRequester.requestFocus() }
                }
            }
        } else {
            exitSidebarSignal += 1
        }
    }
    LaunchedEffect(hasAnyOverlay) {
        if (hasAnyOverlay && isSidebarOpen) {
            isSidebarOpen = false
        }
    }
    BackHandler(enabled = isSidebarOpen && !hasAnyOverlay) {
        closeSidebarToContent()
    }
    LaunchedEffect(preferences.sidebarHintShown, currentRoute, hasAnyOverlay) {
        if (!preferences.sidebarHintShown &&
            currentRoute == StreamFlowDestination.DISCOVER.route &&
            !hasAnyOverlay
        ) {
            sidebarHintVisible = true
            delay(7_000L)
            if (sidebarHintVisible) dismissSidebarHint()
        } else if (preferences.sidebarHintShown) {
            sidebarHintVisible = false
        }
    }

    // Keep base NavHost & Details mounted underneath overlays so scroll offsets and exact card focus are preserved on Back.
    CompositionLocalProvider(LocalScreenTransitionsEnabled provides transitionsEnabled) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamFlowColors.Background)
            .onPreviewKeyEvent { keyEvent ->
                val code = keyEvent.nativeKeyEvent.keyCode
                val isConfirmKey = code == KeyEvent.KEYCODE_DPAD_CENTER ||
                    code == KeyEvent.KEYCODE_ENTER ||
                    code == KeyEvent.KEYCODE_NUMPAD_ENTER
                // Selecting a sidebar row or pressing Back closes the sidebar on KeyDown; swallow
                // the matching KeyUp so the underlying screen / back dispatcher never also fires.
                if (!isSidebarOpen && consumeSidebarConfirmKeyUp && keyEvent.type == KeyEventType.KeyUp && isConfirmKey) {
                    consumeSidebarConfirmKeyUp = false
                    return@onPreviewKeyEvent true
                }
                if (!isSidebarOpen && consumeSidebarBackKeyUp && keyEvent.type == KeyEventType.KeyUp && code == KeyEvent.KEYCODE_BACK) {
                    consumeSidebarBackKeyUp = false
                    return@onPreviewKeyEvent true
                }
                if (!isSidebarOpen && (consumeSidebarConfirmKeyUp || consumeSidebarBackKeyUp) && keyEvent.type == KeyEventType.KeyDown && keyEvent.nativeKeyEvent.repeatCount == 0) {
                    if (!isConfirmKey) consumeSidebarConfirmKeyUp = false
                    if (code != KeyEvent.KEYCODE_BACK) consumeSidebarBackKeyUp = false
                }
                if (!isSidebarOpen || hasAnyOverlay) return@onPreviewKeyEvent false
                val isNavKey = code == KeyEvent.KEYCODE_DPAD_UP ||
                    code == KeyEvent.KEYCODE_DPAD_DOWN ||
                    code == KeyEvent.KEYCODE_DPAD_LEFT ||
                    code == KeyEvent.KEYCODE_DPAD_RIGHT ||
                    code == KeyEvent.KEYCODE_DPAD_CENTER ||
                    code == KeyEvent.KEYCODE_ENTER ||
                    code == KeyEvent.KEYCODE_NUMPAD_ENTER ||
                    code == KeyEvent.KEYCODE_BACK
                if (!isNavKey) return@onPreviewKeyEvent false
                if (keyEvent.type == KeyEventType.KeyDown) {
                    when (code) {
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            sidebarFocusIndex = (sidebarFocusIndex + 1).coerceAtMost(sidebarDestinations.lastIndex)
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            sidebarFocusIndex = (sidebarFocusIndex - 1).coerceAtLeast(0)
                        }
                        KeyEvent.KEYCODE_BACK -> {
                            consumeSidebarBackKeyUp = true
                            closeSidebarToContent()
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            closeSidebarToContent()
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            consumeSidebarConfirmKeyUp = true
                            selectSidebarDestination(sidebarDestinations[sidebarFocusIndex])
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> Unit
                    }
                }
                true
            },
    ) {
        @Suppress("DEPRECATION")
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        !isSidebarOpen &&
                        !hasAnyOverlay &&
                        keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    ) {
                        openSidebar()
                        true
                    } else {
                        false
                    }
                }
                .focusProperties {
                    enter = { if (hasAnyOverlay) FocusRequester.Cancel else FocusRequester.Default }
                },
        ) {
    val onSelectDiscoverContent: (StreamContent) -> Unit = remember(context) {
        { item ->
            val cachedArt = com.streamflow.app.integrations.providers.TmdbCatalogClient.getCachedDetailsArtwork(item)
            com.streamflow.app.ui.discover.prefetchOfficialTitleLogo(
                context,
                cachedArt?.logoUrl ?: com.streamflow.app.integrations.providers.TmdbCatalogClient.metahubLogoUrl(item.imdbId),
            )
            com.streamflow.app.ui.discover.prefetchDetailsHeroImage(
                context = context,
                imageUrl = cachedArt?.heroBackdropUrl,
                isTv = true,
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

    NavHost(
            navController = navController,
            startDestination = StreamFlowDestination.DISCOVER.route,
            enterTransition = { screenEnterTransition(transitionsEnabled) },
            exitTransition = { screenExitTransition(transitionsEnabled) },
            popEnterTransition = { screenEnterTransition(transitionsEnabled) },
            popExitTransition = { screenExitTransition(transitionsEnabled) },
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .focusRequester(contentAreaRequester),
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
                        restoreFocusSignal = exitSidebarSignal,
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
                        canAutoFocusSearch = !isSidebarOpen && !hasAnyOverlay,
                        isOverlayCovered = hasAnyOverlay,
                        onRequestOpenSidebar = openSidebar,
                        modifier = Modifier.padding(start = contentStartInset, end = 20.dp, top = tvSafeVertical),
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
                        modifier = Modifier.padding(start = contentStartInset, end = 20.dp, top = tvSafeVertical),
                    )
                }
                composable(StreamFlowDestination.LIBRARY.route) {
                    TvWebsitesScreen(
                        websites = websites,
                        isOverlayCovered = hasAnyOverlay,
                        onOpenWebsite = openWebsite,
                        onShowWebsiteOptions = { selectedWebsiteForActions = it },
                        onAddWebsiteClick = {
                            editingWebsite = null
                            showAddEditDialog = true
                        },
                        modifier = Modifier.padding(start = contentStartInset, end = 20.dp, top = tvSafeVertical),
                    )
                }
                composable(StreamFlowDestination.FAVORITES.route) {
                    TvFavoritesScreen(
                        favorites = favorites,
                        isOverlayCovered = hasAnyOverlay,
                        onOpenWebsite = openWebsite,
                        onShowWebsiteOptions = { selectedWebsiteForActions = it },
                        onBrowseWebsites = { navigateTo(StreamFlowDestination.LIBRARY) },
                        modifier = Modifier.padding(start = contentStartInset, end = 20.dp, top = tvSafeVertical),
                    )
                }
                composable(StreamFlowDestination.HISTORY.route) {
                    TvHistoryScreen(
                        history = history,
                        isOverlayCovered = hasAnyOverlay,
                        onSelectHistoryEntry = { entry ->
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
                            pendingConfirmation = PendingConfirmation.ClearHistory
                        },
                        modifier = Modifier.padding(start = contentStartInset, end = 20.dp, top = tvSafeVertical),
                    )
                }
                composable(StreamFlowDestination.SETTINGS.route) {
                    TvSettingsScreen(
                        preferences = preferences,
                        websiteCount = websites.size,
                        historyCount = history.size,
                        modifier = Modifier.padding(start = contentStartInset, end = 20.dp, top = tvSafeVertical),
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
                        onToggleScreenTransitions = { viewModel.toggleScreenTransitions() },
                        onCyclePerformanceProfile = { viewModel.cyclePerformanceProfile() },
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

        // Floating AMOLED Black Glass rail driven by a deterministic key state machine:
        // Left opens; Up/Down moves freely across all 6 items; OK opens the tab; Right/Back closes without switching.
        TvFloatingSidebar(
            destinations = sidebarDestinations,
            currentRoute = currentRoute,
            isOpen = isSidebarOpen && !hasAnyOverlay,
            focusedIndex = sidebarFocusIndex,
            hasUpdateAvailable = availableUpdate != null || isUpdateReadyToInstall,
            onOpen = openSidebar,
            onDismiss = closeSidebarToContent,
            onSelectDestination = selectSidebarDestination,
            safeStartPadding = tvSafeHorizontal,
            safeVerticalPadding = tvSafeVertical,
            collapsedWidth = sidebarCollapsedWidth,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        )
        if (sidebarHintVisible && !hasAnyOverlay) {
            val hintShape = RoundedCornerShape(50)
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 78.dp)
                    .clip(hintShape)
                    .background(Color(0xFF1C1C21).copy(alpha = 0.94f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), hintShape)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "\u25C0",
                    color = StreamFlowColors.Primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Press Left to open the menu",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        }

        selectedNativeContent?.let { content ->
            val isSaved = watchlist.any { it.id == content.id }
            @Suppress("DEPRECATION")
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    }
                    .focusProperties {
                        enter = { if (isDetailsCovered) FocusRequester.Cancel else FocusRequester.Default }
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

@Composable
private fun TvFloatingSidebar(
    destinations: List<StreamFlowDestination>,
    currentRoute: String,
    isOpen: Boolean,
    focusedIndex: Int,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    onSelectDestination: (StreamFlowDestination) -> Unit,
    modifier: Modifier = Modifier,
    hasUpdateAvailable: Boolean = false,
    safeStartPadding: androidx.compose.ui.unit.Dp = 10.dp,
    safeVerticalPadding: androidx.compose.ui.unit.Dp = 12.dp,
    collapsedWidth: androidx.compose.ui.unit.Dp = 52.dp,
) {
    val sidebarWidth = if (isOpen) 232.dp else collapsedWidth
    val openAnim = remember { Animatable(if (isOpen) 1f else 0f) }
    LaunchedEffect(isOpen) {
        if (isOpen) {
            openAnim.snapTo(0f)
            openAnim.animateTo(1f, tween(durationMillis = 145, easing = AppleTvEaseOut))
        } else {
            openAnim.snapTo(0f)
        }
    }

    val timeFormatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    var clockText by remember { mutableStateOf(timeFormatter.format(Date())) }
    LaunchedEffect(isOpen) {
        if (!isOpen) return@LaunchedEffect
        clockText = timeFormatter.format(Date())
        while (true) {
            delay(30_000L)
            clockText = timeFormatter.format(Date())
        }
    }

    val sidebarShape = remember { RoundedCornerShape(26.dp) }
    val scrimInteraction = remember { MutableInteractionSource() }

    Box(modifier = modifier) {
        // Static scrim avoids redrawing a full-screen 1080p rect every animation frame on Mali-470.
        if (isOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(color = Color.Black, alpha = 0.56f) }
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }
        // Pivot expansion directly around the active/focused sidebar option beside the collapsed rail.
        val focusedPivotY = if (destinations.isNotEmpty()) {
            ((focusedIndex + 1f) / (destinations.size + 1.2f)).coerceIn(0.18f, 0.88f)
        } else {
            0.5f
        }
        Column(
            modifier = Modifier
                // Keep BOTH collapsed & expanded states anchored at CenterStart so icons never jump vertically!
                .align(Alignment.CenterStart)
                .padding(start = safeStartPadding, top = safeVerticalPadding, bottom = safeVerticalPadding)
                .graphicsLayer {
                    if (isOpen) {
                        val p = openAnim.value
                        val s = 0.94f + 0.06f * p
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0f, focusedPivotY)
                    } else {
                        scaleX = 1f
                        scaleY = 1f
                    }
                }
                .width(sidebarWidth)
                .wrapContentHeight()
                .clip(sidebarShape)
                // Deep AMOLED black glass drawer — cleaner contrast and zero visual haze on TV panels.
                .background(if (isOpen) Color(0xFF020204).copy(alpha = 0.96f) else Color(0xFF000000).copy(alpha = 0.88f))
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = if (isOpen) 0.10f else 0.08f),
                    shape = sidebarShape,
                )
                .focusProperties { canFocus = false }
                .padding(horizontal = if (isOpen) 10.dp else 4.dp, vertical = if (isOpen) 14.dp else 8.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(if (isOpen) 4.dp else 3.dp, Alignment.CenterVertically),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isOpen) 38.dp else 30.dp)
                    .padding(horizontal = if (isOpen) 8.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (isOpen) Arrangement.SpaceBetween else Arrangement.Center,
            ) {
                StreamFlowBrandHeader(
                    iconSize = if (isOpen) 26.dp else 20.dp,
                    fontSize = 14.sp,
                    showWordmark = isOpen,
                )
                if (isOpen) {
                    Text(
                        text = clockText,
                        color = Color.White.copy(alpha = 0.56f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }

            if (isOpen) {
                Spacer(modifier = Modifier.height(4.dp))
            }

            val sidebarTransitionsEnabled = LocalScreenTransitionsEnabled.current
            val itemOffsetsY = remember(destinations.size) { mutableStateListOf<Float>().apply { repeat(destinations.size) { add(Float.NaN) } } }
            val targetOffsetY = itemOffsetsY.getOrNull(focusedIndex)?.takeIf { !it.isNaN() } ?: 0f
            val hasMeasuredTarget = !((itemOffsetsY.getOrNull(focusedIndex) ?: Float.NaN).isNaN())
            val slidingOffsetYState = animateFloatAsState(
                targetValue = targetOffsetY,
                animationSpec = if (sidebarTransitionsEnabled && isOpen) {
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
                } else {
                    tween(0)
                },
                label = "tvSidebarHighlightY",
            )
            val useSlidingHighlight = isOpen && hasMeasuredTarget && sidebarTransitionsEnabled

            Box(modifier = Modifier.fillMaxWidth()) {
                if (useSlidingHighlight) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .graphicsLayer { translationY = slidingOffsetYState.value }
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFF2F2F7)),
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(if (isOpen) 4.dp else 3.dp),
                ) {
                    destinations.forEachIndexed { idx, destination ->
                        if (isOpen && destination == StreamFlowDestination.SETTINGS && idx > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .height(1.dp)
                                    .background(Color.White.copy(alpha = 0.10f)),
                            )
                        }
                        TvSidebarItem(
                            label = destination.label,
                            icon = destination.icon(),
                            selected = currentRoute == destination.route,
                            highlighted = isOpen && idx == focusedIndex,
                            drawOwnHighlight = !useSlidingHighlight,
                            expanded = isOpen,
                            showBadgeDot = hasUpdateAvailable && destination == StreamFlowDestination.SETTINGS,
                            onClick = {
                                if (isOpen) onSelectDestination(destination) else onOpen()
                            },
                            modifier = Modifier.onGloballyPositioned { coords ->
                                val y = coords.positionInParent().y
                                if (idx < itemOffsetsY.size && (itemOffsetsY[idx].isNaN() || kotlin.math.abs(itemOffsetsY[idx] - y) > 0.5f)) {
                                    itemOffsetsY[idx] = y
                                }
                            },
                        )
                    }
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
    highlighted: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    drawOwnHighlight: Boolean = true,
    showBadgeDot: Boolean = false,
) {
    val containerColor = when {
        highlighted && drawOwnHighlight -> Color(0xFFF2F2F7)
        highlighted -> Color.Transparent
        selected -> Color.White.copy(alpha = 0.16f)
        else -> Color.Transparent
    }
    val contentColor = when {
        highlighted -> Color.Black
        selected -> Color.White
        else -> Color.White.copy(alpha = 0.80f)
    }
    val iconCircleColor = when {
        highlighted -> Color.Black.copy(alpha = 0.08f)
        selected -> Color.White.copy(alpha = 0.14f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val rowShape = RoundedCornerShape(12.dp)
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .pressFeedback(interactionSource = interactionSource, pressedScale = 0.96f)
            .clip(rowShape)
            .background(containerColor)
            .focusProperties { canFocus = false }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(modifier = Modifier.size(26.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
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
            if (showBadgeDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(StreamFlowColors.Primary),
                )
            }
        }
        if (expanded) {
            Text(
                text = label,
                color = contentColor,
                fontSize = 15.sp,
                fontWeight = if (selected || highlighted) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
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
