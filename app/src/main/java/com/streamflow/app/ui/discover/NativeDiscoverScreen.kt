package com.streamflow.app.ui.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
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
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.theme.StreamFlowColors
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
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilterName by rememberSaveable { mutableStateOf(DiscoverFilter.ALL.name) }
    var tmdbSearchResults by remember { mutableStateOf<List<StreamContent>>(emptyList()) }
    var isSearchingTmdb by remember { mutableStateOf(false) }

    val selectedFilter = DiscoverFilter.entries.find { it.name == selectedFilterName } ?: DiscoverFilter.ALL
    val formFactor = LocalDeviceFormFactor.current
    val isTv = formFactor == DeviceFormFactor.TV

    val heroFocusRequester = remember { FocusRequester() }
    var hasRequestedInitialFocus by remember { mutableStateOf(false) }

    val posterWidth: Dp = if (isTv) 142.dp else 118.dp
    val posterHeight: Dp = posterWidth * 1.5f
    val density = LocalDensity.current
    val posterWidthPx = with(density) { posterWidth.roundToPx() }
    val posterHeightPx = with(density) { posterHeight.roundToPx() }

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

    val filteredItems = remember(catalog, watchlist, tmdbSearchResults, searchQuery, selectedFilter) {
        val q = searchQuery.trim()
        val showTestStreams = q.contains("test", ignoreCase = true) ||
            q.contains("adaptive", ignoreCase = true) ||
            q.contains("bipbop", ignoreCase = true)

        val base = when (selectedFilter) {
            DiscoverFilter.ALL -> catalog.filter {
                showTestStreams || !it.category.equals("Adaptive Test Streams", ignoreCase = true)
            }
            DiscoverFilter.WATCHLIST -> watchlist
            DiscoverFilter.MOVIES -> catalog.filter { it.contentType == ContentType.MOVIE }
            DiscoverFilter.SERIES -> catalog.filter {
                it.contentType == ContentType.SERIES || it.contentType == ContentType.EPISODE
            }
            DiscoverFilter.LIVE -> catalog.filter {
                it.contentType == ContentType.LIVE_CHANNEL &&
                    (showTestStreams || !it.category.equals("Adaptive Test Streams", ignoreCase = true))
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
        if (q.length >= 2 && tmdbSearchResults.isNotEmpty()) {
            tmdbSearchResults + localMatches
        } else {
            localMatches
        }
    }

    val groupedCategories = remember(filteredItems) {
        filteredItems.groupBy { it.category }.entries.toList()
    }

    // Curated "Picked For You" suggestions from top-rated titles across loaded categories
    val recommendedItems = remember(filteredItems, selectedFilter, searchQuery) {
        if (selectedFilter != DiscoverFilter.ALL || searchQuery.isNotBlank()) {
            emptyList()
        } else {
            val firstRowIds = groupedCategories.firstOrNull()?.value?.mapTo(mutableSetOf()) { it.id }.orEmpty()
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

    // Move initial TV focus directly onto the first row card (no hero banner).
    LaunchedEffect(isTv, groupedCategories.isNotEmpty()) {
        if (isTv && !hasRequestedInitialFocus && groupedCategories.isNotEmpty()) {
            hasRequestedInitialFocus = true
            runCatching { heroFocusRequester.requestFocus() }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = if (isTv) 36.dp else 28.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 20.dp else 16.dp),
    ) {
        // Slim single-row header: title + compact thin search pill + refresh
        item(key = "discover-header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Discover",
                        color = StreamFlowColors.OnBackground,
                        fontSize = if (isTv) 26.sp else 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                    )
                    CompactSearchPill(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        isTv = isTv,
                        modifier = if (isTv) {
                            Modifier
                                .weight(1f, fill = false)
                                .widthIn(max = 360.dp)
                        } else {
                            Modifier.weight(1f)
                        },
                    )
                    UniversalIconButton(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "Refresh catalog",
                        onClick = onRefresh,
                    )
                }

                // Small, clean filter pills
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                        )
                    }
                }
            }
        }

        if (!catalogError.isNullOrBlank()) {
            item(key = "discover-error-banner") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StreamFlowColors.DangerSurface)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = catalogError,
                        color = StreamFlowColors.Danger,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        if ((isLoading && catalog.isEmpty()) || isSearchingTmdb) {
            item(key = "discover-loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        } else {
            if (selectedFilter == DiscoverFilter.ALL && searchQuery.isBlank() && continueWatching.isNotEmpty()) {
                item(key = "discover-continue-watching") {
                    ContinueWatchingRow(
                        items = continueWatching,
                        isTv = isTv,
                        onResume = onResumeContinueWatching,
                        onRemove = onRemoveContinueWatching,
                    )
                }
            }

            if (selectedFilter == DiscoverFilter.ALL && searchQuery.isBlank() && watchlist.isNotEmpty()) {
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
                        modifier = Modifier.padding(vertical = 16.dp),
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
                            firstItemFocusRequester = if (idx == 0 && isTv) heroFocusRequester else null,
                            onSelectContent = onSelectContent,
                        )
                    }
                    // Ranked Top Picks shelf right after the opening row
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
                        color = StreamFlowColors.Muted.copy(alpha = 0.65f),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactSearchPill(
    query: String,
    onQueryChange: (String) -> Unit,
    isTv: Boolean,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)

    Row(
        modifier = modifier
            .height(if (isTv) 36.dp else 34.dp)
            .clip(shape)
            .background(if (isFocused) StreamFlowColors.SurfaceVariant else StreamFlowColors.Surface)
            .border(
                width = 1.dp,
                color = if (isFocused) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.10f),
                shape = shape,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = StreamFlowColors.Muted,
            modifier = Modifier.size(16.dp),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "Search movies, shows, IMDb…",
                    color = StreamFlowColors.Muted.copy(alpha = 0.78f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = StreamFlowColors.OnBackground,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused },
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Clear search",
                tint = StreamFlowColors.Muted,
                modifier = Modifier
                    .size(15.dp)
                    .clickable { onQueryChange("") },
            )
        }
    }
}

@Composable
private fun DiscoverFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> Color.White
        selected -> Color.White.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    val textColor = when {
        isFocused -> Color.Black
        selected -> Color.White
        else -> Color.White.copy(alpha = 0.72f)
    }

    Box(
        modifier = Modifier
            .height(28.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 14.dp,
                focusedScale = 1.05f,
                ringWidth = 0.dp,
            )
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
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
            color = StreamFlowColors.OnBackground,
            fontSize = if (isTv) 20.sp else 16.sp,
            fontWeight = FontWeight.Bold,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = if (isTv) 8.dp else 0.dp, vertical = if (isTv) 10.dp else 0.dp),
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
                cornerRadius = 16.dp,
                focusedScale = 1.06f,
                ringWidth = 2.5.dp,
            )
            .clip(RoundedCornerShape(16.dp))
            .background(if (isFocused) StreamFlowColors.SurfaceVariant else StreamFlowColors.Surface)
            .clickable(onClick = onResume)
            .padding(if (isTv) 16.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = progress.title,
                color = StreamFlowColors.OnBackground,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Remove from Continue Watching",
                tint = StreamFlowColors.Muted,
                modifier = Modifier
                    .size(18.dp)
                    .clickable(onClick = onRemove),
            )
        }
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
                color = StreamFlowColors.Muted,
                fontSize = 11.sp,
                maxLines = 1,
            )
            if (progress.remainingMinutes > 0) {
                Text(
                    text = "${progress.remainingMinutes} min left",
                    color = StreamFlowColors.Muted,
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
    // Warm the Coil memory cache for posters just past the visible window so D-pad scrolling stays smooth.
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
                    .build(),
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 10.dp)) {
        Text(
            text = title,
            color = StreamFlowColors.OnBackground,
            fontSize = if (isTv) 19.sp else 16.sp,
            fontWeight = FontWeight.Bold,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = if (isTv) 6.dp else 0.dp, vertical = if (isTv) 8.dp else 0.dp),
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
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Artwork-only GPU focus scale + crisp white ring (text below stays sharp and aligned)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(PosterAspectRatio)
                .tvFocusEffect(
                    focused = isFocused,
                    cornerRadius = 13.dp,
                    focusedScale = 1.06f,
                    ringWidth = 2.5.dp,
                )
                .clip(RoundedCornerShape(13.dp))
                .background(StreamFlowColors.SurfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Movie,
                contentDescription = null,
                tint = StreamFlowColors.Muted.copy(alpha = 0.55f),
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
                        .background(Color.Black.copy(alpha = 0.72f))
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
                        color = if (isFocused) Color.White else StreamFlowColors.OnBackground,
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
                    color = if (isFocused) Color.White else StreamFlowColors.OnBackground,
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
