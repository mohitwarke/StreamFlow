package com.streamflow.app.ui.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalIconButton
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

    val featuredItem = remember(filteredItems, selectedFilter, searchQuery) {
        if (selectedFilter != DiscoverFilter.ALL || searchQuery.isNotBlank()) {
            null
        } else {
            filteredItems.firstOrNull { !it.backdropUrl.isNullOrBlank() }
                ?: filteredItems.firstOrNull { !it.posterUrl.isNullOrBlank() }
        }
    }

    val hasTmdbItems = remember(catalog) { catalog.any { it.sourceId == "tmdb" } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Minimal top header — source/addon/M3U management lives strictly in Sources.
        item(key = "discover-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Discover",
                    color = StreamFlowColors.OnBackground,
                    fontSize = if (isTv) 30.sp else 24.sp,
                    fontWeight = FontWeight.Bold,
                )
                UniversalIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "Refresh catalog",
                    onClick = onRefresh,
                )
            }
        }

        // Clean search bar + filter pills
        item(key = "discover-search-and-filters") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search movies, shows, or IMDb ID", color = StreamFlowColors.Muted) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = StreamFlowColors.Muted) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Clear search",
                                tint = StreamFlowColors.Muted,
                                modifier = Modifier.clickable { searchQuery = "" },
                            )
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = StreamFlowColors.OnBackground,
                        unfocusedTextColor = StreamFlowColors.OnSurface,
                        focusedContainerColor = StreamFlowColors.Surface,
                        unfocusedContainerColor = StreamFlowColors.Surface,
                        focusedBorderColor = StreamFlowColors.FocusBorder,
                        unfocusedBorderColor = StreamFlowColors.CardBorder,
                        cursorColor = StreamFlowColors.Primary,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(DiscoverFilter.entries, key = { it.name }) { filter ->
                        val label = if (filter == DiscoverFilter.WATCHLIST && watchlist.isNotEmpty()) {
                            "${filter.label} (${watchlist.size})"
                        } else {
                            filter.label
                        }
                        UniversalActionButton(
                            label = label,
                            isHighlighted = selectedFilter == filter,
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(StreamFlowColors.DangerSurface)
                        .border(1.dp, StreamFlowColors.Danger, RoundedCornerShape(12.dp))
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
                        .padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = StreamFlowColors.Primary)
                }
            }
        } else {
            if (featuredItem != null) {
                item(key = "discover-hero") {
                    FeaturedSpotlightCard(
                        content = featuredItem,
                        isTv = isTv,
                        onClick = { onSelectContent(featuredItem) },
                    )
                }
            }

            if (selectedFilter == DiscoverFilter.ALL && searchQuery.isBlank() && continueWatching.isNotEmpty()) {
                item(key = "discover-continue-watching") {
                    ContinueWatchingRow(
                        items = continueWatching,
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
                            onSelectContent = onSelectContent,
                        )
                    }
                    // Place personalized suggestions right after the opening row like Netflix / Prime Video
                    if (idx == 0 && recommendedItems.size >= 4) {
                        item(key = "discover-recommended") {
                            NativePosterCarousel(
                                title = "Top Picks For You",
                                items = recommendedItems,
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
private fun FeaturedSpotlightCard(
    content: StreamContent,
    isTv: Boolean,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val imageUrl = content.backdropUrl ?: content.posterUrl
    val borderColor = if (isFocused) StreamFlowColors.FocusBorder else StreamFlowColors.CardBorder

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (isTv) 250.dp else 210.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(StreamFlowColors.Surface)
            .border(if (isFocused) 2.5.dp else 1.dp, borderColor, RoundedCornerShape(18.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick),
    ) {
        if (!imageUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(imageUrl)
                    .size(780, 440)
                    .build(),
                contentDescription = content.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0x80000000),
                            Color(0xE6000000),
                        ),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .widthIn(max = 620.dp)
                .padding(if (isTv) 22.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(StreamFlowColors.Primary.copy(alpha = 0.25f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "FEATURED",
                    color = StreamFlowColors.Primary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                )
            }
            Text(
                text = content.title,
                color = Color.White,
                fontSize = if (isTv) 26.sp else 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(
                    content.rating?.let { "★ %.1f".format(it) },
                    content.releaseYear?.toString(),
                    content.contentType.label,
                ).joinToString("  •  "),
                color = StreamFlowColors.Primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            if (!content.description.isNullOrBlank()) {
                Text(
                    text = content.description,
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = StreamFlowColors.Primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Watch & Details",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ContinueWatchingRow(
    items: List<PlaybackProgress>,
    onResume: (PlaybackProgress) -> Unit,
    onRemove: (PlaybackProgress) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Continue Watching",
            color = StreamFlowColors.OnBackground,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.mediaKey }) { progress ->
                ContinueWatchingCard(
                    progress = progress,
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
    onResume: () -> Unit,
    onRemove: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val fraction = if (progress.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0.03f, 1f)
    } else {
        0.15f
    }
    val borderColor = if (isFocused) StreamFlowColors.FocusBorder else StreamFlowColors.CardBorder

    Column(
        modifier = Modifier
            .width(230.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isFocused) StreamFlowColors.SurfaceVariant else StreamFlowColors.Surface)
            .border(if (isFocused) 2.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onResume)
            .padding(14.dp),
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
                    .size(16.dp)
                    .clickable(onClick = onRemove),
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            color = StreamFlowColors.Primary,
            trackColor = StreamFlowColors.CardBorder,
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
        )
        Text(
            text = "${formatMinutesSeconds(progress.positionMs)} watched",
            color = StreamFlowColors.Muted,
            fontSize = 11.sp,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun NativePosterCarousel(
    title: String,
    items: List<StreamContent>,
    onSelectContent: (StreamContent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            color = StreamFlowColors.OnBackground,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items, key = { "$title-${it.id}" }) { content ->
                NativePosterCard(
                    content = content,
                    onClick = { onSelectContent(content) },
                )
            }
        }
    }
}

@Composable
private fun NativePosterCard(
    content: StreamContent,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val borderColor = if (isFocused) StreamFlowColors.FocusBorder else StreamFlowColors.CardBorder

    Column(
        modifier = Modifier
            .width(152.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isFocused) StreamFlowColors.SurfaceVariant else StreamFlowColors.Surface)
            .border(if (isFocused) 2.5.dp else 1.dp, borderColor, RoundedCornerShape(14.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(206.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StreamFlowColors.Background),
            contentAlignment = Alignment.Center,
        ) {
            if (!content.posterUrl.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(content.posterUrl)
                        .size(342, 513)
                        .build(),
                    contentDescription = content.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    error = {
                        Icon(
                            imageVector = Icons.Filled.Movie,
                            contentDescription = null,
                            tint = StreamFlowColors.Muted,
                            modifier = Modifier.size(36.dp),
                        )
                    },
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    tint = StreamFlowColors.Muted,
                    modifier = Modifier.size(36.dp),
                )
            }
            content.rating?.takeIf { it > 0.0 }?.let { rating ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "★ %.1f".format(rating),
                        color = StreamFlowColors.FavoriteGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = content.title,
                color = StreamFlowColors.OnBackground,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(
                    content.releaseYear?.toString(),
                    content.contentType.label,
                ).joinToString(" • "),
                color = StreamFlowColors.Muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatMinutesSeconds(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    return if (h > 0L) "${h}h ${m}m" else "${m}m"
}
