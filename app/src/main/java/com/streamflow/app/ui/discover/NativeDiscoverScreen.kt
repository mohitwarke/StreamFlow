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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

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
    onAutoRefresh: () -> Unit = onRefresh,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var selectedFilterName by rememberSaveable { mutableStateOf(DiscoverFilter.ALL.name) }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var tmdbSearchResults by remember { mutableStateOf<List<StreamContent>>(emptyList()) }
    var isSearchingTmdb by remember { mutableStateOf(false) }

    val selectedFilter = DiscoverFilter.entries.find { it.name == selectedFilterName } ?: DiscoverFilter.ALL
    val formFactor = LocalDeviceFormFactor.current
    val isTv = formFactor == DeviceFormFactor.TV

    val initialFocusRequester = remember { FocusRequester() }
    val filterFocusRequester = remember { FocusRequester() }
    val searchFocusRequester = remember { FocusRequester() }
    var hasRequestedInitialFocus by remember { mutableStateOf(false) }

    // Thumbnail sizes stay unchanged (142dp TV / 118dp mobile).
    val posterWidth: Dp = if (isTv) 142.dp else 118.dp
    val posterHeight: Dp = posterWidth * 1.5f
    val density = LocalDensity.current
    val posterWidthPx = with(density) { posterWidth.roundToPx() }
    val posterHeightPx = with(density) { posterHeight.roundToPx() }

    // Keep TV focus on the Discover content from the very first frame (never on the sidebar rail).
    LaunchedEffect(isTv) {
        if (isTv) {
            runCatching { filterFocusRequester.requestFocus() }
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
            delay(450L)
            tmdbSearchResults = onSearchTmdb(q)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            tmdbSearchResults = emptyList()
        } finally {
            isSearchingTmdb = false
        }
    }

    // Precompute genre tags per catalog item so home category chips (Action, Thriller, etc.)
    // aggregate across every shelf (TMDB rows + scrapers) instead of matching a single row title.
    val genreTagsById = remember(catalog) {
        catalog.associate { it.id to homeGenreTags(it) }
    }

    val availableGenres = remember(catalog, genreTagsById) {
        val hidden = setOf("Adaptive Test Streams", "Open Cinema")
        val counts = mutableMapOf<String, Int>()
        catalog.forEach { item ->
            if (item.category in hidden) return@forEach
            homeGenreTags(item).forEach { tag ->
                counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
        CanonicalHomeGenres.filter { (counts[it] ?: 0) > 0 }
    }

    val filteredItems = remember(catalog, watchlist, tmdbSearchResults, searchQuery, selectedFilter, selectedCategoryName, genreTagsById) {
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
            combined.filter { item ->
                val tags = genreTagsById[item.id] ?: homeGenreTags(item)
                selectedCategoryName in tags
            }
        } else {
            combined
        }
    }

    val groupedCategories = remember(filteredItems, selectedCategoryName, searchQuery) {
        val selectedCategory = selectedCategoryName
        if (selectedCategory != null && searchQuery.isBlank()) {
            if (filteredItems.isEmpty()) emptyList() else listOf(selectedCategory to filteredItems)
        } else {
            filteredItems.groupBy { it.category }.map { it.key to it.value }
        }
    }

    LaunchedEffect(availableGenres, selectedCategoryName) {
        if (selectedCategoryName != null && selectedCategoryName !in availableGenres) {
            selectedCategoryName = null
        }
    }

    // Curated "Top Picks" suggestions from top-rated titles across loaded categories.
    val recommendedItems = remember(filteredItems, selectedFilter, searchQuery, selectedCategoryName) {
        if (selectedFilter != DiscoverFilter.ALL || searchQuery.isNotBlank() || selectedCategoryName != null) {
            emptyList()
        } else {
            val firstRowIds = groupedCategories.firstOrNull()?.second?.mapTo(mutableSetOf()) { it.id }.orEmpty()
            filteredItems
                .asSequence()
                .filter { it.id !in firstRowIds && !it.posterUrl.isNullOrBlank() }
                .sortedByDescending { it.rating ?: 0.0 }
                .distinctBy { it.tmdbId ?: it.id.hashCode() }
                .take(14)
                .toList()
        }
    }

    val hasTmdbItems = remember(catalog) { catalog.any { it.sourceId == "tmdb" } }
    val showSkeleton = (isLoading && catalog.isEmpty()) || isSearchingTmdb

    // Once catalog rows render, hand TV focus to the first poster card.
    LaunchedEffect(isTv, showSkeleton, groupedCategories.isNotEmpty()) {
        if (isTv && !hasRequestedInitialFocus && !showSkeleton && groupedCategories.isNotEmpty()) {
            hasRequestedInitialFocus = true
            runCatching { initialFocusRequester.requestFocus() }
        }
    }

    LazyColumn(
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
            item(key = "discover-search-field") {
                SearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    focusRequester = searchFocusRequester,
                )
            }
        }

        item(key = "discover-filters") {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = if (isTv) 2.dp else 0.dp, vertical = 2.dp),
            ) {
                items(DiscoverFilter.entries, key = { it.name }) { filter ->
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

        if (searchQuery.isBlank() && availableGenres.isNotEmpty()) {
            item(key = "discover-categories") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Categories",
                        style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
                    )
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = if (isTv) 2.dp else 0.dp, vertical = 2.dp),
                    ) {
                        item(key = "category-chip-all") {
                            DiscoverFilterPill(
                                label = "All",
                                selected = selectedCategoryName == null,
                                onClick = { selectedCategoryName = null },
                            )
                        }
                        items(availableGenres, key = { "category-chip-$it" }) { category ->
                            DiscoverFilterPill(
                                label = category,
                                selected = selectedCategoryName == category,
                                onClick = {
                                    selectedCategoryName = if (selectedCategoryName == category) null else category
                                },
                            )
                        }
                    }
                }
            }
        }

        if (!catalogError.isNullOrBlank()) {
            item(key = "discover-error-banner") {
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

        if (showSkeleton) {
            item(key = "discover-skeleton") {
                DiscoverSkeleton(isTv = isTv, posterWidth = posterWidth)
            }
        } else {
            if (selectedFilter == DiscoverFilter.ALL && searchQuery.isBlank() && selectedCategoryName == null && continueWatching.isNotEmpty()) {
                item(key = "discover-continue-watching") {
                    ContinueWatchingRow(
                        items = continueWatching,
                        isTv = isTv,
                        onResume = onResumeContinueWatching,
                        onRemove = onRemoveContinueWatching,
                    )
                }
            }

            if (selectedFilter == DiscoverFilter.ALL && searchQuery.isBlank() && selectedCategoryName == null && watchlist.isNotEmpty()) {
                item(key = "discover-watchlist-row") {
                    NativePosterCarousel(
                        title = "Watchlist",
                        items = watchlist,
                        isTv = isTv,
                        posterWidth = posterWidth,
                        posterWidthPx = posterWidthPx,
                        posterHeightPx = posterHeightPx,
                        ranked = false,
                        firstItemFocusRequester = null,
                        onSelectContent = onSelectContent,
                    )
                }
            }

            if (groupedCategories.isEmpty()) {
                item(key = "discover-empty") {
                    Text(
                        text = if (selectedFilter == DiscoverFilter.WATCHLIST) {
                            "Your watchlist is empty. Open any title to save it here."
                        } else {
                            "No matching titles found."
                        },
                        color = StreamFlowColors.Muted,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                }
            } else {
                groupedCategories.forEachIndexed { idx, (categoryTitle, itemsInGroup) ->
                    item(key = "cat-$categoryTitle") {
                        NativePosterCarousel(
                            title = categoryTitle,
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
                            onSelectContent = onSelectContent,
                        )
                    }
                    if (idx == 0 && recommendedItems.size >= 4) {
                        item(key = "discover-recommended") {
                            NativePosterCarousel(
                                title = "Top Picks For You",
                                items = recommendedItems,
                                isTv = isTv,
                                posterWidth = posterWidth,
                                posterWidthPx = posterWidthPx,
                                posterHeightPx = posterHeightPx,
                                ranked = true,
                                firstItemFocusRequester = null,
                                onSelectContent = onSelectContent,
                            )
                        }
                    }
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
private fun DiscoverFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.White
            selected -> Color.White.copy(alpha = 0.20f)
            else -> Color.White.copy(alpha = 0.07f)
        },
        animationSpec = tween(180),
        label = "discoverPillBg",
    )
    val textColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.Black
            selected -> Color.White
            else -> Color.White.copy(alpha = 0.72f)
        },
        animationSpec = tween(180),
        label = "discoverPillText",
    )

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
    onResume: (PlaybackProgress) -> Unit,
    onRemove: (PlaybackProgress) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 10.dp)) {
        Text(
            text = "Continue Watching",
            style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = if (isTv) 10.dp else 2.dp, vertical = if (isTv) 12.dp else 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 12.dp),
        ) {
            items(items, key = { it.mediaKey }) { progress ->
                ContinueWatchingCard(
                    progress = progress,
                    isTv = isTv,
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
) {
    var isFocused by remember { mutableStateOf(false) }
    val fraction = if (progress.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0.03f, 1f)
    } else {
        0.15f
    }

    Column(
        modifier = Modifier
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
    onSelectContent: (StreamContent) -> Unit,
) {
    // Warm Coil for the next posters in the shelf at the exact display size.
    val context = LocalContext.current
    val preloadUrls = remember(items) {
        items.asSequence()
            .mapNotNull { it.posterUrl?.takeIf(String::isNotBlank) }
            .distinct()
            .drop(2)
            .take(8)
            .toList()
    }
    LaunchedEffect(preloadUrls) {
        if (preloadUrls.isEmpty()) return@LaunchedEffect
        val loader = context.imageLoader
        preloadUrls.forEach { url ->
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(url)
                    .size(posterWidthPx, posterHeightPx)
                    .crossfade(false)
                    .build(),
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(if (isTv) 7.dp else 9.dp)) {
        Text(
            text = title,
            style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = if (isTv) 10.dp else 2.dp, vertical = if (isTv) 12.dp else 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 12.dp),
        ) {
            items(
                count = items.size,
                key = { idx -> "$title-${items[idx].id}" },
            ) { idx ->
                val content = items[idx]
                val itemModifier = if (idx == 0 && firstItemFocusRequester != null) {
                    Modifier.focusRequester(firstItemFocusRequester)
                } else {
                    Modifier
                }
                NativePosterCard(
                    content = content,
                    posterWidth = posterWidth,
                    posterWidthPx = posterWidthPx,
                    posterHeightPx = posterHeightPx,
                    rankNumber = if (ranked) idx + 1 else null,
                    modifier = itemModifier,
                    onClick = { onSelectContent(content) },
                )
            }
        }
    }
}

@Composable
private fun NativePosterCard(
    content: StreamContent,
    posterWidth: Dp,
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
                .size(posterWidthPx, posterHeightPx)
                .crossfade(false)
                .build()
        }
    }
    val meta = listOfNotNull(
        content.releaseYear?.toString(),
        content.contentType.label,
    ).joinToString("  \u2022  ")

    Column(
        modifier = modifier
            .width(posterWidth)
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
                    focusedScale = 1.07f,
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
            content.rating?.takeIf { it > 0.0 }?.let { rating ->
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
                        text = "%.1f".format(rating),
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
