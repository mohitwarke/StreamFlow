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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.core.common.UrlValidationResult
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.data.repository.NativeSourceInfo
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.theme.StreamFlowColors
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
    nativeSources: List<NativeSourceInfo>,
    tmdbApiKey: String,
    isLoading: Boolean,
    catalogError: String? = null,
    onSelectContent: (StreamContent) -> Unit,
    onRefresh: () -> Unit,
    onSaveTmdbApiKey: (String) -> Unit,
    onSearchTmdb: suspend (String) -> List<StreamContent>,
    onAddM3uSource: (name: String, url: String) -> Unit,
    onDeleteNativeSource: (NativeSourceInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilterName by rememberSaveable { mutableStateOf(DiscoverFilter.ALL.name) }
    var showAddM3uDialog by remember { mutableStateOf(false) }
    var showTmdbKeyDialog by remember { mutableStateOf(false) }
    var tmdbSearchResults by remember { mutableStateOf<List<StreamContent>>(emptyList()) }
    var isSearchingTmdb by remember { mutableStateOf(false) }

    val selectedFilter = DiscoverFilter.entries.find { it.name == selectedFilterName } ?: DiscoverFilter.ALL
    val hasTmdbKey = tmdbApiKey.isNotBlank()
    val formFactor = LocalDeviceFormFactor.current

    LaunchedEffect(searchQuery, tmdbApiKey) {
        val q = searchQuery.trim()
        val isImdbLookup = q.startsWith("tt", ignoreCase = true) && q.length >= 7
        if ((!hasTmdbKey && !isImdbLookup) || q.length < 2) {
            tmdbSearchResults = emptyList()
            isSearchingTmdb = false
            return@LaunchedEffect
        }
        isSearchingTmdb = true
        delay(450L)
        tmdbSearchResults = onSearchTmdb(q)
        isSearchingTmdb = false
    }

    val filteredItems = remember(catalog, watchlist, tmdbSearchResults, searchQuery, selectedFilter) {
        val base = when (selectedFilter) {
            DiscoverFilter.ALL -> catalog
            DiscoverFilter.WATCHLIST -> watchlist
            DiscoverFilter.MOVIES -> catalog.filter { it.contentType == ContentType.MOVIE }
            DiscoverFilter.SERIES -> catalog.filter {
                it.contentType == ContentType.SERIES || it.contentType == ContentType.EPISODE
            }
            DiscoverFilter.LIVE -> catalog.filter { it.contentType == ContentType.LIVE_CHANNEL }
        }
        val q = searchQuery.trim()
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "discover-header") {
            if (formFactor == DeviceFormFactor.TV) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Discover",
                            color = StreamFlowColors.OnBackground,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (hasTmdbKey) {
                                "100% Native 60 FPS Catalogue • TMDB Connected"
                            } else {
                                "100% Native UI • Connect your free TMDB key for full Movies & TV catalog"
                            },
                            color = StreamFlowColors.Muted,
                            fontSize = 13.sp,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UniversalIconButton(
                            icon = Icons.Filled.Refresh,
                            contentDescription = "Refresh catalog",
                            onClick = onRefresh,
                        )
                        UniversalActionButton(
                            label = if (hasTmdbKey) "TMDB ✓" else "TMDB Key",
                            icon = Icons.Filled.Key,
                            isPrimary = !hasTmdbKey,
                            isHighlighted = hasTmdbKey,
                            onClick = { showTmdbKeyDialog = true },
                        )
                        UniversalActionButton(
                            label = "Add M3U",
                            icon = Icons.Filled.Add,
                            onClick = { showAddM3uDialog = true },
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Discover",
                            color = StreamFlowColors.OnBackground,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (hasTmdbKey) {
                                "Native Catalogue • TMDB Connected"
                            } else {
                                "Connect your TMDB key for Movies & TV catalog"
                            },
                            color = StreamFlowColors.Muted,
                            fontSize = 13.sp,
                        )
                    }
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        item {
                            UniversalIconButton(
                                icon = Icons.Filled.Refresh,
                                contentDescription = "Refresh catalog",
                                onClick = onRefresh,
                            )
                        }
                        item {
                            UniversalActionButton(
                                label = if (hasTmdbKey) "TMDB ✓" else "TMDB Key",
                                icon = Icons.Filled.Key,
                                isPrimary = !hasTmdbKey,
                                isHighlighted = hasTmdbKey,
                                onClick = { showTmdbKeyDialog = true },
                            )
                        }
                        item {
                            UniversalActionButton(
                                label = "Add M3U",
                                icon = Icons.Filled.Add,
                                onClick = { showAddM3uDialog = true },
                            )
                        }
                    }
                }
            }
        }

        item(key = "discover-search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search movies, channels, or categories", color = StreamFlowColors.Muted) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = StreamFlowColors.Muted) },
                singleLine = true,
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
        }

        item(key = "discover-filters") {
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

        if (nativeSources.isNotEmpty()) {
            item(key = "discover-m3u-sources") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your M3U Sources (select to remove)",
                        color = StreamFlowColors.Muted,
                        fontSize = 12.sp,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(nativeSources, key = { it.id }) { source ->
                            UniversalActionButton(
                                label = source.name,
                                icon = Icons.Filled.Delete,
                                onClick = { onDeleteNativeSource(source) },
                            )
                        }
                    }
                }
            }
        }

        if ((isLoading && catalog.isEmpty()) || isSearchingTmdb) {
            item(key = "discover-loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = StreamFlowColors.Primary)
                }
            }
        } else {
            if (selectedFilter == DiscoverFilter.ALL && searchQuery.isBlank() && watchlist.isNotEmpty()) {
                item(key = "discover-watchlist-row") {
                    NativePosterCarousel(
                        title = "My Watchlist",
                        items = watchlist,
                        onSelectContent = onSelectContent,
                    )
                }
            }

            if (groupedCategories.isEmpty()) {
                item(key = "discover-empty") {
                    Text(
                        text = if (selectedFilter == DiscoverFilter.WATCHLIST) {
                            "Your Watchlist is empty. Open any title and select + Watchlist."
                        } else {
                            "No matching titles found."
                        },
                        color = StreamFlowColors.Muted,
                        fontSize = 15.sp,
                    )
                }
            } else {
                groupedCategories.forEach { (categoryTitle, itemsInGroup) ->
                    item(key = "cat-$categoryTitle") {
                        NativePosterCarousel(
                            title = categoryTitle,
                            items = itemsInGroup,
                            onSelectContent = onSelectContent,
                        )
                    }
                }
            }

            if (hasTmdbKey) {
                item(key = "tmdb-attribution") {
                    Text(
                        text = "Powered by TMDB • This product uses the TMDB API but is not endorsed or certified by TMDB.",
                        color = StreamFlowColors.Muted,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }

    if (showAddM3uDialog) {
        AddM3uSourceDialog(
            onDismiss = { showAddM3uDialog = false },
            onSave = { name, url ->
                onAddM3uSource(name, url)
                showAddM3uDialog = false
            },
        )
    }

    if (showTmdbKeyDialog) {
        TmdbApiKeyDialog(
            currentKey = tmdbApiKey,
            onDismiss = { showTmdbKeyDialog = false },
            onSave = { key ->
                onSaveTmdbApiKey(key)
                showTmdbKeyDialog = false
            },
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
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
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
    val isTmdbPoster = content.sourceId == "tmdb"
    val cardWidth = if (isTmdbPoster) 152.dp else 184.dp
    val imageHeight = if (isTmdbPoster) 204.dp else 106.dp

    Column(
        modifier = Modifier
            .width(cardWidth)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isFocused) StreamFlowColors.SurfaceVariant else StreamFlowColors.Surface)
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                color = if (isFocused) StreamFlowColors.FocusBorder else StreamFlowColors.CardBorder,
                shape = RoundedCornerShape(12.dp),
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(imageHeight)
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
                            modifier = Modifier.size(34.dp),
                        )
                    },
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    tint = StreamFlowColors.Muted,
                    modifier = Modifier.size(34.dp),
                )
            }

            content.rating?.let { score ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(StreamFlowColors.Background.copy(alpha = 0.86f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "★ %.1f".format(score),
                        color = StreamFlowColors.FavoriteGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(StreamFlowColors.Background.copy(alpha = 0.86f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = content.contentType.label,
                    color = StreamFlowColors.Primary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = content.title,
                color = StreamFlowColors.OnBackground,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(
                    content.releaseYear?.toString(),
                    content.sourceName,
                ).joinToString(" • "),
                color = StreamFlowColors.Muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AddM3uSourceDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, url: String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 520.dp)
                .padding(horizontal = 16.dp)
                .background(StreamFlowColors.Surface, RoundedCornerShape(16.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Add M3U / IPTV Playlist",
                color = StreamFlowColors.OnBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Paste any public or personal .m3u / .m3u8 playlist URL to browse channels & movies natively.",
                color = StreamFlowColors.Muted,
                fontSize = 13.sp,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(firstFocus),
            )
            OutlinedTextField(
                value = urlInput,
                onValueChange = {
                    urlInput = it
                    errorMessage = null
                },
                label = { Text("Playlist URL (https://...)") },
                singleLine = true,
                isError = errorMessage != null,
                modifier = Modifier.fillMaxWidth(),
            )
            errorMessage?.let { msg ->
                Text(text = msg, color = StreamFlowColors.Danger, fontSize = 12.sp)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                UniversalActionButton(label = "Cancel", onClick = onDismiss)
                UniversalActionButton(
                    label = "Add Source",
                    isPrimary = true,
                    onClick = {
                        when (val result = UrlValidator.validateAndNormalize(urlInput)) {
                            is UrlValidationResult.Valid -> onSave(name, result.normalizedUrl)
                            is UrlValidationResult.Invalid -> errorMessage = result.reason
                        }
                    },
                )
            }
        }
    }
}

@Composable
fun TmdbApiKeyDialog(
    currentKey: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var apiKey by remember(currentKey) { mutableStateOf(currentKey) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 520.dp)
                .padding(horizontal = 16.dp)
                .background(StreamFlowColors.Surface, RoundedCornerShape(16.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "TMDB API Key (v3)",
                color = StreamFlowColors.OnBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Stored strictly locally on this device to unlock 60 FPS native Trending, Movies, TV Shows, Search, and Trailers.",
                color = StreamFlowColors.Muted,
                fontSize = 13.sp,
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("Paste TMDB API Key") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(firstFocus),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                if (currentKey.isNotBlank()) {
                    UniversalActionButton(
                        label = "Clear",
                        onClick = { onSave("") },
                    )
                }
                UniversalActionButton(label = "Cancel", onClick = onDismiss)
                UniversalActionButton(
                    label = "Save Key",
                    isPrimary = true,
                    onClick = { onSave(apiKey.trim()) },
                )
            }
        }
    }
}
