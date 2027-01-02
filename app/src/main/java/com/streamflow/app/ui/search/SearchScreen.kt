package com.streamflow.app.ui.search

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.integrations.core.CatalogSearch
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.providers.TmdbCatalogClient
import com.streamflow.app.ui.components.OfflineStatusBanner
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.discover.DiscoverFilterPill
import com.streamflow.app.ui.discover.NativePosterCard
import com.streamflow.app.ui.discover.SearchSuggestionsPanel
import com.streamflow.app.ui.discover.stepCarouselFocus
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val QuickSearchSuggestions = listOf(
    "Action",
    "Sci-Fi",
    "Thriller",
    "Anime",
    "Comedy",
    "Horror",
    "Crime",
    "Drama",
    "Romance",
    "Documentary",
)

private enum class SearchTypeFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("TV Shows"),
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(
    catalog: List<StreamContent>,
    hasTmdbKey: Boolean,
    isOnline: Boolean,
    searchHistory: List<String>,
    onSearchTmdb: suspend (String) -> List<StreamContent>,
    onSaveSearchQuery: (String) -> Unit,
    onRemoveSearchQuery: (String) -> Unit,
    onClearSearchHistory: () -> Unit,
    onSelectContent: (StreamContent) -> Unit,
    modifier: Modifier = Modifier,
    canAutoFocusSearch: Boolean = true,
    isOverlayCovered: Boolean = false,
    onRequestOpenSidebar: (() -> Unit)? = null,
) {
    val formFactor = LocalDeviceFormFactor.current
    val isTv = formFactor == DeviceFormFactor.TV
    var query by rememberSaveable { mutableStateOf("") }
    var selectedFilterName by rememberSaveable { mutableStateOf(SearchTypeFilter.ALL.name) }
    var remoteResults by remember { mutableStateOf<List<StreamContent>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    val searchFieldFocus = remember { FocusRequester() }
    val firstFilterFocus = remember { FocusRequester() }
    val filterRequesters = remember { List(SearchTypeFilter.entries.size) { FocusRequester() } }
    val suggestionRequesters = remember { List(QuickSearchSuggestions.size) { FocusRequester() } }
    val suggestionListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val historyRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val posterFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var lastOpenedContentId by rememberSaveable { mutableStateOf<String?>(null) }
    var wasOverlayCovered by remember { mutableStateOf(false) }
    var hasDoneInitialFocus by rememberSaveable { mutableStateOf(false) }
    val rowScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val isImeVisible = if (isTv) WindowInsets.ime.getBottom(density) > 0 else false

    val selectedFilter = SearchTypeFilter.entries.find { it.name == selectedFilterName } ?: SearchTypeFilter.ALL

    val posterWidth: Dp = if (isTv) 154.dp else 130.dp
    val posterWidthPx = with(density) { posterWidth.roundToPx() }
    val posterHeightPx = with(density) { (posterWidth * 1.5f).roundToPx() }
    val cols = if (isTv) 6 else 3

    LaunchedEffect(canAutoFocusSearch, isTv, isOverlayCovered) {
        if (isOverlayCovered) {
            wasOverlayCovered = true
            return@LaunchedEffect
        }
        if (wasOverlayCovered) {
            wasOverlayCovered = false
            if (isTv) {
                val restoreId = lastOpenedContentId
                val target = restoreId?.let { posterFocusRequesters[it] } ?: firstFilterFocus
                repeat(6) {
                    if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
                    delay(36L)
                }
            }
            return@LaunchedEffect
        }
        if (!canAutoFocusSearch || hasDoneInitialFocus) return@LaunchedEffect
        hasDoneInitialFocus = true
        delay(80L)
        if (isTv) {
            runCatching { firstFilterFocus.requestFocus() }
        } else {
            runCatching { searchFieldFocus.requestFocus() }
        }
    }

    LaunchedEffect(query, hasTmdbKey, isOnline) {
        val q = query.trim()
        val isImdbLookup = q.startsWith("tt", ignoreCase = true) && q.length >= 7
        if (q.length < 2 || (!isOnline && !isImdbLookup) || (!hasTmdbKey && !isImdbLookup)) {
            remoteResults = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        try {
            delay(300L)
            remoteResults = onSearchTmdb(q)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            remoteResults = emptyList()
        } finally {
            isSearching = false
        }
    }

    val results = remember(query, catalog, remoteResults, selectedFilter, isTv) {
        val q = query.trim()
        val base: List<StreamContent>
        val usedFuzzy: Boolean
        if (q.isEmpty()) {
            usedFuzzy = false
            base = catalog
                .asSequence()
                .filter {
                    !it.posterUrl.isNullOrBlank() &&
                        !it.category.equals("Open Cinema", ignoreCase = true) &&
                        !it.category.equals("Adaptive Test Streams", ignoreCase = true)
                }
                .distinctBy { TmdbCatalogClient.stableContentKey(it) }
                .toList()
        } else {
            val local = catalog.filter { CatalogSearch.matches(q, it) }
            val remote = if (CatalogSearch.queryIntent(q) == CatalogSearch.QueryIntent.GENERIC) {
                remoteResults
            } else {
                remoteResults.filter { CatalogSearch.matches(q, it) }
            }
            val exact = (remote + local).distinctBy { TmdbCatalogClient.stableContentKey(it) }
            if (exact.isNotEmpty() || CatalogSearch.queryIntent(q) != CatalogSearch.QueryIntent.GENERIC) {
                usedFuzzy = false
                base = exact
            } else {
                // When TMDB/exact matching misses (e.g. a misspelled title), surface closest matches
                // from the catalog instead of showing a dead "No results" screen.
                val fuzzy = CatalogSearch.fuzzyMatches(
                    rawQuery = q,
                    items = catalog.distinctBy { TmdbCatalogClient.stableContentKey(it) },
                    limit = if (isTv) 18 else 15,
                )
                usedFuzzy = fuzzy.isNotEmpty()
                base = fuzzy
            }
        }
        val filtered = when (selectedFilter) {
            SearchTypeFilter.ALL -> base
            SearchTypeFilter.MOVIES -> base.filter { it.contentType == ContentType.MOVIE }
            SearchTypeFilter.SERIES -> base.filter {
                it.contentType == ContentType.SERIES || it.contentType == ContentType.EPISODE
            }
        }
        val finalList = if (q.isEmpty()) filtered.take(if (isTv) 24 else 18) else filtered
        finalList to usedFuzzy
    }
    val (displayResults, showingFuzzyFallback) = results

    val rows = remember(displayResults, cols) { displayResults.chunked(cols) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = if (isTv) 44.dp else 32.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 14.dp),
    ) {
        item(key = "search-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Search",
                    style = if (isTv) StreamFlowType.screenTitle else StreamFlowType.screenTitleMobile,
                )
                if (isSearching) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (!isOnline) {
            item(key = "search-offline") {
                OfflineStatusBanner(compact = true)
            }
        }

        item(key = "search-input") {
            var isFocused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(16.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isTv) 52.dp else 48.dp)
                    .clip(shape)
                    .background(Color.White.copy(alpha = if (isFocused) 0.14f else 0.09f))
                    .border(
                        width = if (isFocused) 1.5.dp else 1.dp,
                        color = if (isFocused) Color.White.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.10f),
                        shape = shape,
                    )
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = if (isFocused) Color.White else StreamFlowColors.Muted,
                    modifier = Modifier.size(20.dp),
                )
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Movies, TV shows, or IMDb ID (tt...)",
                            color = StreamFlowColors.Muted.copy(alpha = 0.85f),
                            fontSize = if (isTv) 15.sp else 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSaveSearchQuery(query) }),
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = if (isTv) 16.sp else 15.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFieldFocus)
                            .onPreviewKeyEvent { keyEvent ->
                                if (isTv && !isImeVisible && keyEvent.type == KeyEventType.KeyDown) {
                                    when (keyEvent.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                            if (query.isEmpty() && onRequestOpenSidebar != null) {
                                                onRequestOpenSidebar()
                                                return@onPreviewKeyEvent true
                                            }
                                        }
                                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            runCatching { firstFilterFocus.requestFocus() }
                                            return@onPreviewKeyEvent true
                                        }
                                    }
                                }
                                false
                            }
                            .onFocusChanged { isFocused = it.isFocused },
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Clear search",
                        tint = StreamFlowColors.Muted,
                        modifier = Modifier
                            .size(20.dp)
                            .tvClickable { query = "" },
                    )
                }
            }
        }

        item(key = "search-filters") {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = if (isTv) 10.dp else 4.dp, vertical = 6.dp),
            ) {
                itemsIndexed(
                    items = SearchTypeFilter.entries,
                    key = { _, it -> it.name },
                ) { idx, filter ->
                    val req = if (idx == 0) firstFilterFocus else filterRequesters[idx]
                    DiscoverFilterPill(
                        label = filter.label,
                        selected = selectedFilter == filter,
                        onClick = { selectedFilterName = filter.name },
                        modifier = Modifier
                            .focusRequester(req)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                                        if (idx > 0) {
                                            val prev = if (idx - 1 == 0) firstFilterFocus else filterRequesters[idx - 1]
                                            runCatching { prev.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        if (idx < SearchTypeFilter.entries.lastIndex) {
                                            runCatching { filterRequesters[idx + 1].requestFocus() }
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            },
                    )
                }
            }
        }

        if (query.trim().length >= 2 && displayResults.isNotEmpty()) {
            item(key = "search-live-suggestions") {
                SearchSuggestionsPanel(
                    suggestions = displayResults.take(5),
                    onSelectSuggestion = { item ->
                        onSaveSearchQuery(query.ifBlank { item.title })
                        onSelectContent(item)
                    },
                )
            }
        }

        if (query.isBlank()) {
            item(key = "search-quick-suggestions") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Suggestions",
                        color = StreamFlowColors.Muted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    LazyRow(
                        state = suggestionListState,
                        modifier = Modifier
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = if (isTv) 10.dp else 4.dp, vertical = 4.dp),
                    ) {
                        itemsIndexed(QuickSearchSuggestions, key = { _, it -> "qs-$it" }) { idx, term ->
                            DiscoverFilterPill(
                                label = term,
                                selected = false,
                                onClick = {
                                    query = term
                                    onSaveSearchQuery(term)
                                },
                                modifier = Modifier
                                    .focusRequester(suggestionRequesters[idx])
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (ev.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                if (idx > 0) {
                                                    stepCarouselFocus(rowScope, suggestionListState, idx - 1) {
                                                        suggestionRequesters[it]
                                                    }
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> idx >= QuickSearchSuggestions.lastIndex
                                            else -> false
                                        }
                                    },
                            )
                        }
                    }
                }
            }
        }

        if (query.isBlank() && searchHistory.isNotEmpty()) {
            item(key = "search-history") {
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
                        if (isTv) {
                            DiscoverFilterPill(
                                label = "Clear All",
                                selected = false,
                                onClick = onClearSearchHistory,
                                modifier = Modifier.onPreviewKeyEvent { ev ->
                                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> true
                                        else -> false
                                    }
                                },
                            )
                        } else {
                            Text(
                                text = "Clear All",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.tvClickable(onClick = onClearSearchHistory),
                            )
                        }
                    }
                    LazyRow(
                        state = historyListState,
                        modifier = Modifier
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = if (isTv) 10.dp else 4.dp, vertical = 4.dp),
                    ) {
                        itemsIndexed(searchHistory, key = { _, it -> "sh-$it" }) { idx, past ->
                            var chipFocused by remember { mutableStateOf(false) }
                            val chipReq = historyRequesters.getOrPut(past) { FocusRequester() }
                            Row(
                                modifier = Modifier
                                    .height(34.dp)
                                    .focusRequester(chipReq)
                                    .onFocusChanged { chipFocused = it.isFocused }
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (ev.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                                if (idx > 0) {
                                                    stepCarouselFocus(rowScope, historyListState, idx - 1) {
                                                        historyRequesters.getOrPut(searchHistory[it]) { FocusRequester() }
                                                    }
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> idx >= searchHistory.lastIndex
                                            KeyEvent.KEYCODE_DEL,
                                            KeyEvent.KEYCODE_MENU -> {
                                                // Allow removing an individual history item on TV without an inner focus stop.
                                                onRemoveSearchQuery(past)
                                                true
                                            }
                                            else -> false
                                        }
                                    }
                                    .tvFocusEffect(focused = chipFocused, cornerRadius = 17.dp, focusedScale = 1.04f, ringWidth = 0.dp)
                                    .background(if (chipFocused) Color.White else Color(0xFF0E0E12).copy(alpha = 0.68f), RoundedCornerShape(17.dp))
                                    .border(
                                        width = 1.dp,
                                        color = if (chipFocused) Color.Transparent else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(17.dp),
                                    )
                                    .tvClickable {
                                        query = past
                                        onSaveSearchQuery(past)
                                    }
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.History,
                                    contentDescription = null,
                                    tint = if (chipFocused) Color.Black else StreamFlowColors.Muted,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = past,
                                    color = if (chipFocused) Color.Black else Color.White.copy(alpha = 0.92f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Remove $past",
                                    tint = if (chipFocused) Color.Black.copy(alpha = 0.6f) else StreamFlowColors.Muted,
                                    modifier = Modifier
                                        .size(13.dp)
                                        .then(if (!isTv) Modifier.tvClickable { onRemoveSearchQuery(past) } else Modifier),
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "search-results-label") {
            Text(
                text = when {
                    query.isBlank() -> "Trending & Popular"
                    showingFuzzyFallback -> "Closest matches (${displayResults.size})"
                    else -> "Results (${displayResults.size})"
                },
                style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
            )
        }

        if (rows.isEmpty() && !isSearching) {
            item(key = "search-empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = StreamFlowColors.Muted.copy(alpha = 0.5f),
                        modifier = Modifier.size(36.dp),
                    )
                    Text(
                        text = if (query.isNotBlank()) "No results found for \"$query\"" else "Search movies, series, or paste an IMDb ID",
                        color = StreamFlowColors.Muted,
                        fontSize = 14.sp,
                    )
                }
            }
        } else {
            itemsIndexed(
                items = rows,
                key = { rowIdx, _ -> "search-row-$rowIdx" },
                contentType = { _, _ -> "poster-grid-row" },
            ) { rowIdx, rowItems ->
                val rowRequesters = remember(rowIdx, rowItems.size) { List(rowItems.size) { FocusRequester() } }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (isTv) 10.dp else 2.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 10.dp),
                ) {
                    rowItems.forEachIndexed { colIdx, content ->
                        val cardReq = posterFocusRequesters.getOrPut(content.id) { rowRequesters[colIdx] }
                        NativePosterCard(
                            content = content,
                            posterWidth = null,
                            posterWidthPx = posterWidthPx,
                            posterHeightPx = posterHeightPx,
                            rankNumber = null,
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(cardReq)
                                .onPreviewKeyEvent { ev ->
                                    if (!isTv || ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                            if (colIdx > 0) {
                                                val prevId = rowItems[colIdx - 1].id
                                                val prevReq = posterFocusRequesters[prevId] ?: rowRequesters[colIdx - 1]
                                                runCatching { prevReq.requestFocus() }
                                                true
                                            } else {
                                                // Only column 0 opens the left sidebar
                                                false
                                            }
                                        }
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                            if (colIdx < rowItems.lastIndex) {
                                                val nextId = rowItems[colIdx + 1].id
                                                val nextReq = posterFocusRequesters[nextId] ?: rowRequesters[colIdx + 1]
                                                runCatching { nextReq.requestFocus() }
                                            }
                                            true
                                        }
                                        else -> false
                                    }
                                },
                            onClick = {
                                lastOpenedContentId = content.id
                                if (query.isNotBlank()) onSaveSearchQuery(query)
                                onSelectContent(content)
                            },
                        )
                    }
                    repeat(cols - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
