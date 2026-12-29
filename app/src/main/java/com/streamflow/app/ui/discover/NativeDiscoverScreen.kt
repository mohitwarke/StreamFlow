package com.streamflow.app.ui.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalMovies
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SentimentVerySatisfied
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import android.os.SystemClock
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
import com.streamflow.app.ui.components.OfflineStatusBanner
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val PosterAspectRatio = 2f / 3f

@OptIn(ExperimentalComposeUiApi::class)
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
    val searchFocusRequester = remember { FocusRequester() }
    var hasRequestedInitialFocus by rememberSaveable { mutableStateOf(false) }
    var lastFocusedItemKey by rememberSaveable { mutableStateOf<String?>(null) }
    val cardFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val genreFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var wasOverlayCovered by remember { mutableStateOf(false) }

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

    // Thumbnail sizes stay unchanged (142dp TV / 118dp mobile).
    val posterWidth: Dp = if (isTv) 142.dp else 118.dp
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

    // Restore focus directly to the last card (or top filter pill when at top) when returning from the TV sidebar.
    LaunchedEffect(isTv, restoreFocusSignal) {
        if (!isTv || restoreFocusSignal == 0 || isOverlayCovered) return@LaunchedEffect
        val target = if (outerListState.firstVisibleItemIndex == 0 && lastFocusedItemKey == null) {
            filterFocusRequester
        } else {
            lastFocusedItemKey?.let { cardFocusRequesters[it] } ?: filterFocusRequester
        }
        repeat(4) {
            if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
            if (runCatching { filterFocusRequester.requestFocus() }.isSuccess) return@LaunchedEffect
            if (runCatching { initialFocusRequester.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(32L)
        }
    }

    // Restore focus directly to the exact movie/series/card the user opened when returning from Details/Player.
    LaunchedEffect(isTv, isOverlayCovered) {
        if (isOverlayCovered) {
            wasOverlayCovered = true
        } else if (wasOverlayCovered) {
            wasOverlayCovered = false
            if (isTv) {
                val targetRequester = lastFocusedItemKey?.let { cardFocusRequesters[it] }
                    ?: initialFocusRequester
                repeat(5) {
                    if (runCatching { targetRequester.requestFocus() }.isSuccess) return@LaunchedEffect
                    delay(40L)
                }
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

    LaunchedEffect(searchQuery, hasTmdbKey) {
        val q = searchQuery.trim()
        val isImdbLookup = q.startsWith("tt", ignoreCase = true) && q.length >= 7
        if ((!hasTmdbKey && !isImdbLookup) || q.length < 2) {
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
        if (cached != null && cached.items.isNotEmpty() && categoryRetryNonce == 0) {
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

    val groupedCategories = remember(filteredItems, selectedCategoryName, searchQuery) {
        buildDiscoverGroupedCategories(
            filteredItems = filteredItems,
            selectedCategoryName = selectedCategoryName,
            searchQuery = searchQuery,
        )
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
    val showSkeleton = (isLoading && catalog.isEmpty()) || isSearchingTmdb

    val heroItems = remember(catalog, recommendations, selectedFilter, searchQuery, selectedCategoryName) {
        if (selectedFilter != DiscoverFilter.ALL || searchQuery.isNotBlank() || selectedCategoryName != null) {
            emptyList()
        } else {
            (recommendations.items + catalog)
                .asSequence()
                .filter { !it.backdropUrl.isNullOrBlank() }
                .sortedByDescending { it.rating ?: 0.0 }
                .distinctBy { TmdbCatalogClient.stableContentKey(it) }
                .take(6)
                .toList()
        }
    }
    val shelfStartPad = if (isTv) 74.dp else 16.dp
    val shelfEndPad = if (isTv) 20.dp else 16.dp
    val showFullBleedHero = heroItems.isNotEmpty() && !showSkeleton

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
                    initialFocusRequester.requestFocus()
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

    LazyColumn(
        state = outerListState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = if (isTv) 44.dp else 32.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 20.dp else 16.dp),
    ) {
        if (showFullBleedHero) {
            item(key = "discover-apple-hero", contentType = "hero") {
                AppleTvHeroBanner(
                    items = heroItems,
                    isTv = isTv,
                    autoRotate = isTv && !isOverlayCovered,
                    startPadding = shelfStartPad,
                    endPadding = shelfEndPad,
                    onPlay = { item ->
                        lastFocusedItemKey = "hero"
                        onSelectContent(item)
                    },
                    onSelectDetails = { item ->
                        lastFocusedItemKey = "hero"
                        onSelectContent(item)
                    },
                    topBarOverlay = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LazyRow(
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRestorer(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(vertical = 2.dp),
                            ) {
                                items(
                                    items = DiscoverFilter.entries,
                                    key = { "hero-filter-${it.name}" },
                                    contentType = { "filter-pill" },
                                ) { filter ->
                                    val label = if (filter == DiscoverFilter.WATCHLIST && watchlist.isNotEmpty()) {
                                        "${filter.label} (${watchlist.size})"
                                    } else {
                                        filter.label
                                    }
                                    DiscoverFilterPill(
                                        label = label,
                                        selected = selectedFilter == filter,
                                        onClick = { selectedFilterName = filter.name },
                                        modifier = if (filter == DiscoverFilter.ALL) {
                                            Modifier.focusRequester(filterFocusRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                                }
                            }
                            UniversalIconButton(
                                icon = Icons.Filled.Search,
                                contentDescription = "Search",
                                onClick = {
                                    if (onOpenSearch != null) {
                                        onOpenSearch()
                                    } else {
                                        showSearch = true
                                    }
                                },
                            )
                            UniversalIconButton(
                                icon = Icons.Filled.Refresh,
                                contentDescription = "Refresh catalog",
                                onClick = onRefresh,
                            )
                        }
                    },
                )
            }
        } else {
            item(key = "discover-header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = shelfStartPad,
                            end = shelfEndPad,
                            top = if (isTv) 12.dp else 10.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Discover",
                        style = if (isTv) StreamFlowType.screenTitle else StreamFlowType.screenTitleMobile,
                    )
                    if (isSearchingTmdb) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    UniversalIconButton(
                        icon = if (showSearch && onOpenSearch == null) Icons.Filled.Close else Icons.Filled.Search,
                        contentDescription = if (showSearch && onOpenSearch == null) "Close search" else "Search",
                        onClick = {
                            if (onOpenSearch != null) {
                                onOpenSearch()
                            } else if (showSearch) {
                                showSearch = false
                                searchQuery = ""
                            } else {
                                showSearch = true
                            }
                        },
                    )
                    UniversalIconButton(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "Refresh catalog",
                        onClick = onRefresh,
                    )
                }
            }
        }

        if (showSearch) {
            item(key = "discover-search-field", contentType = "search") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SearchField(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onSubmit = { onSaveSearchQuery(searchQuery) },
                        focusRequester = searchFocusRequester,
                    )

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

        if (!showFullBleedHero) {
            item(key = "discover-filters", contentType = "filters") {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(start = shelfStartPad, end = shelfEndPad, top = 2.dp, bottom = 2.dp),
                ) {
                    items(
                        items = DiscoverFilter.entries,
                        key = { it.name },
                        contentType = { "filter-pill" },
                    ) { filter ->
                        val label = if (filter == DiscoverFilter.WATCHLIST && watchlist.isNotEmpty()) {
                            "${filter.label} (${watchlist.size})"
                        } else {
                            filter.label
                        }
                        DiscoverFilterPill(
                            label = label,
                            selected = selectedFilter == filter,
                            onClick = { selectedFilterName = filter.name },
                            modifier = if (filter == DiscoverFilter.ALL) {
                                Modifier.focusRequester(filterFocusRequester)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
        }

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

            if (selectedFilter == DiscoverFilter.ALL && searchQuery.isBlank() && selectedCategoryName == null && continueWatching.isNotEmpty()) {
                sectionsRendered++
                item(key = "discover-continue-watching", contentType = "cw-row") {
                    ContinueWatchingRow(
                        items = continueWatching,
                        isTv = isTv,
                        focusRequesterForKey = { key ->
                            cardFocusRequesters.getOrPut(key) { FocusRequester() }
                        },
                        onResume = { progress ->
                            lastFocusedItemKey = "cw-${progress.mediaKey}"
                            onResumeContinueWatching(progress)
                        },
                        onRemove = onRemoveContinueWatching,
                    )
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
                        onSelectContent = { item ->
                            lastFocusedItemKey = "Watchlist-${item.id}"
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
                        Text(
                            text = if (selectedFilter == DiscoverFilter.WATCHLIST) {
                                "Your watchlist is empty. Open any title to save it here."
                            } else if (!isOnline) {
                                "Catalog is offline right now — cached items will appear once reconnected."
                            } else if (selectedCategoryName != null) {
                                "No titles found in $selectedCategoryName."
                            } else {
                                "No matching titles found."
                            },
                            color = StreamFlowColors.Muted,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(vertical = 18.dp),
                        )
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
                                    initialFocusRequester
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
                                    .focusRequester(cardReq),
                                onClick = {
                                    lastFocusedItemKey = cardKey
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
                            onSelectContent = { item ->
                                if (searchQuery.isNotBlank()) onSaveSearchQuery(searchQuery)
                                lastFocusedItemKey = "$categoryTitle-${item.id}"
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
                                onSelectContent = { item ->
                                    lastFocusedItemKey = "$recommendedShelfTitle-${item.id}"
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
