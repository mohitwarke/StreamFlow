package com.streamflow.app.ui.discover

import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.request.ImageRequest
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.data.repository.NativeCatalogLoadResult
import com.streamflow.app.feature.home.RecommendationsState
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.providers.TmdbCatalogClient
import com.streamflow.app.integrations.providers.TmdbDetailsArtwork
import com.streamflow.app.ui.components.AppleTvEaseOut
import com.streamflow.app.ui.components.OfflineStatusBanner
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val PosterAspectRatio = 2f / 3f
private const val PrefetchPostersPerRow = 8
private const val PrefetchRowsEachSide = 1
private const val MaxTrackedPrefetchKeys = 240

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
fun NativeDiscoverScreen(
    catalog: List<StreamContent>,
    watchlist: List<StreamContent>,
    continueWatching: List<PlaybackProgress>,
    hasTmdbKey: Boolean,
    isLoading: Boolean,
    modifier: Modifier = Modifier,
    catalogError: String? = null,
    onSelectContent: (StreamContent) -> Unit,
    onResumeContinueWatching: (PlaybackProgress) -> Unit,
    onRemoveContinueWatching: (PlaybackProgress) -> Unit,
    onRefresh: () -> Unit,
    onSearchTmdb: suspend (String) -> List<StreamContent>,
    isOnline: Boolean = true,
    isOverlayCovered: Boolean = false,
    searchHistory: List<String> = emptyList(),
    onSaveSearchQuery: (String) -> Unit = {},
    onRemoveSearchQuery: (String) -> Unit = {},
    onClearSearchHistory: () -> Unit = {},
    onLoadCategory: suspend (String) -> List<StreamContent> = { emptyList() },
    onLoadCategoryResult: (suspend (String, ContentType?, Int) -> NativeCatalogLoadResult)? = null,
    onLoadHeroArtwork: (suspend (StreamContent) -> TmdbDetailsArtwork?)? = null,
    recommendations: RecommendationsState = RecommendationsState(),
    onAutoRefresh: () -> Unit = onRefresh,
    onOpenSearch: (() -> Unit)? = null,
    restoreFocusSignal: Int = 0,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var selectedFilterName by rememberSaveable { mutableStateOf(DiscoverFilter.ALL.name) }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var tmdbSearchResults by remember { mutableStateOf<List<StreamContent>>(emptyList()) }
    var isSearchingTmdb by remember { mutableStateOf(false) }
    var remoteCategoryItems by remember { mutableStateOf<List<StreamContent>>(emptyList()) }
    var categoryError by remember { mutableStateOf<String?>(null) }
    var categoryRetryNonce by remember { mutableIntStateOf(0) }
    var categoryRequestToken by remember { mutableLongStateOf(0L) }
    var isLoadingCategory by remember { mutableStateOf(false) }
    var isLoadingMoreCategory by remember { mutableStateOf(false) }
    var categoryCurrentPage by remember { mutableIntStateOf(1) }
    var categoryTotalPages by remember { mutableIntStateOf(1) }
    val categoryCache = remember { mutableMapOf<String, NativeCatalogLoadResult>() }
    val uiScope = rememberCoroutineScope()

    val selectedFilter = DiscoverFilter.entries.find { it.name == selectedFilterName } ?: DiscoverFilter.ALL
    val formFactor = LocalDeviceFormFactor.current
    val isTv = formFactor == DeviceFormFactor.TV

    val outerListState = rememberLazyListState()
    val initialFocusRequester = remember { FocusRequester() }
    val filterFocusRequester = remember { FocusRequester() }
    val heroPlayFocusRequester = remember { FocusRequester() }
    val searchFocusRequester = remember { FocusRequester() }
    var hasRequestedInitialFocus by rememberSaveable { mutableStateOf(false) }
    // Plain non-State holder so updating focus on D-pad moves triggers ZERO recompositions.
    // `openedKey` is frozen when launching Details/Player so transient Compose auto-focus on Back
    // can never overwrite the card we need to restore focus to.
    val focusMemory = remember {
        object {
            var key: String? = null
            var openedKey: String? = null
            var isRestoring: Boolean = false
            var firstRowFirstKey: String? = null
        }
    }
    val cardFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val genreFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var wasOverlayCovered by remember { mutableStateOf(false) }

    val latestIsOverlayCovered by androidx.compose.runtime.rememberUpdatedState(isOverlayCovered)
    fun recordFocus(key: String) {
        if (!latestIsOverlayCovered && !focusMemory.isRestoring) {
            focusMemory.key = key
        }
    }

    fun captureOpenKey(key: String) {
        focusMemory.key = key
        focusMemory.openedKey = key
    }

    // Saved home position/focus so Back from a category returns to the exact genre card clicked.
    var savedHomeIndex by remember { mutableIntStateOf(0) }
    var savedHomeOffset by remember { mutableIntStateOf(0) }
    var pendingGenreFocusRestore by remember { mutableStateOf<String?>(null) }

    fun restoreHomeFromCategory() {
        val activeGenre = selectedCategoryName ?: return
        pendingGenreFocusRestore = activeGenre
        selectedCategoryName = null
    }

    fun selectCategory(category: String) {
        if (selectedCategoryName == category) {
            restoreHomeFromCategory()
            return
        }
        if (selectedCategoryName == null) {
            savedHomeIndex = outerListState.firstVisibleItemIndex
            savedHomeOffset = outerListState.firstVisibleItemScrollOffset
        }
        pendingGenreFocusRestore = null
        selectedCategoryName = category
        uiScope.launch {
            delay(16L)
            runCatching { outerListState.scrollToItem(0) }
        }
    }

    BackHandler(enabled = selectedCategoryName != null && !isOverlayCovered) {
        restoreHomeFromCategory()
    }
    BackHandler(enabled = showSearch && selectedCategoryName == null && !isOverlayCovered) {
        showSearch = false
        searchQuery = ""
    }

    // Restore the previous home scroll position and TV focus after closing a category view.
    LaunchedEffect(selectedCategoryName, pendingGenreFocusRestore, isTv) {
        val genre = pendingGenreFocusRestore
        if (selectedCategoryName == null && genre != null) {
            delay(32L)
            runCatching { outerListState.scrollToItem(savedHomeIndex, savedHomeOffset) }
            if (isTv) {
                repeat(6) {
                    delay(32L)
                    val requester = genreFocusRequesters[genre]
                    if (requester != null && runCatching { requester.requestFocus() }.isSuccess) {
                        pendingGenreFocusRestore = null
                        return@LaunchedEffect
                    }
                }
            }
            pendingGenreFocusRestore = null
        }
    }

    // Larger content-menu posters (154dp TV / 130dp mobile); decode, prefetch and skeleton sizes follow.
    val posterWidth: Dp = if (isTv) 154.dp else 130.dp
    val posterHeight: Dp = posterWidth * 1.5f
    val density = LocalDensity.current
    val posterWidthPx = with(density) { posterWidth.roundToPx() }
    val posterHeightPx = with(density) { posterHeight.roundToPx() }

    // Keep TV focus on Discover on very first frame only (not when returning from Details/Player).
    LaunchedEffect(isTv) {
        if (isTv && !hasRequestedInitialFocus && !isOverlayCovered) {
            runCatching { filterFocusRequester.requestFocus() }
        }
    }

    // Restore focus directly to the EXACT card/button the user was on before opening the TV sidebar.
    LaunchedEffect(isTv, restoreFocusSignal) {
        if (!isTv || restoreFocusSignal == 0 || isOverlayCovered) return@LaunchedEffect
        val key = focusMemory.key
        val target = when {
            key == "hero-play" || key == "hero" -> heroPlayFocusRequester
            key != null && key.startsWith("genre-") -> genreFocusRequesters[key.removePrefix("genre-")] ?: filterFocusRequester
            key != null && key.startsWith("filter-") -> {
                if (key == "filter-0") filterFocusRequester else cardFocusRequesters[key] ?: filterFocusRequester
            }
            key != null -> cardFocusRequesters[key] ?: filterFocusRequester
            else -> filterFocusRequester
        }
        focusMemory.isRestoring = true
        try {
            repeat(5) {
                if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
                if (runCatching { heroPlayFocusRequester.requestFocus() }.isSuccess) return@LaunchedEffect
                if (runCatching { filterFocusRequester.requestFocus() }.isSuccess) return@LaunchedEffect
                delay(28L)
            }
        } finally {
            focusMemory.isRestoring = false
        }
    }

    // Restore focus directly to the exact movie/series/card the user opened when returning from Details/Player.
    // Freeze live onFocusChanged updates while restoring so Compose's fallback auto-focus cannot
    // overwrite the opened card key (which previously jumped focus 2 thumbs back).
    LaunchedEffect(isTv, isOverlayCovered) {
        if (isOverlayCovered) {
            wasOverlayCovered = true
            focusMemory.isRestoring = true
        } else if (wasOverlayCovered) {
            wasOverlayCovered = false
            if (isTv) {
                val restoreKey = focusMemory.openedKey ?: focusMemory.key
                val targetRequester = when {
                    restoreKey == "hero-play" || restoreKey == "hero" -> heroPlayFocusRequester
                    restoreKey != null && restoreKey.startsWith("genre-") ->
                        genreFocusRequesters[restoreKey.removePrefix("genre-")]
                    restoreKey != null -> cardFocusRequesters[restoreKey]
                    else -> null
                } ?: focusMemory.firstRowFirstKey?.let { cardFocusRequesters[it] } ?: initialFocusRequester
                focusMemory.isRestoring = true
                try {
                    repeat(8) {
                        if (runCatching { targetRequester.requestFocus() }.isSuccess) {
                            focusMemory.key = restoreKey
                            focusMemory.openedKey = null
                            return@LaunchedEffect
                        }
                        delay(28L)
                    }
                    focusMemory.openedKey = null
                } finally {
                    focusMemory.isRestoring = false
                }
            } else {
                focusMemory.openedKey = null
                focusMemory.isRestoring = false
            }
        }
    }

    // Keep the home catalog dynamic: refresh periodically while Discover is visible and on return.
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestAutoRefresh by rememberUpdatedState(onAutoRefresh)
    val lastAutoRefreshAt = remember { longArrayOf(0L) }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(8 * 60_000L)
                lastAutoRefreshAt[0] = SystemClock.elapsedRealtime()
                latestAutoRefresh()
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = SystemClock.elapsedRealtime()
                val last = lastAutoRefreshAt[0]
                if (last == 0L) {
                    lastAutoRefreshAt[0] = now
                } else if (now - last >= 60_000L) {
                    lastAutoRefreshAt[0] = now
                    latestAutoRefresh()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(showSearch) {
        if (showSearch) {
            delay(60L)
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(searchQuery, hasTmdbKey, isOnline) {
        val q = searchQuery.trim()
        val isImdbLookup = q.startsWith("tt", ignoreCase = true) && q.length >= 7
        if ((!hasTmdbKey && !isImdbLookup) || (!isOnline && !isImdbLookup) || q.length < 2) {
            tmdbSearchResults = emptyList()
            isSearchingTmdb = false
            return@LaunchedEffect
        }
        isSearchingTmdb = true
        try {
            delay(350L)
            tmdbSearchResults = onSearchTmdb(q)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            tmdbSearchResults = emptyList()
        } finally {
            isSearchingTmdb = false
        }
    }

    val activeContentTypeFilter: ContentType? = when (selectedFilter) {
        DiscoverFilter.MOVIES -> ContentType.MOVIE
        DiscoverFilter.SERIES -> ContentType.SERIES
        DiscoverFilter.LIVE -> ContentType.LIVE_CHANNEL
        DiscoverFilter.ALL, DiscoverFilter.WATCHLIST -> null
    }

    // Fetch deep multi-page TMDB results whenever category or media filter changes.
    // Immediately clears previous results and uses a monotonic token to drop stale responses.
    LaunchedEffect(selectedCategoryName, selectedFilter, hasTmdbKey, isOnline, categoryRetryNonce) {
        val cat = selectedCategoryName
        val requestToken = categoryRequestToken + 1L
        categoryRequestToken = requestToken

        // Always clear previous category's results immediately so stale titles never flash under a new heading.
        remoteCategoryItems = emptyList()
        categoryError = null
        categoryCurrentPage = 1
        categoryTotalPages = 1
        isLoadingMoreCategory = false

        if (cat == null || selectedFilter == DiscoverFilter.WATCHLIST || selectedFilter == DiscoverFilter.LIVE) {
            isLoadingCategory = false
            return@LaunchedEffect
        }
        val cacheKey = "$cat|${selectedFilter.name}"
        val cached = categoryCache[cacheKey]
        // Cache is only populated on successful non-empty loads, so a Retry (which only appears on
        // error/empty states) will not hit it; keeping this check independent of retryNonce avoids
        // permanently disabling the category cache after the first retry.
        if (cached != null && cached.items.isNotEmpty()) {
            remoteCategoryItems = cached.items
            categoryCurrentPage = cached.page
            categoryTotalPages = cached.totalPages
            isLoadingCategory = false
            return@LaunchedEffect
        }
        if (!hasTmdbKey) {
            categoryError = "TMDB API key is missing."
            isLoadingCategory = false
            return@LaunchedEffect
        }
        if (!isOnline) {
            categoryError = "Offline — reconnect to load $cat."
            isLoadingCategory = false
            return@LaunchedEffect
        }
        isLoadingCategory = true
        try {
            val result = if (onLoadCategoryResult != null) {
                onLoadCategoryResult(cat, activeContentTypeFilter, 1)
            } else {
                NativeCatalogLoadResult(onLoadCategory(cat), page = 1, totalPages = 1)
            }
            if (requestToken != categoryRequestToken) return@LaunchedEffect
            if (result.errorMessage != null && result.items.isEmpty()) {
                categoryError = result.errorMessage
                remoteCategoryItems = emptyList()
            } else {
                val filteredByType = when (activeContentTypeFilter) {
                    ContentType.MOVIE -> result.items.filter { it.contentType == ContentType.MOVIE }
                    ContentType.SERIES -> result.items.filter {
                        it.contentType == ContentType.SERIES || it.contentType == ContentType.EPISODE
                    }
                    else -> result.items
                }.distinctBy { TmdbCatalogClient.stableContentKey(it) }
                if (filteredByType.isNotEmpty()) {
                    categoryCache[cacheKey] = result.copy(items = filteredByType)
                }
                remoteCategoryItems = filteredByType
                categoryCurrentPage = result.page
                categoryTotalPages = result.totalPages
                categoryError = result.errorMessage
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (requestToken != categoryRequestToken) return@LaunchedEffect
            categoryError = e.message ?: "Unable to load $cat right now."
            remoteCategoryItems = emptyList()
        } finally {
            if (requestToken == categoryRequestToken) {
                isLoadingCategory = false
            }
        }
    }

    // Infinite scroll pagination: load next TMDB page automatically when user nears the bottom of a category grid.
    val canLoadMoreCategory = selectedCategoryName != null &&
        searchQuery.isBlank() &&
        hasTmdbKey &&
        isOnline &&
        onLoadCategoryResult != null &&
        !isLoadingCategory &&
        !isLoadingMoreCategory &&
        categoryCurrentPage < categoryTotalPages

    LaunchedEffect(
        outerListState,
        selectedCategoryName,
        selectedFilter,
        canLoadMoreCategory,
        categoryCurrentPage,
        categoryTotalPages,
    ) {
        if (!canLoadMoreCategory) return@LaunchedEffect
        val cat = selectedCategoryName ?: return@LaunchedEffect
        val requestToken = categoryRequestToken
        val cacheKey = "$cat|${selectedFilter.name}"
        snapshotFlow {
            val info = outerListState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 3
        }.distinctUntilChanged().collect { shouldLoad ->
            if (!shouldLoad || isLoadingMoreCategory || requestToken != categoryRequestToken) return@collect
            val nextPage = categoryCurrentPage + 1
            if (nextPage > categoryTotalPages) return@collect
            isLoadingMoreCategory = true
            uiScope.launch {
                try {
                    val result = onLoadCategoryResult.invoke(cat, activeContentTypeFilter, nextPage)
                    if (requestToken != categoryRequestToken) return@launch
                    val moreFiltered = when (activeContentTypeFilter) {
                        ContentType.MOVIE -> result.items.filter { it.contentType == ContentType.MOVIE }
                        ContentType.SERIES -> result.items.filter {
                            it.contentType == ContentType.SERIES || it.contentType == ContentType.EPISODE
                        }
                        else -> result.items
                    }
                    val merged = (remoteCategoryItems + moreFiltered)
                        .distinctBy { TmdbCatalogClient.stableContentKey(it) }
                    remoteCategoryItems = merged
                    categoryCurrentPage = result.page
                    categoryTotalPages = maxOf(categoryTotalPages, result.totalPages)
                    categoryCache[cacheKey] = NativeCatalogLoadResult(
                        items = merged,
                        page = categoryCurrentPage,
                        totalPages = categoryTotalPages,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Stop retrying silently on transient pagination errors; user can still scroll or refresh.
                } finally {
                    if (requestToken == categoryRequestToken) {
                        isLoadingMoreCategory = false
                    }
                }
            }
        }
    }

    // Precompute genre tags per catalog item so home category chips aggregate across every shelf.
    val genreTagsById = remember(catalog) {
        catalog.associate { it.id to discoverHomeGenreTags(it) }
    }

    val availableGenres = remember(catalog, genreTagsById, selectedFilter, hasTmdbKey) {
        computeDiscoverGenres(
            catalog = catalog,
            selectedFilter = selectedFilter,
            hasTmdbKey = hasTmdbKey,
            genreTagsById = genreTagsById,
        )
    }

    val filteredItems = remember(
        catalog,
        watchlist,
        tmdbSearchResults,
        remoteCategoryItems,
        searchQuery,
        selectedFilter,
        selectedCategoryName,
        genreTagsById,
        isLoadingCategory,
    ) {
        filterDiscoverItems(
            catalog = catalog,
            watchlist = watchlist,
            tmdbSearchResults = tmdbSearchResults,
            remoteCategoryItems = remoteCategoryItems,
            searchQuery = searchQuery,
            selectedFilter = selectedFilter,
            selectedCategoryName = selectedCategoryName,
            genreTagsById = genreTagsById,
            isLoadingCategory = isLoadingCategory,
        )
    }

    val searchSuggestions = remember(searchQuery, filteredItems, tmdbSearchResults) {
        buildDiscoverSearchSuggestions(
            searchQuery = searchQuery,
            tmdbSearchResults = tmdbSearchResults,
            filteredItems = filteredItems,
        )
    }

    val groupedCategories = remember(filteredItems, selectedFilter, selectedCategoryName, searchQuery) {
        val grouped = buildDiscoverGroupedCategories(
            filteredItems = filteredItems,
            selectedCategoryName = selectedCategoryName,
            searchQuery = searchQuery,
        )
        // Never hide user-saved Watchlist items behind the home shelf minimum-size threshold.
        if (selectedFilter != DiscoverFilter.WATCHLIST && selectedCategoryName == null && searchQuery.isBlank()) {
            curateDiscoverHomeShelves(grouped)
        } else {
            grouped
        }
    }

    LaunchedEffect(availableGenres, selectedCategoryName) {
        if (selectedCategoryName != null && selectedCategoryName !in availableGenres) {
            selectedCategoryName = null
        }
    }

    // Honest recommendations: use seeded TMDB recommendations when available,
    // otherwise fall back to a truthfully labeled "Top Rated" shelf.
    val recommendedShelfTitle = remember(recommendations.isPersonalized, recommendations.items) {
        if (recommendations.isPersonalized && recommendations.items.isNotEmpty()) {
            "Recommended For You"
        } else {
            "Top Rated"
        }
    }
    val recommendedItems = remember(
        filteredItems,
        selectedFilter,
        searchQuery,
        selectedCategoryName,
        recommendations,
        groupedCategories,
    ) {
        if (selectedFilter != DiscoverFilter.ALL || searchQuery.isNotBlank() || selectedCategoryName != null) {
            emptyList()
        } else if (recommendations.isPersonalized && recommendations.items.isNotEmpty()) {
            recommendations.items.distinctBy { TmdbCatalogClient.stableContentKey(it) }
        } else {
            val firstRowKeys = groupedCategories.firstOrNull()?.second
                ?.mapTo(mutableSetOf()) { TmdbCatalogClient.stableContentKey(it) }
                .orEmpty()
            filteredItems
                .asSequence()
                .filter { TmdbCatalogClient.stableContentKey(it) !in firstRowKeys && !it.posterUrl.isNullOrBlank() }
                .sortedByDescending { it.rating ?: 0.0 }
                .distinctBy { TmdbCatalogClient.stableContentKey(it) }
                .take(14)
                .toList()
        }
    }

    val hasTmdbItems = remember(catalog) { catalog.any { it.sourceId == "tmdb" } }
    // Only show the full-page skeleton during the initial catalog load. TMDB search keeps the
    // existing rows visible and shows a slim inline progress bar, avoiding a full Home flash.
    val showSkeleton = isLoading && catalog.isEmpty()

    val heroItems = remember(catalog, recommendations, selectedFilter, searchQuery, selectedCategoryName) {
        if (selectedFilter != DiscoverFilter.ALL || searchQuery.isNotBlank() || selectedCategoryName != null) {
            emptyList()
        } else {
            selectDiscoverHeroItems(catalog = catalog, recommended = recommendations.items)
        }
    }
    val shelfStartPad = if (isTv) 66.dp else 16.dp
    val shelfEndPad = if (isTv) 20.dp else 16.dp
    val showFullBleedHero = heroItems.isNotEmpty() && !showSkeleton
    val appContext = LocalContext.current
    var dwellPrefetchItem by remember { mutableStateOf<StreamContent?>(null) }

    // TV focus-dwell prefetch (220 ms): cancelled immediately when D-pad moves past a card,
    // so only the title the user pauses on warms its clean textless hero + official logo PNG.
    LaunchedEffect(dwellPrefetchItem, onLoadHeroArtwork, isOnline, isOverlayCovered) {
        val target = dwellPrefetchItem ?: return@LaunchedEffect
        if (!isTv || !isOnline || isOverlayCovered || onLoadHeroArtwork == null) return@LaunchedEffect
        delay(220L)
        val artwork = TmdbCatalogClient.getCachedDetailsArtwork(target) ?: try {
            onLoadHeroArtwork(target)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (artwork != null) {
            prefetchOfficialTitleLogo(
                appContext,
                artwork.logoUrl ?: TmdbCatalogClient.metahubLogoUrl(target.imdbId),
            )
            prefetchDetailsHeroImage(
                context = appContext,
                imageUrl = artwork.heroBackdropUrl,
                isTv = true,
                memoryCache = true,
            )
        }
    }

    // Quietly pre-warm the first 6 visible non-Hero titles after initial render (2-at-a-time,
    // hero image disk-only to protect 2 GB TV RAM) so first-time opens show clean art + logo right away.
    LaunchedEffect(groupedCategories, onLoadHeroArtwork, isOnline, isOverlayCovered) {
        if (!isOnline || isOverlayCovered || onLoadHeroArtwork == null) return@LaunchedEffect
        val heroKeys = heroItems.mapTo(mutableSetOf()) { TmdbCatalogClient.stableContentKey(it) }
        val candidates = groupedCategories.asSequence()
            .flatMap { it.second.asSequence() }
            .filter { it.tmdbId != null && TmdbCatalogClient.stableContentKey(it) !in heroKeys }
            .distinctBy { TmdbCatalogClient.stableContentKey(it) }
            .take(6)
            .toList()
        if (candidates.isEmpty()) return@LaunchedEffect
        delay(150L)
        candidates.chunked(2).forEach { pair ->
            coroutineScope {
                pair.map { item ->
                    async {
                        val artwork = TmdbCatalogClient.getCachedDetailsArtwork(item) ?: try {
                            onLoadHeroArtwork(item)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                        if (artwork != null) {
                            prefetchOfficialTitleLogo(
                                appContext,
                                artwork.logoUrl ?: TmdbCatalogClient.metahubLogoUrl(item.imdbId),
                            )
                            prefetchDetailsHeroImage(
                                context = appContext,
                                imageUrl = if (isTv) artwork.heroBackdropUrl else artwork.heroPosterUrl,
                                isTv = isTv,
                                memoryCache = false,
                            )
                        }
                    }
                }.awaitAll()
            }
        }
    }

    // Prune stale focus requesters so long sessions across searches/refreshes stay memory-bounded.
    LaunchedEffect(groupedCategories, watchlist, continueWatching, selectedCategoryName) {
        if (cardFocusRequesters.size <= 320) return@LaunchedEffect
        val activeKeys = buildSet {
            val keep = focusMemory.openedKey ?: focusMemory.key
            if (keep != null) add(keep)
            continueWatching.forEach { add("cw-${it.mediaKey}") }
            watchlist.forEach { add("Watchlist-${it.id}") }
            groupedCategories.forEach { (title, items) ->
                items.forEach { add("$title-${it.id}") }
            }
            selectedCategoryName?.let { cat ->
                filteredItems.forEach { add("grid-$cat-${it.id}") }
            }
            recommendedItems.forEach { add("$recommendedShelfTitle-${it.id}") }
        }
        cardFocusRequesters.keys.retainAll(activeKeys)
    }

    // Keep track of first row's first card key for reliable fallback focus.
    val firstRowKey = remember(groupedCategories) {
        val first = groupedCategories.firstOrNull()
        val firstItem = first?.second?.firstOrNull()
        if (first != null && firstItem != null) "${first.first}-${firstItem.id}" else null
    }
    focusMemory.firstRowFirstKey = firstRowKey

    // Once catalog rows render on first launch, focus the top filter pill when the full-bleed hero is visible
    // so LazyColumn stays at scroll index 0 and never scrolls the hero off-screen.
    LaunchedEffect(isTv, showSkeleton, showFullBleedHero, groupedCategories.isNotEmpty(), isOverlayCovered) {
        if (isTv && !isOverlayCovered && !hasRequestedInitialFocus && !showSkeleton && (showFullBleedHero || groupedCategories.isNotEmpty())) {
            hasRequestedInitialFocus = true
            runCatching {
                if (showFullBleedHero) {
                    outerListState.scrollToItem(0)
                    filterFocusRequester.requestFocus()
                } else {
                    val firstReq = firstRowKey?.let { cardFocusRequesters[it] } ?: initialFocusRequester
                    firstReq.requestFocus()
                }
            }
        }
    }

    val categoryGridCols = if (isTv) 6 else 3
    val categoryGridRows = remember(filteredItems, categoryGridCols, selectedCategoryName, searchQuery) {
        if (selectedCategoryName != null && searchQuery.isBlank()) {
            filteredItems.chunked(categoryGridCols)
        } else {
            emptyList()
        }
    }

    // Fast artwork lookup so Continue Watching displays real 16:9 movie/show backdrops with no Room migration.
    val artworkByTmdbId = remember(catalog, watchlist) {
        buildMap<Int, String> {
            (catalog + watchlist).forEach { item ->
                val id = item.tmdbId ?: return@forEach
                val art = item.backdropUrl?.takeIf { it.isNotBlank() } ?: item.posterUrl?.takeIf { it.isNotBlank() }
                if (art != null && !containsKey(id)) put(id, art)
            }
        }
    }
    val artworkByTitle = remember(catalog, watchlist) {
        buildMap<String, String> {
            (catalog + watchlist).forEach { item ->
                val art = item.backdropUrl?.takeIf { it.isNotBlank() } ?: item.posterUrl?.takeIf { it.isNotBlank() }
                val key = item.title.trim().lowercase()
                if (art != null && key.isNotEmpty() && !containsKey(key)) put(key, art)
            }
        }
    }
    val artworkForProgress: (PlaybackProgress) -> String? = remember(artworkByTmdbId, artworkByTitle) {
        { progress ->
            val rawTitle = progress.title.substringBefore(" • ").trim().lowercase()
            val strippedTitle = rawTitle.trimEnd('*', '!', '?', '.', ':').trim()
            progress.tmdbId?.let { artworkByTmdbId[it] }
                ?: artworkByTitle[rawTitle]
                ?: artworkByTitle[strippedTitle]
        }
    }

    // Explicit top-bar focus chain so pressing LEFT on any top-bar item (Refresh, Search, pills)
    // strictly moves across the top bar and NEVER accidentally opens the sidebar.
    // Remembered so Hero/Skeleton subtrees skip recomposition while the user types or scrolls.
    val watchlistCount = watchlist.size
    val topBarRequesters = remember { List(DiscoverFilter.entries.size + 2) { FocusRequester() } }
    val latestOnOpenSearch by rememberUpdatedState(onOpenSearch)
    val latestOnRefresh by rememberUpdatedState(onRefresh)
    val topBarContent: @Composable () -> Unit = remember(
        isTv,
        selectedFilter,
        watchlistCount,
        topBarRequesters,
        filterFocusRequester,
        isLoading,
        outerListState,
        focusMemory,
        uiScope,
    ) {
        {
            DiscoverTopBar(
                selectedFilter = selectedFilter,
                watchlistSize = watchlistCount,
                isTv = isTv,
                isRefreshing = isLoading,
                onSelectFilter = { selectedFilterName = it.name },
                onSearchClick = {
                    val openSearch = latestOnOpenSearch
                    if (openSearch != null) openSearch() else showSearch = true
                },
                onRefreshClick = { latestOnRefresh() },
                filterFocusRequester = filterFocusRequester,
                topBarRequesters = topBarRequesters,
                onFocusFilter = { idx ->
                    recordFocus("filter-$idx")
                    if (outerListState.firstVisibleItemIndex > 0 || outerListState.firstVisibleItemScrollOffset > 0) {
                        uiScope.launch { runCatching { outerListState.scrollToItem(0, 0) } }
                    }
                },
            )
        }
    }

    val showContinueWatchingOnHome = selectedFilter == DiscoverFilter.ALL &&
        searchQuery.isBlank() &&
        selectedCategoryName == null &&
        continueWatching.isNotEmpty()
    // Keep blended Hero+CW on TV; on mobile place CW on the solid theme background directly below
    // the Hero's smooth bottom fade to eliminate full-width backdrop overdraw while scrolling.
    val blendContinueWatchingIntoHero = isTv && showFullBleedHero && showContinueWatchingOnHome
    val isHeroVisible by remember(outerListState) {
        androidx.compose.runtime.derivedStateOf {
            outerListState.firstVisibleItemIndex == 0 && !outerListState.isScrollInProgress
        }
    }

    // TV viewport-aware bidirectional Coil prefetch: keep the rows directly above/below the visible
    // rows (plus the first few posters of each) decoded and memory-cached BEFORE D-pad Up/Down
    // scrolls them in, so vertical navigation doesn't decode images on the scroll frame.
    // Keys map LazyColumn item keys -> ordered poster URLs; non-poster rows (hero, categories) are omitted.
    val prefetchRows = remember(
        groupedCategories,
        recommendedItems,
        watchlist,
        selectedFilter,
        searchQuery,
        selectedCategoryName,
    ) {
        buildList<Pair<String, List<String>>> {
            if (selectedCategoryName != null && searchQuery.isBlank()) return@buildList
            if (selectedFilter == DiscoverFilter.ALL && searchQuery.isBlank() && selectedCategoryName == null && watchlist.isNotEmpty()) {
                add(
                    "discover-watchlist-row" to watchlist.mapNotNull { it.posterUrl?.takeIf(String::isNotBlank) },
                )
            }
            groupedCategories.forEachIndexed { idx, (categoryTitle, itemsInGroup) ->
                add(
                    "cat-$categoryTitle" to itemsInGroup.mapNotNull { it.posterUrl?.takeIf(String::isNotBlank) },
                )
                if (idx == 0 && recommendedItems.size >= 4) {
                    add(
                        "discover-recommended" to recommendedItems.mapNotNull { it.posterUrl?.takeIf(String::isNotBlank) },
                    )
                }
            }
        }
    }
    val prefetchContext = LocalContext.current
    LaunchedEffect(isTv, prefetchRows, posterWidthPx, posterHeightPx, isOverlayCovered) {
        if (!isTv || prefetchRows.isEmpty() || isOverlayCovered) return@LaunchedEffect
        val rowsByKey = prefetchRows.toMap()
        val rowOrder = prefetchRows.map { it.first }
        val loader = coil.Coil.imageLoader(prefetchContext)
        // Bounded insertion-order guard so re-entering a visible set never spams duplicate enqueues.
        val recentlyPrefetched = LinkedHashSet<String>()
        fun prefetchRow(rowIndex: Int) {
            val rowKey = rowOrder.getOrNull(rowIndex) ?: return
            val urls = rowsByKey[rowKey] ?: return
            urls.take(PrefetchPostersPerRow).forEach { url ->
                if (!recentlyPrefetched.add(url)) return@forEach
                if (recentlyPrefetched.size > MaxTrackedPrefetchKeys) {
                    val oldest = recentlyPrefetched.iterator()
                    if (oldest.hasNext()) {
                        oldest.next()
                        oldest.remove()
                    }
                }
                loader.enqueue(
                    ImageRequest.Builder(prefetchContext)
                        .data(url)
                        .memoryCacheKey(url)
                        .diskCacheKey(url)
                        .size(posterWidthPx, posterHeightPx)
                        .allowHardware(true)
                        .crossfade(false)
                        .build(),
                )
            }
        }
        snapshotFlow {
            val visibleRowKeys = outerListState.layoutInfo.visibleItemsInfo
                .mapNotNull { it.key as? String }
                .filter { it in rowsByKey }
            visibleRowKeys to outerListState.isScrollInProgress
        }
            .distinctUntilChanged()
            .collectLatest { (visibleRowKeys, isScrolling) ->
                // Brief settle guard while actively scrolling so mid-fling decodes never starve visible frames.
                if (isScrolling) delay(90L)
                val visibleIndices = visibleRowKeys.mapNotNull { key ->
                    rowOrder.indexOf(key).takeIf { it >= 0 }
                }
                if (visibleIndices.isEmpty()) return@collectLatest
                val firstRow = visibleIndices.min()
                val lastRow = visibleIndices.max()
                for (idx in (firstRow - PrefetchRowsEachSide)..(lastRow + PrefetchRowsEachSide)) {
                    if (idx in rowOrder.indices) prefetchRow(idx)
                }
            }
    }

    val platformBringIntoViewSpec = LocalBringIntoViewSpec.current
    val bringIntoViewSpec = if (isTv) TvFocusPivotBringIntoViewSpec else platformBringIntoViewSpec
    CompositionLocalProvider(
        LocalPlatformBringIntoViewSpec provides platformBringIntoViewSpec,
        LocalBringIntoViewSpec provides bringIntoViewSpec,
    ) {
    LazyColumn(
        state = outerListState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = if (isTv) 44.dp else 32.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 14.dp),
    ) {
        if (showFullBleedHero) {
            item(key = "discover-apple-hero", contentType = "hero") {
                AppleTvHeroBanner(
                    items = heroItems,
                    isTv = isTv,
                    autoRotate = !isOverlayCovered && isHeroVisible,
                    startPadding = shelfStartPad,
                    endPadding = shelfEndPad,
                    onPlay = { item ->
                        captureOpenKey("hero-play")
                        onSelectContent(item)
                    },
                    onSelectDetails = { item ->
                        captureOpenKey("hero-play")
                        onSelectContent(item)
                    },
                    playFocusRequester = heroPlayFocusRequester,
                    onControlFocused = {
                        recordFocus("hero-play")
                        // Keep the entire Hero banner + top bar pinned whenever focus is on or stepping inside Hero
                        if (outerListState.firstVisibleItemIndex > 0 || outerListState.firstVisibleItemScrollOffset > 0) {
                            uiScope.launch { runCatching { outerListState.scrollToItem(0, 0) } }
                        }
                    },
                    onLoadHeroArtwork = onLoadHeroArtwork,
                    topBarOverlay = topBarContent,
                    bottomContent = if (blendContinueWatchingIntoHero) {
                        {
                            ContinueWatchingRow(
                                items = continueWatching,
                                isTv = isTv,
                                focusRequesterForKey = { key ->
                                    cardFocusRequesters.getOrPut(key) { FocusRequester() }
                                },
                                artworkFor = artworkForProgress,
                                onItemFocused = ::recordFocus,
                                onResume = { progress ->
                                    captureOpenKey("cw-${progress.mediaKey}")
                                    onResumeContinueWatching(progress)
                                },
                                onRemove = onRemoveContinueWatching,
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        } else if (showSkeleton) {
            // Startup shows the exact same top bar + lightweight Hero placeholder (no old "Discover" header flash!)
            item(key = "discover-hero-skeleton", contentType = "hero-skeleton") {
                HeroSkeletonBanner(
                    isTv = isTv,
                    startPadding = shelfStartPad,
                    endPadding = shelfEndPad,
                    topBarOverlay = topBarContent,
                )
            }
        } else {
            item(key = "discover-top-bar", contentType = "filters") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = shelfStartPad,
                            end = shelfEndPad,
                            top = if (isTv) 16.dp else 12.dp,
                        ),
                ) {
                    topBarContent()
                }
            }
        }

        if (showSearch) {
            item(key = "discover-search-field", contentType = "search") {
                Column(
                    modifier = Modifier.padding(start = shelfStartPad, end = shelfEndPad),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SearchField(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onSubmit = { onSaveSearchQuery(searchQuery) },
                        focusRequester = searchFocusRequester,
                    )

                    if (isSearchingTmdb) {
                        LinearProgressIndicator(
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .clip(RoundedCornerShape(1.dp)),
                        )
                    }

                    if (searchQuery.isBlank() && searchHistory.isNotEmpty()) {
                        SearchHistoryStrip(
                            history = searchHistory,
                            onSelectQuery = { past ->
                                searchQuery = past
                                onSaveSearchQuery(past)
                            },
                            onRemoveQuery = onRemoveSearchQuery,
                            onClearAll = onClearSearchHistory,
                        )
                    } else if (searchSuggestions.isNotEmpty()) {
                        SearchSuggestionsPanel(
                            suggestions = searchSuggestions,
                            onSelectSuggestion = { item ->
                                onSaveSearchQuery(searchQuery.ifBlank { item.title })
                                onSelectContent(item)
                            },
                        )
                    }
                }
            }
        }

        // Unified top bar is always rendered inside Hero / HeroSkeleton / discover-top-bar above.

        if (!isOnline) {
            item(key = "discover-offline-banner", contentType = "banner") {
                OfflineStatusBanner(
                    modifier = Modifier.padding(start = shelfStartPad, end = shelfEndPad),
                )
            }
        }

        if (!catalogError.isNullOrBlank() && isOnline) {
            item(key = "discover-error-banner", contentType = "banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = shelfStartPad, end = shelfEndPad)
                        .clip(RoundedCornerShape(16.dp))
                        .background(StreamFlowColors.DangerSurface.copy(alpha = 0.82f))
                        .border(1.dp, StreamFlowColors.Danger.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(StreamFlowColors.Danger),
                    )
                    Text(
                        text = catalogError,
                        color = StreamFlowColors.Danger,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        if (showSkeleton || (isLoadingCategory && filteredItems.isEmpty())) {
            item(key = "discover-skeleton", contentType = "skeleton") {
                DiscoverSkeleton(isTv = isTv, posterWidth = posterWidth)
            }
        } else {
            val showCategoriesShelf = searchQuery.isBlank() && availableGenres.isNotEmpty()
            var sectionsRendered = 0
            var categoriesInserted = false

            if (showContinueWatchingOnHome) {
                sectionsRendered++
                if (!blendContinueWatchingIntoHero) {
                    item(key = "discover-continue-watching", contentType = "cw-row") {
                        ContinueWatchingRow(
                            items = continueWatching,
                            isTv = isTv,
                            focusRequesterForKey = { key ->
                                cardFocusRequesters.getOrPut(key) { FocusRequester() }
                            },
                            artworkFor = artworkForProgress,
                            onItemFocused = ::recordFocus,
                            onResume = { progress ->
                                captureOpenKey("cw-${progress.mediaKey}")
                                onResumeContinueWatching(progress)
                            },
                            onRemove = onRemoveContinueWatching,
                        )
                    }
                }
            }

            if (selectedFilter == DiscoverFilter.ALL && searchQuery.isBlank() && selectedCategoryName == null && watchlist.isNotEmpty()) {
                sectionsRendered++
                item(key = "discover-watchlist-row", contentType = "carousel") {
                    NativePosterCarousel(
                        title = "Watchlist",
                        items = watchlist,
                        isTv = isTv,
                        posterWidth = posterWidth,
                        posterWidthPx = posterWidthPx,
                        posterHeightPx = posterHeightPx,
                        ranked = false,
                        firstItemFocusRequester = null,
                        focusRequesterForKey = { key ->
                            cardFocusRequesters.getOrPut(key) { FocusRequester() }
                        },
                        onItemFocused = ::recordFocus,
                        onSelectContent = { item ->
                            captureOpenKey("Watchlist-${item.id}")
                            onSelectContent(item)
                        },
                    )
                }
                if (showCategoriesShelf && sectionsRendered >= 2 && !categoriesInserted && selectedCategoryName == null) {
                    categoriesInserted = true
                    item(key = "discover-categories", contentType = "categories") {
                        CategoriesShelf(
                            genres = availableGenres,
                            selectedCategory = selectedCategoryName,
                            isLoading = isLoadingCategory,
                            isTv = isTv,
                            focusRequesterForGenre = { genre ->
                                genreFocusRequesters.getOrPut(genre) { FocusRequester() }
                            },
                            onItemFocused = ::recordFocus,
                            onSelectCategory = { category -> selectCategory(category) },
                            onClear = { restoreHomeFromCategory() },
                        )
                    }
                }
            }

            // When filtering by a single category, show Categories cleanly at the top so switching genres is effortless.
            if (showCategoriesShelf && selectedCategoryName != null && !categoriesInserted) {
                categoriesInserted = true
                item(key = "discover-categories", contentType = "categories") {
                    CategoriesShelf(
                        genres = availableGenres,
                        selectedCategory = selectedCategoryName,
                        isLoading = isLoadingCategory,
                        isTv = isTv,
                        focusRequesterForGenre = { genre ->
                            genreFocusRequesters.getOrPut(genre) { FocusRequester() }
                        },
                        onItemFocused = ::recordFocus,
                        onSelectCategory = { category -> selectCategory(category) },
                        onClear = { restoreHomeFromCategory() },
                    )
                }
            }

            if (groupedCategories.isEmpty()) {
                item(key = "discover-empty", contentType = "empty") {
                    if (selectedCategoryName != null && !categoryError.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = shelfStartPad, end = shelfEndPad)
                                .clip(RoundedCornerShape(16.dp))
                                .background(StreamFlowColors.DangerSurface.copy(alpha = 0.82f))
                                .border(1.dp, StreamFlowColors.Danger.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = categoryError.orEmpty(),
                                color = StreamFlowColors.Danger,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            DiscoverFilterPill(
                                label = "Retry",
                                selected = true,
                                onClick = { categoryRetryNonce++ },
                            )
                        }
                    } else {
                        val (emptyTitle, emptySubtitle) = when {
                            selectedFilter == DiscoverFilter.WATCHLIST ->
                                "Your Watchlist is Empty" to "Open any movie or show to save it here for later."
                            selectedFilter == DiscoverFilter.LIVE ->
                                "No Live TV Channels Yet" to "Add an M3U playlist under Sources to browse live channels."
                            !isOnline ->
                                "You're Offline" to "Cached items will appear once your internet reconnects."
                            selectedCategoryName != null ->
                                "Nothing in $selectedCategoryName" to "Try another genre or refresh the catalog."
                            else ->
                                "No Matching Titles" to "Try another filter or search for a movie or show."
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = shelfStartPad, end = shelfEndPad, top = 8.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = emptyTitle,
                                    color = Color.White,
                                    fontSize = if (isTv) 18.sp else 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = emptySubtitle,
                                    color = StreamFlowColors.Muted,
                                    fontSize = if (isTv) 14.sp else 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            } else if (selectedCategoryName != null && searchQuery.isBlank()) {
                // Multi-row infinite-scroll category grid (6 posters/row on TV, 3 posters/row on mobile)
                val activeCat = selectedCategoryName!!
                val cols = categoryGridCols
                val rows = categoryGridRows
                item(key = "cat-grid-header-$activeCat", contentType = "header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = shelfStartPad, end = shelfEndPad),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val countLabel = if (categoryCurrentPage < categoryTotalPages) {
                            "${filteredItems.size}+ titles"
                        } else {
                            "${filteredItems.size} titles"
                        }
                        Text(
                            text = "$activeCat  •  $countLabel",
                            style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
                        )
                    }
                }
                itemsIndexed(
                    items = rows,
                    key = { rowIdx, _ -> "cat-grid-$activeCat-$rowIdx" },
                    contentType = { _, _ -> "poster-grid-row" },
                ) { rowIdx, rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = shelfStartPad, end = shelfEndPad),
                        horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 10.dp),
                    ) {
                        rowItems.forEachIndexed { colIdx, content ->
                            val cardKey = "grid-$activeCat-${content.id}"
                            val cardReq = remember(cardKey, rowIdx, colIdx, isTv) {
                                if (rowIdx == 0 && colIdx == 0 && isTv) {
                                    initialFocusRequester.also { cardFocusRequesters[cardKey] = it }
                                } else {
                                    cardFocusRequesters.getOrPut(cardKey) { FocusRequester() }
                                }
                            }
                            NativePosterCard(
                                content = content,
                                posterWidth = null,
                                posterWidthPx = posterWidthPx,
                                posterHeightPx = posterHeightPx,
                                rankNumber = null,
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged {
                                        if (it.hasFocus) {
                                            recordFocus(cardKey)
                                            if (isTv) dwellPrefetchItem = content
                                        }
                                    }
                                    .focusRequester(cardReq),
                                onClick = {
                                    captureOpenKey(cardKey)
                                    onSelectContent(content)
                                },
                            )
                        }
                        // Pad trailing partial row so columns stay aligned.
                        repeat(cols - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
                if (isLoadingMoreCategory) {
                    item(key = "cat-grid-loading-more", contentType = "loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "Loading more $activeCat…",
                                    color = StreamFlowColors.Muted,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }
            } else {
                groupedCategories.forEachIndexed { idx, (categoryTitle, itemsInGroup) ->
                    sectionsRendered++
                    item(key = "cat-$categoryTitle", contentType = "carousel") {
                        NativePosterCarousel(
                            title = if (selectedCategoryName == categoryTitle && itemsInGroup.isNotEmpty()) {
                                "$categoryTitle  •  ${itemsInGroup.size}"
                            } else {
                                categoryTitle
                            },
                            items = itemsInGroup,
                            isTv = isTv,
                            posterWidth = posterWidth,
                            posterWidthPx = posterWidthPx,
                            posterHeightPx = posterHeightPx,
                            ranked = false,
                            firstItemFocusRequester = if (idx == 0 && isTv) {
                                initialFocusRequester
                            } else {
                                null
                            },
                            focusRequesterForKey = { key ->
                                cardFocusRequesters.getOrPut(key) { FocusRequester() }
                            },
                            onItemFocused = ::recordFocus,
                            onSelectContent = { item ->
                                if (searchQuery.isNotBlank()) onSaveSearchQuery(searchQuery)
                                captureOpenKey("$categoryTitle-${item.id}")
                                onSelectContent(item)
                            },
                        )
                    }
                    if (showCategoriesShelf && sectionsRendered == 2 && !categoriesInserted) {
                        categoriesInserted = true
                        item(key = "discover-categories", contentType = "categories") {
                            CategoriesShelf(
                                genres = availableGenres,
                                selectedCategory = selectedCategoryName,
                                isLoading = isLoadingCategory,
                                isTv = isTv,
                                focusRequesterForGenre = { genre ->
                                    genreFocusRequesters.getOrPut(genre) { FocusRequester() }
                                },
                                onItemFocused = ::recordFocus,
                                onSelectCategory = { category -> selectCategory(category) },
                                onClear = { restoreHomeFromCategory() },
                            )
                        }
                    }
                    if (idx == 0 && recommendedItems.size >= 4) {
                        sectionsRendered++
                        item(key = "discover-recommended", contentType = "carousel") {
                            NativePosterCarousel(
                                title = recommendedShelfTitle,
                                items = recommendedItems,
                                isTv = isTv,
                                posterWidth = posterWidth,
                                posterWidthPx = posterWidthPx,
                                posterHeightPx = posterHeightPx,
                                ranked = true,
                                firstItemFocusRequester = null,
                                focusRequesterForKey = { key ->
                                    cardFocusRequesters.getOrPut(key) { FocusRequester() }
                                },
                                onItemFocused = ::recordFocus,
                                onSelectContent = { item ->
                                    captureOpenKey("$recommendedShelfTitle-${item.id}")
                                    onSelectContent(item)
                                },
                            )
                        }
                        if (showCategoriesShelf && sectionsRendered == 2 && !categoriesInserted) {
                            categoriesInserted = true
                            item(key = "discover-categories", contentType = "categories") {
                                CategoriesShelf(
                                    genres = availableGenres,
                                    selectedCategory = selectedCategoryName,
                                    isLoading = isLoadingCategory,
                                    isTv = isTv,
                                focusRequesterForGenre = { genre ->
                                    genreFocusRequesters.getOrPut(genre) { FocusRequester() }
                                },
                                onItemFocused = ::recordFocus,
                                onSelectCategory = { category -> selectCategory(category) },
                                onClear = { restoreHomeFromCategory() },
                                )
                            }
                        }
                    }
                }
            }

            if (showCategoriesShelf && !categoriesInserted) {
                item(key = "discover-categories", contentType = "categories") {
                    CategoriesShelf(
                        genres = availableGenres,
                        selectedCategory = selectedCategoryName,
                        isLoading = isLoadingCategory,
                        isTv = isTv,
                        focusRequesterForGenre = { genre ->
                            genreFocusRequesters.getOrPut(genre) { FocusRequester() }
                        },
                        onItemFocused = ::recordFocus,
                        onSelectCategory = { category -> selectCategory(category) },
                        onClear = { restoreHomeFromCategory() },
                    )
                }
            }

            if (hasTmdbItems) {
                item(key = "tmdb-attribution") {
                    Text(
                        text = "Metadata by TMDB",
                        color = StreamFlowColors.Muted.copy(alpha = 0.55f),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = shelfStartPad, end = shelfEndPad, top = 4.dp),
                    )
                }
            }
        }
    }
    }
}

/**
 * Unified Discover top bar (filter pills, Search, Refresh) with an explicit Left/Right focus chain
 * so pressing LEFT on "All" falls through to the TV sidebar instead of trapping focus.
 */
@Composable
private fun DiscoverTopBar(
    selectedFilter: DiscoverFilter,
    watchlistSize: Int,
    isTv: Boolean,
    isRefreshing: Boolean,
    onSelectFilter: (DiscoverFilter) -> Unit,
    onSearchClick: () -> Unit,
    onRefreshClick: () -> Unit,
    filterFocusRequester: FocusRequester,
    topBarRequesters: List<FocusRequester>,
    onFocusFilter: (Int) -> Unit,
) {
    val searchIdx = DiscoverFilter.entries.size
    val refreshIdx = searchIdx + 1
    // On mobile keep primary catalog filters first and horizontally scrollable so All / Movies / TV Shows
    // are never clipped off-screen on narrow phones. TV keeps its explicit Left/Right focus chain order.
    val displayFilters = discoverTopBarFilters(isTv)
    val filterScrollState = rememberScrollState()
    LaunchedEffect(selectedFilter, isTv) {
        if (!isTv && filterScrollState.maxValue > 0) {
            val idx = displayFilters.indexOf(selectedFilter).coerceAtLeast(0)
            val fraction = if (displayFilters.size <= 1) 0f else idx.toFloat() / displayFilters.lastIndex
            filterScrollState.animateScrollTo(
                value = (filterScrollState.maxValue * fraction).toInt(),
                animationSpec = tween(durationMillis = 220, easing = AppleTvEaseOut),
            )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 6.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (isTv) {
                        // Focus-safe padding prevents the left/right scaled edge of "All" or pills from getting clipped!
                        Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                    } else {
                        Modifier
                            .horizontalScroll(filterScrollState)
                            .padding(horizontal = 2.dp, vertical = 4.dp)
                    },
                ),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            displayFilters.forEachIndexed { idx, filter ->
                val filterIdx = filter.ordinal
                val label = if (filter == DiscoverFilter.WATCHLIST && watchlistSize > 0 && isTv) {
                    "${filter.label} ($watchlistSize)"
                } else {
                    filter.label
                }
                val req = if (filterIdx == 0) filterFocusRequester else topBarRequesters[filterIdx]
                val prevFilter = displayFilters.getOrNull(idx - 1)
                val nextFilter = displayFilters.getOrNull(idx + 1)
                DiscoverFilterPill(
                    label = label,
                    selected = selectedFilter == filter,
                    onClick = { onSelectFilter(filter) },
                    compact = !isTv,
                    modifier = Modifier
                        .then(
                            if (isTv) {
                                Modifier
                                    .focusRequester(req)
                                    .onFocusChanged { if (it.hasFocus) onFocusFilter(filterIdx) }
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (ev.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                if (prevFilter != null) {
                                                    val prevReq = if (prevFilter == DiscoverFilter.ALL) {
                                                        filterFocusRequester
                                                    } else {
                                                        topBarRequesters[prevFilter.ordinal]
                                                    }
                                                    runCatching { prevReq.requestFocus() }
                                                    true
                                                } else {
                                                    // Pressing LEFT on "All" opens the left sidebar!
                                                    false
                                                }
                                            }
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                                if (nextFilter != null) {
                                                    runCatching { topBarRequesters[nextFilter.ordinal].requestFocus() }
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            else -> false
                                        }
                                    }
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
        UniversalIconButton(
            icon = Icons.Filled.Search,
            contentDescription = "Search",
            onClick = onSearchClick,
            size = if (isTv) 44.dp else 38.dp,
            iconSize = if (isTv) 21.dp else 19.dp,
            modifier = Modifier
                .focusRequester(topBarRequesters[searchIdx])
                .onPreviewKeyEvent { ev ->
                    if (!isTv || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            runCatching { topBarRequesters[searchIdx - 1].requestFocus() }
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            runCatching { topBarRequesters[refreshIdx].requestFocus() }
                            true
                        }
                        else -> false
                    }
                },
        )
        UniversalIconButton(
            icon = Icons.Filled.Refresh,
            contentDescription = "Refresh catalog",
            isSpinning = isRefreshing,
            onClick = onRefreshClick,
            size = if (isTv) 44.dp else 38.dp,
            iconSize = if (isTv) 21.dp else 19.dp,
            modifier = Modifier
                .focusRequester(topBarRequesters[refreshIdx])
                .onPreviewKeyEvent { ev ->
                    if (!isTv || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            runCatching { topBarRequesters[searchIdx].requestFocus() }
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> true
                        else -> false
                    }
                },
        )
    }
}

/**
 * TV Discover vertical scrolling focus policy:
 * - Items already safely inside the comfortable viewport band don't move (keeps the Hero pinned).
 * - Off-screen / clipped focused items are paged toward the middle-ish region (center around ~56% height)
 *   instead of being parked flush against the bottom edge like a minimal keep-visible scroll.
 */
internal fun calculateTvDiscoverScrollDistance(
    offset: Float,
    size: Float,
    containerSize: Float,
): Float {
    if (containerSize <= 0f) return 0f
    val itemSize = size.coerceAtLeast(0f)
    val comfortTop = containerSize * 0.06f
    val comfortBottom = containerSize * 0.90f
    if (offset >= comfortTop && offset + itemSize <= comfortBottom) return 0f
    // Items taller than the comfortable band fall back to minimal keep-visible scrolling.
    if (itemSize > comfortBottom - comfortTop) {
        return when {
            offset > comfortTop -> offset - comfortTop
            offset + itemSize < comfortBottom -> (offset + itemSize) - comfortBottom
            else -> 0f
        }
    }
    val targetTop = (containerSize * 0.56f - itemSize * 0.5f)
        .coerceIn(containerSize * 0.12f, containerSize * 0.42f)
    return offset - targetTop
}

@OptIn(ExperimentalFoundationApi::class)
private val TvFocusPivotBringIntoViewSpec = object : BringIntoViewSpec {
    // A short, fixed tween avoids the default spring's variable/long tail when stepping through
    // rows, which is a large part of the perceived Up/Down choppiness on low-end TV GPUs.
    override val scrollAnimationSpec: AnimationSpec<Float> = tween(
        durationMillis = 190,
        easing = AppleTvEaseOut,
    )

    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float = calculateTvDiscoverScrollDistance(offset, size, containerSize)
}
