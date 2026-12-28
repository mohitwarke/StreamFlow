package com.streamflow.app.ui.discover

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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

private enum class DiscoverFilter(val label: String) {
    ALL("All"),
    WATCHLIST("Watchlist"),
    MOVIES("Movies"),
    SERIES("TV Shows"),
    LIVE("Live TV"),
}

private const val PosterAspectRatio = 2f / 3f

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NativeDiscoverScreen(
    catalog: List<StreamContent>,
    watchlist: List<StreamContent>,
    continueWatching: List<PlaybackProgress>,
    hasTmdbKey: Boolean,
    isLoading: Boolean,
    catalogError: String? = null,
    onSelectContent: (StreamContent) -> Unit,
    onResumeContinueWatching: (PlaybackProgress) -> Unit,
    onRemoveContinueWatching: (PlaybackProgress) -> Unit,
    onRefresh: () -> Unit,
    onSearchTmdb: suspend (String) -> List<StreamContent>,
    modifier: Modifier = Modifier,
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
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var selectedFilterName by rememberSaveable { mutableStateOf(DiscoverFilter.ALL.name) }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var tmdbSearchResults by remember { mutableStateOf<List<StreamContent>>(emptyList()) }
    var isSearchingTmdb by remember { mutableStateOf(false) }
    var remoteCategoryItems by remember { mutableStateOf<List<StreamContent>>(emptyList()) }
    var categoryError by remember { mutableStateOf<String?>(null) }
    var categoryRetryNonce by remember { mutableStateOf(0) }
    var categoryRequestToken by remember { mutableStateOf(0L) }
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
    var wasOverlayCovered by remember { mutableStateOf(false) }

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
        catalog.associate { it.id to homeGenreTags(it) }
    }

    val availableGenres = remember(catalog, genreTagsById, selectedFilter, hasTmdbKey) {
        if (selectedFilter == DiscoverFilter.WATCHLIST || selectedFilter == DiscoverFilter.LIVE) {
            return@remember emptyList()
        }
        val hidden = setOf("Adaptive Test Streams", "Open Cinema")
        val counts = mutableMapOf<String, Int>()
        catalog.forEach { item ->
            if (item.category in hidden) return@forEach
            val matchesFilter = when (selectedFilter) {
                DiscoverFilter.MOVIES -> item.contentType == ContentType.MOVIE
                DiscoverFilter.SERIES -> item.contentType == ContentType.SERIES || item.contentType == ContentType.EPISODE
                else -> true
            }
            if (!matchesFilter) return@forEach
            (genreTagsById[item.id] ?: emptySet()).forEach { tag ->
                counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
        TmdbCatalogClient.supportedGenres(activeContentTypeFilter)
            .filter { genre -> hasTmdbKey || (counts[genre] ?: 0) > 0 }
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
    ) {
        val q = searchQuery.trim()
        val showAdaptiveTestStreams = q.contains("test", ignoreCase = true) ||
            q.contains("adaptive", ignoreCase = true) ||
            q.contains("bipbop", ignoreCase = true)
        val showOpenCinema = q.contains("open cinema", ignoreCase = true) ||
            (q.contains("open", ignoreCase = true) && q.contains("cinema", ignoreCase = true))
        val isVisibleBuiltIn: (StreamContent) -> Boolean = { item ->
            when {
                item.category.equals("Adaptive Test Streams", ignoreCase = true) -> showAdaptiveTestStreams
                item.category.equals("Open Cinema", ignoreCase = true) -> showOpenCinema
                else -> true
            }
        }

        val base = when (selectedFilter) {
            DiscoverFilter.ALL -> catalog.filter(isVisibleBuiltIn)
            DiscoverFilter.WATCHLIST -> watchlist
            DiscoverFilter.MOVIES -> catalog.filter {
                isVisibleBuiltIn(it) && it.contentType == ContentType.MOVIE
            }
            DiscoverFilter.SERIES -> catalog.filter {
                isVisibleBuiltIn(it) &&
                    (it.contentType == ContentType.SERIES || it.contentType == ContentType.EPISODE)
            }
            DiscoverFilter.LIVE -> catalog.filter {
                isVisibleBuiltIn(it) && it.contentType == ContentType.LIVE_CHANNEL
            }
        }
        val localMatches = if (q.isEmpty()) {
            base
        } else {
            base.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.category.contains(q, ignoreCase = true) ||
                    it.sourceName.contains(q, ignoreCase = true) ||
                    (it.imdbId?.contains(q, ignoreCase = true) == true) ||
                    (it.tmdbId?.toString() == q) ||
                    it.alternativeTitles.any { alt -> alt.contains(q, ignoreCase = true) }
            }
        }
        val combined = if (q.length >= 2 && tmdbSearchResults.isNotEmpty()) {
            tmdbSearchResults + localMatches
        } else {
            localMatches
        }
        if (selectedCategoryName != null && q.isEmpty()) {
            val remoteFiltered = when (selectedFilter) {
                DiscoverFilter.MOVIES -> remoteCategoryItems.filter { it.contentType == ContentType.MOVIE }
                DiscoverFilter.SERIES -> remoteCategoryItems.filter {
                    it.contentType == ContentType.SERIES || it.contentType == ContentType.EPISODE
                }
                DiscoverFilter.WATCHLIST -> emptyList()
                DiscoverFilter.LIVE -> emptyList()
                DiscoverFilter.ALL -> remoteCategoryItems
            }
            val localInCategory = if (isLoadingCategory) {
                emptyList()
            } else {
                combined.filter { item ->
                    val tags = genreTagsById[item.id] ?: homeGenreTags(item)
                    selectedCategoryName in tags
                }
            }
            (remoteFiltered + localInCategory).distinctBy { TmdbCatalogClient.stableContentKey(it) }
        } else if (q.isNotEmpty()) {
            combined.distinctBy { TmdbCatalogClient.stableContentKey(it) }
        } else {
            // Keep full multi-row Movies & TV Shows shelves rich; NativePosterCarousel deduplicates per shelf.
            combined
        }
    }

    val searchSuggestions = remember(searchQuery, filteredItems, tmdbSearchResults) {
        val q = searchQuery.trim()
        if (q.length < 2) {
            emptyList()
        } else {
            (tmdbSearchResults + filteredItems)
                .distinctBy { it.tmdbId?.takeIf { id -> id > 0 }?.let { id -> "${it.contentType.name}-$id" } ?: it.id }
                .take(6)
        }
    }

    val groupedCategories = remember(filteredItems, selectedCategoryName, searchQuery) {
        val selectedCategory = selectedCategoryName
        if (selectedCategory != null && searchQuery.isBlank()) {
            if (filteredItems.isEmpty()) emptyList() else listOf(selectedCategory to filteredItems)
        } else {
            filteredItems
                .groupBy { it.category.ifBlank { "Featured" } }
                .map { it.key to it.value }
                .sortedWith(
                    compareBy<Pair<String, List<StreamContent>>> { (name, _) ->
                        val idx = DiscoverShelfOrder.indexOf(name)
                        if (idx >= 0) idx else DiscoverShelfOrder.size
                    }.thenBy { it.first },
                )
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
    val showSkeleton = (isLoading && catalog.isEmpty()) || isSearchingTmdb

    // Once catalog rows render on first launch, hand TV focus to the first poster card.
    LaunchedEffect(isTv, showSkeleton, groupedCategories.isNotEmpty(), isOverlayCovered) {
        if (isTv && !isOverlayCovered && !hasRequestedInitialFocus && !showSkeleton && groupedCategories.isNotEmpty()) {
            hasRequestedInitialFocus = true
            runCatching { initialFocusRequester.requestFocus() }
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
        contentPadding = PaddingValues(bottom = if (isTv) 40.dp else 28.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 22.dp else 18.dp),
    ) {
        item(key = "discover-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                    icon = if (showSearch) Icons.Filled.Close else Icons.Filled.Search,
                    contentDescription = if (showSearch) "Close search" else "Search",
                    onClick = {
                        if (showSearch) {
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

        item(key = "discover-filters", contentType = "filters") {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = if (isTv) 2.dp else 0.dp, vertical = 2.dp),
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

        if (!isOnline) {
            item(key = "discover-offline-banner", contentType = "banner") {
                OfflineStatusBanner()
            }
        }

        if (!catalogError.isNullOrBlank() && isOnline) {
            item(key = "discover-error-banner", contentType = "banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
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
                            onSelectCategory = { category ->
                                selectedCategoryName = if (selectedCategoryName == category) null else category
                            },
                            onClear = { selectedCategoryName = null },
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
                        onSelectCategory = { category ->
                            selectedCategoryName = if (selectedCategoryName == category) null else category
                        },
                        onClear = { selectedCategoryName = null },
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
                        modifier = Modifier.fillMaxWidth(),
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
                            .padding(horizontal = if (isTv) 4.dp else 0.dp),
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
                                onSelectCategory = { category ->
                                    selectedCategoryName = if (selectedCategoryName == category) null else category
                                },
                                onClear = { selectedCategoryName = null },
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
                                    onSelectCategory = { category ->
                                        selectedCategoryName = if (selectedCategoryName == category) null else category
                                    },
                                    onClear = { selectedCategoryName = null },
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
                        onSelectCategory = { category ->
                            selectedCategoryName = if (selectedCategoryName == category) null else category
                        },
                        onClear = { selectedCategoryName = null },
                    )
                }
            }

            if (hasTmdbItems) {
                item(key = "tmdb-attribution") {
                    Text(
                        text = "Metadata by TMDB",
                        color = StreamFlowColors.Muted.copy(alpha = 0.55f),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    focusRequester: FocusRequester,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.09f))
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = if (isFocused) Color.White.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.08f),
                shape = shape,
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = StreamFlowColors.Muted,
            modifier = Modifier.size(18.dp),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "Search movies, shows, or IMDb ID",
                    color = StreamFlowColors.Muted.copy(alpha = 0.8f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { isFocused = it.isFocused },
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Clear search",
                tint = StreamFlowColors.Muted,
                modifier = Modifier
                    .size(18.dp)
                    .tvClickable { onQueryChange("") },
            )
        }
    }
}

@Composable
private fun SearchHistoryStrip(
    history: List<String>,
    onSelectQuery: (String) -> Unit,
    onRemoveQuery: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Recent Searches",
                color = StreamFlowColors.Muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Clear",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.tvClickable(onClick = onClearAll),
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
        ) {
            items(history, key = { "hist-$it" }, contentType = { "search-hist" }) { past ->
                var focused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .onFocusChanged { focused = it.isFocused }
                        .tvFocusEffect(focused = focused, cornerRadius = 16.dp, focusedScale = 1.04f, ringWidth = 0.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (focused) Color.White else Color.White.copy(alpha = 0.08f))
                        .tvClickable { onSelectQuery(past) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = if (focused) Color.Black else StreamFlowColors.Muted,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = past,
                        color = if (focused) Color.Black else Color.White.copy(alpha = 0.90f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Remove $past",
                        tint = if (focused) Color.Black.copy(alpha = 0.6f) else StreamFlowColors.Muted,
                        modifier = Modifier
                            .size(13.dp)
                            .tvClickable { onRemoveQuery(past) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchSuggestionsPanel(
    suggestions: List<StreamContent>,
    onSelectSuggestion: (StreamContent) -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1A1A20).copy(alpha = 0.94f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
            .padding(vertical = 4.dp),
    ) {
        suggestions.forEach { item ->
            var focused by remember { mutableStateOf(false) }
            val meta = remember(item.releaseYear, item.contentType) {
                listOfNotNull(item.releaseYear?.toString(), item.contentType.label).joinToString(" • ")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .background(if (focused) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                    .tvClickable { onSelectSuggestion(item) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val thumbUrl = item.posterUrl?.takeIf { it.isNotBlank() }
                Box(
                    modifier = Modifier
                        .size(width = 30.dp, height = 44.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(StreamFlowColors.SurfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (thumbUrl != null) {
                        AsyncImage(
                            model = remember(thumbUrl) {
                                ImageRequest.Builder(context)
                                    .data(thumbUrl)
                                    .size(90, 132)
                                    .crossfade(false)
                                    .build()
                            },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Movie,
                            contentDescription = null,
                            tint = StreamFlowColors.Muted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            color = StreamFlowColors.Muted,
                            fontSize = 11.sp,
                            maxLines = 1,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = StreamFlowColors.Muted.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CategoriesShelf(
    genres: List<String>,
    selectedCategory: String?,
    isLoading: Boolean,
    isTv: Boolean,
    onSelectCategory: (String) -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Categories",
                    style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
                )
                if (isLoading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            if (selectedCategory != null) {
                DiscoverFilterPill(
                    label = "Clear: $selectedCategory  ✕",
                    selected = true,
                    onClick = onClear,
                )
            }
        }
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 12.dp else 10.dp),
            contentPadding = PaddingValues(horizontal = if (isTv) 8.dp else 2.dp, vertical = 6.dp),
        ) {
            items(
                items = genres,
                key = { "category-chip-$it" },
                contentType = { "genre-card" },
            ) { category ->
                AppleTvGenreCard(
                    genre = category,
                    selected = selectedCategory == category,
                    isTv = isTv,
                    onClick = { onSelectCategory(category) },
                )
            }
        }
    }
}

@Composable
private fun AppleTvGenreCard(
    genre: String,
    selected: Boolean,
    isTv: Boolean,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val style = remember(genre) { genreVisualStyle(genre) }
    val restBrush = remember(style.startColor, style.endColor, selected) {
        Brush.linearGradient(
            listOf(
                style.startColor.copy(alpha = if (selected) 1f else 0.92f),
                style.endColor.copy(alpha = if (selected) 1f else 0.95f),
            ),
        )
    }
    val activeBrush = remember {
        Brush.linearGradient(listOf(Color(0xFFF5F5F7), Color(0xFFE5E5EA)))
    }

    val borderColor = when {
        isFocused -> Color.White
        selected -> Color.White.copy(alpha = 0.85f)
        else -> Color.White.copy(alpha = 0.18f)
    }
    val textColor = if (isFocused) Color.Black else Color.White

    Box(
        modifier = Modifier
            .width(if (isTv) 168.dp else 142.dp)
            .height(if (isTv) 76.dp else 64.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 18.dp,
                focusedScale = 1.045f,
                ringWidth = 0.dp,
            )
            .clip(RoundedCornerShape(18.dp))
            .background(if (isFocused) activeBrush else restBrush)
            .border(
                width = if (isFocused || selected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(18.dp),
            )
            .tvClickable(onClick = onClick),
    ) {
        Icon(
            imageVector = style.icon,
            contentDescription = null,
            tint = if (isFocused) Color.Black.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.28f),
            modifier = Modifier
                .padding(end = 10.dp, bottom = 8.dp)
                .size(if (isTv) 38.dp else 30.dp)
                .align(Alignment.BottomEnd),
        )
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = genre,
                color = textColor,
                fontSize = if (isTv) 15.sp else 14.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (selected && !isFocused) {
                Text(
                    text = "Active",
                    color = Color.White.copy(alpha = 0.90f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private data class GenreVisualStyle(
    val startColor: Color,
    val endColor: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

private val DiscoverShelfOrder: List<String> = listOf(
    "Trending Today",
    "Trending TV Shows",
    "Now Playing",
    "Popular Movies",
    "Top Rated Movies",
    "Popular TV Shows",
    "Top Rated TV Shows",
    "Action & Adventure",
    "Sci-Fi & Fantasy",
    "Thriller & Mystery",
    "Crime Movies",
    "Drama Movies",
    "Comedy",
    "Horror Movies",
    "Romance",
    "Family Movies",
    "Documentaries",
    "Action & Adventure TV",
    "Sci-Fi & Fantasy TV",
    "Drama Series",
    "Crime & Mystery TV",
    "Comedy Series",
    "Anime & Animation",
)

private fun genreVisualStyle(genre: String): GenreVisualStyle = when (genre.lowercase()) {
    "action", "action & adventure" -> GenreVisualStyle(Color(0xFFD9382E), Color(0xFF8C1D18), Icons.Filled.Bolt)
    "adventure" -> GenreVisualStyle(Color(0xFFE07A16), Color(0xFF8A3E0A), Icons.Filled.Public)
    "sci-fi" -> GenreVisualStyle(Color(0xFF0A66D6), Color(0xFF082E6B), Icons.Filled.RocketLaunch)
    "fantasy" -> GenreVisualStyle(Color(0xFF6B3FD9), Color(0xFF331A75), Icons.Filled.AutoAwesome)
    "thriller" -> GenreVisualStyle(Color(0xFF198599), Color(0xFF0D4452), Icons.Filled.Visibility)
    "mystery" -> GenreVisualStyle(Color(0xFF2860B8), Color(0xFF142D5C), Icons.Filled.Search)
    "comedy" -> GenreVisualStyle(Color(0xFFD4920A), Color(0xFF7A4E04), Icons.Filled.SentimentVerySatisfied)
    "drama" -> GenreVisualStyle(Color(0xFF9C35C4), Color(0xFF4F1866), Icons.Filled.TheaterComedy)
    "crime" -> GenreVisualStyle(Color(0xFF6E5B46), Color(0xFF33291E), Icons.Filled.LocalMovies)
    "horror" -> GenreVisualStyle(Color(0xFFA81523), Color(0xFF4A0A10), Icons.Filled.Visibility)
    "romance" -> GenreVisualStyle(Color(0xFFD62B5E), Color(0xFF731433), Icons.Filled.Favorite)
    "anime" -> GenreVisualStyle(Color(0xFF1C85C9), Color(0xFF0B3C61), Icons.Filled.AutoAwesome)
    "animation" -> GenreVisualStyle(Color(0xFF2B9CB8), Color(0xFF134D61), Icons.Filled.AutoAwesome)
    "family" -> GenreVisualStyle(Color(0xFF219653), Color(0xFF0F4D2A), Icons.Filled.Favorite)
    "documentary" -> GenreVisualStyle(Color(0xFF1F8A4C), Color(0xFF0D4224), Icons.Filled.Public)
    "war" -> GenreVisualStyle(Color(0xFF5D6B53), Color(0xFF2B3325), Icons.Filled.Public)
    "western" -> GenreVisualStyle(Color(0xFFAD622D), Color(0xFF572E11), Icons.Filled.Public)
    else -> GenreVisualStyle(Color(0xFF42424D), Color(0xFF1E1E26), Icons.Filled.Movie)
}

@Composable
private fun DiscoverFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> Color.White
        selected -> Color.White.copy(alpha = 0.20f)
        else -> Color.White.copy(alpha = 0.07f)
    }
    val textColor = when {
        isFocused -> Color.Black
        selected -> Color.White
        else -> Color.White.copy(alpha = 0.72f)
    }

    Box(
        modifier = modifier
            .height(30.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 15.dp,
                focusedScale = 1.06f,
                ringWidth = 0.dp,
            )
            .clip(RoundedCornerShape(15.dp))
            .background(bgColor)
            .tvClickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun DesktopSkeletonBox(width: Dp, height: Dp, radius: Dp) {
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(radius))
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.05f)),
                ),
            ),
    )
}

@Composable
private fun DiscoverSkeleton(isTv: Boolean, posterWidth: Dp) {
    val posterHeight = posterWidth * 1.5f
    Column(verticalArrangement = Arrangement.spacedBy(if (isTv) 20.dp else 16.dp)) {
        repeat(3) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .width(if (isTv) 190.dp else 130.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.08f)),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    repeat(if (isTv) 7 else 4) {
                        DesktopSkeletonBox(width = posterWidth, height = posterHeight, radius = 13.dp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ContinueWatchingRow(
    items: List<PlaybackProgress>,
    isTv: Boolean,
    focusRequesterForKey: (String) -> FocusRequester,
    onResume: (PlaybackProgress) -> Unit,
    onRemove: (PlaybackProgress) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 10.dp)) {
        Text(
            text = "Continue Watching",
            style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            contentPadding = PaddingValues(horizontal = if (isTv) 10.dp else 2.dp, vertical = if (isTv) 12.dp else 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 12.dp),
        ) {
            items(items, key = { it.mediaKey }) { progress ->
                ContinueWatchingCard(
                    progress = progress,
                    isTv = isTv,
                    modifier = Modifier.focusRequester(focusRequesterForKey("cw-${progress.mediaKey}")),
                    onResume = { onResume(progress) },
                    onRemove = { onRemove(progress) },
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    progress: PlaybackProgress,
    isTv: Boolean,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val fraction = if (progress.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0.03f, 1f)
    } else {
        0.15f
    }

    Column(
        modifier = modifier
            .width(if (isTv) 250.dp else 210.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 18.dp,
                focusedScale = 1.06f,
                ringWidth = 1.5.dp,
            )
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    if (isFocused) {
                        listOf(Color(0xFF3A3A42), Color(0xFF232329))
                    } else {
                        listOf(Color(0xFF2B2B32), Color(0xFF1B1B20))
                    },
                ),
            )
            .tvClickable(onClick = onResume)
            .padding(if (isTv) 16.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = progress.displayHost,
                    color = Color.White.copy(alpha = 0.66f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Remove from Continue Watching",
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier
                    .size(18.dp)
                    .tvClickable(onClick = onRemove),
            )
        }
        Text(
            text = progress.title,
            color = Color.White,
            fontSize = if (isTv) 15.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        LinearProgressIndicator(
            progress = { fraction },
            color = Color.White,
            trackColor = Color.White.copy(alpha = 0.16f),
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${formatMinutesSeconds(progress.positionMs)} watched",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 11.sp,
                maxLines = 1,
            )
            if (progress.remainingMinutes > 0) {
                Text(
                    text = "${progress.remainingMinutes} min left",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun NativePosterCarousel(
    title: String,
    items: List<StreamContent>,
    isTv: Boolean,
    posterWidth: Dp,
    posterWidthPx: Int,
    posterHeightPx: Int,
    ranked: Boolean,
    firstItemFocusRequester: FocusRequester?,
    focusRequesterForKey: (String) -> FocusRequester,
    onSelectContent: (StreamContent) -> Unit,
) {
    val uniqueItems = remember(items) { items.distinctBy { it.id } }

    Column(verticalArrangement = Arrangement.spacedBy(if (isTv) 7.dp else 9.dp)) {
        Text(
            text = title,
            style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            contentPadding = PaddingValues(horizontal = if (isTv) 10.dp else 2.dp, vertical = if (isTv) 12.dp else 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 12.dp),
        ) {
            itemsIndexed(
                items = uniqueItems,
                key = { _, item -> "$title-${item.id}" },
                contentType = { _, _ -> "poster" },
            ) { idx, content ->
                val cardKey = "$title-${content.id}"
                val cardRequester = remember(cardKey, idx, firstItemFocusRequester) {
                    if (idx == 0 && firstItemFocusRequester != null) {
                        firstItemFocusRequester
                    } else {
                        focusRequesterForKey(cardKey)
                    }
                }
                NativePosterCard(
                    content = content,
                    posterWidth = posterWidth,
                    posterWidthPx = posterWidthPx,
                    posterHeightPx = posterHeightPx,
                    rankNumber = if (ranked) idx + 1 else null,
                    modifier = Modifier.focusRequester(cardRequester),
                    onClick = { onSelectContent(content) },
                )
            }
        }
    }
}

@Composable
private fun NativePosterCard(
    content: StreamContent,
    posterWidth: Dp?,
    posterWidthPx: Int,
    posterHeightPx: Int,
    rankNumber: Int?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val posterUrl = content.posterUrl?.takeIf { it.isNotBlank() }
    val imageModel = remember(posterUrl, posterWidthPx, posterHeightPx) {
        posterUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .placeholderMemoryCacheKey(url)
                .size(posterWidthPx, posterHeightPx)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }
    val meta = remember(content.releaseYear, content.contentType) {
        listOfNotNull(
            content.releaseYear?.toString(),
            content.contentType.label,
        ).joinToString("  \u2022  ")
    }
    val ratingText = remember(content.rating) {
        content.rating?.takeIf { it > 0.0 }?.let { String.format(java.util.Locale.US, "%.1f", it) }
    }

    Column(
        modifier = modifier
            .then(if (posterWidth != null) Modifier.width(posterWidth) else Modifier.fillMaxWidth())
            .onFocusChanged { isFocused = it.isFocused }
            .tvClickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Artwork-only GPU focus scale + lift; text below stays sharp and aligned.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(PosterAspectRatio)
                .tvFocusEffect(
                    focused = isFocused,
                    cornerRadius = 14.dp,
                    focusedScale = 1.045f,
                    ringWidth = 2.5.dp,
                )
                .clip(RoundedCornerShape(14.dp))
                .background(StreamFlowColors.SurfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Movie,
                contentDescription = null,
                tint = StreamFlowColors.Muted.copy(alpha = 0.5f),
                modifier = Modifier.size(34.dp),
            )
            if (imageModel != null) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = content.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            ratingText?.let { formatted ->
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = StreamFlowColors.FavoriteGold,
                        modifier = Modifier.size(10.dp),
                    )
                    Text(
                        text = formatted,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        if (rankNumber != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.padding(horizontal = 2.dp),
            ) {
                Text(
                    text = "$rankNumber",
                    color = Color.White.copy(alpha = 0.42f),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 24.sp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = content.title,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = meta,
                        color = StreamFlowColors.Muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = content.title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    color = StreamFlowColors.Muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun formatMinutesSeconds(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    return if (h > 0L) "${h}h ${m}m" else "${m}m"
}

// Canonical genres shown as home category chips, ordered by popularity/discovery priority.
private val CanonicalHomeGenres = listOf(
    "Action", "Thriller", "Sci-Fi", "Comedy", "Drama", "Crime", "Mystery",
    "Adventure", "Animation", "Anime", "Romance", "Horror", "Fantasy",
    "Family", "Documentary", "War", "Western",
)

// Maps TMDB genre names and curated row labels to canonical home genre tags.
private val GenreAliasMap: Map<String, List<String>> = mapOf(
    "science fiction" to listOf("Sci-Fi"),
    "sci-fi" to listOf("Sci-Fi"),
    "sci fi" to listOf("Sci-Fi"),
    "sci-fi & fantasy" to listOf("Sci-Fi", "Fantasy"),
    "action & adventure" to listOf("Action", "Adventure"),
    "thriller & mystery" to listOf("Thriller", "Mystery"),
    "anime & animation" to listOf("Anime", "Animation"),
    "documentaries" to listOf("Documentary"),
    "documentary" to listOf("Documentary"),
    "kids" to listOf("Family"),
    "war & politics" to listOf("War"),
)

private fun homeGenreTags(item: StreamContent): Set<String> {
    val tags = linkedSetOf<String>()
    fun addTag(raw: String) {
        val clean = raw.trim()
        if (clean.isEmpty()) return
        val lower = clean.lowercase()
        GenreAliasMap[lower]?.let { mapped ->
            tags.addAll(mapped)
            return
        }
        CanonicalHomeGenres.firstOrNull { it.equals(clean, ignoreCase = true) }?.let { tags.add(it) }
    }
    item.genres.forEach(::addTag)
    addTag(item.category)
    // Keyword fallback for curated/scraper row labels like "Latest Action Movies".
    val categoryLower = item.category.lowercase()
    if (categoryLower.isNotBlank()) {
        CanonicalHomeGenres.forEach { genre ->
            if (categoryLower.contains(genre.lowercase())) tags.add(genre)
        }
        if (categoryLower.contains("science fiction")) tags.add("Sci-Fi")
        if (categoryLower.contains("anime")) tags.add("Anime")
        if (categoryLower.contains("documentar")) tags.add("Documentary")
    }
    return tags
}
