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
import androidx.compose.material.icons.filled.Info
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

/**
 * Full-bleed Apple TV-style hero banner matching the reference layout:
 * edge-to-edge artwork fading smoothly into AMOLED black at the bottom,
 * lower-left title/meta/actions (Play capsule + icon buttons), and centered pagination dots.
 */
@Composable
internal fun AppleTvHeroBanner(
    items: List<StreamContent>,
    isTv: Boolean,
    autoRotate: Boolean,
    startPadding: Dp,
    endPadding: Dp,
    onPlay: (StreamContent) -> Unit,
    onSelectDetails: (StreamContent) -> Unit,
    modifier: Modifier = Modifier,
    topBarOverlay: (@Composable () -> Unit)? = null,
) {
    val uniqueItems = remember(items) {
        items.distinctBy { TmdbCatalogClient.stableContentKey(it) }.take(6)
    }
    if (uniqueItems.isEmpty()) return
    var index by remember(uniqueItems) { mutableIntStateOf(0) }
    var isFocused by remember { mutableStateOf(false) }
    val safeIndex = index.coerceIn(0, uniqueItems.lastIndex)

    LaunchedEffect(uniqueItems, autoRotate, isFocused) {
        if (!autoRotate || isFocused || uniqueItems.size <= 1) return@LaunchedEffect
        while (true) {
            delay(8_000L)
            index = (index + 1) % uniqueItems.size
        }
    }

    val item = uniqueItems[safeIndex]
    val context = LocalContext.current
    val imageUrl = item.backdropUrl ?: item.posterUrl
    val imageRequest = remember(imageUrl, context) {
        imageUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .placeholderMemoryCacheKey(url)
                .size(1280, 720)
                .allowHardware(true)
                .crossfade(260)
                .build()
        }
    }
    val metaLine = remember(item.contentType, item.genres, item.releaseYear, item.rating) {
        listOfNotNull(
            item.contentType.label,
            item.genres.firstOrNull(),
            item.releaseYear?.toString(),
            item.rating?.takeIf { it > 0.0 }?.let { "★ ${String.format(java.util.Locale.US, "%.1f", it)}" },
        ).joinToString("  •  ")
    }

    val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val heroHeight = if (isTv) {
        (screenHeightDp * 0.56f).dp.coerceIn(270.dp, 360.dp)
    } else {
        (screenHeightDp * 0.38f).dp.coerceIn(230.dp, 300.dp)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heroHeight)
            .onFocusChanged { isFocused = it.hasFocus }
            .background(StreamFlowColors.Background),
    ) {
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Subtle left scrim keeps typography legible while leaving the right side bright & cinematic.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.72f),
                            0.38f to Color.Black.copy(alpha = 0.34f),
                            0.72f to Color.Transparent,
                            1f to Color.Transparent,
                        ),
                    ),
                ),
        )
        // Smooth bottom fade into pure AMOLED black so Continue Watching peeks cleanly below.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.44f),
                            0.22f to Color.Black.copy(alpha = 0.10f),
                            0.45f to Color.Transparent,
                            0.76f to StreamFlowColors.Background.copy(alpha = 0.74f),
                            1f to StreamFlowColors.Background,
                        ),
                    ),
                ),
        )
        if (topBarOverlay != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(start = startPadding, end = endPadding, top = if (isTv) 16.dp else 12.dp),
            ) {
                topBarOverlay()
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = startPadding,
                    end = endPadding,
                    bottom = if (isTv) 34.dp else 26.dp,
                )
                .fillMaxWidth(if (isTv) 0.56f else 0.90f),
            verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 6.dp),
        ) {
            Text(
                text = item.title,
                style = if (isTv) StreamFlowType.heroTitle else StreamFlowType.heroTitleMobile,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (metaLine.isNotEmpty()) {
                Text(
                    text = metaLine,
                    color = Color.White.copy(alpha = 0.84f),
                    fontSize = if (isTv) 13.sp else 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            item.description?.takeIf { it.isNotBlank() }?.let { desc ->
                Text(
                    text = desc.trim(),
                    color = Color.White.copy(alpha = 0.76f),
                    fontSize = if (isTv) 13.sp else 12.sp,
                    lineHeight = if (isTv) 18.sp else 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                var playFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .height(if (isTv) 42.dp else 38.dp)
                        .onFocusChanged { playFocused = it.isFocused }
                        .tvFocusEffect(focused = playFocused, cornerRadius = 21.dp, focusedScale = 1.04f, ringWidth = 0.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White)
                        .tvClickable { onPlay(item) }
                        .padding(horizontal = if (isTv) 22.dp else 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(19.dp),
                    )
                    Text(
                        text = "Play",
                        color = Color.Black,
                        fontSize = if (isTv) 14.sp else 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                UniversalIconButton(
                    icon = Icons.Filled.Info,
                    contentDescription = "Details",
                    onClick = { onSelectDetails(item) },
                )
            }
        }
        if (uniqueItems.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (isTv) 12.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                uniqueItems.indices.forEach { i ->
                    Box(
                        modifier = Modifier
                            .size(width = if (i == safeIndex) 16.dp else 6.dp, height = 5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (i == safeIndex) Color.White else Color.White.copy(alpha = 0.36f)),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SearchField(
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
internal fun SearchHistoryStrip(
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
internal fun SearchSuggestionsPanel(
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
                            model = remember(thumbUrl, context) {
                                ImageRequest.Builder(context)
                                    .data(thumbUrl)
                                    .memoryCacheKey(thumbUrl)
                                    .diskCacheKey(thumbUrl)
                                    .placeholderMemoryCacheKey(thumbUrl)
                                    .size(90, 132)
                                    .allowHardware(true)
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
internal fun CategoriesShelf(
    genres: List<String>,
    selectedCategory: String?,
    isLoading: Boolean,
    isTv: Boolean,
    focusRequesterForGenre: (String) -> FocusRequester,
    onSelectCategory: (String) -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isTv) 74.dp else 16.dp),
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
            contentPadding = PaddingValues(
                start = if (isTv) 74.dp else 16.dp,
                end = if (isTv) 20.dp else 16.dp,
                top = 6.dp,
                bottom = 6.dp,
            ),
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
                    modifier = Modifier.focusRequester(focusRequesterForGenre(category)),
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
    modifier: Modifier = Modifier,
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
        modifier = modifier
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
internal fun DiscoverFilterPill(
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
internal fun DiscoverSkeleton(isTv: Boolean, posterWidth: Dp) {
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
internal fun ContinueWatchingRow(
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
            modifier = Modifier.padding(horizontal = if (isTv) 74.dp else 16.dp),
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            contentPadding = PaddingValues(
                start = if (isTv) 74.dp else 16.dp,
                end = if (isTv) 20.dp else 16.dp,
                top = if (isTv) 10.dp else 4.dp,
                bottom = if (isTv) 10.dp else 4.dp,
            ),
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

    val restCwBrush = remember {
        Brush.verticalGradient(listOf(Color(0xFF282830), Color(0xFF17171C)))
    }
    val focusedCwBrush = remember {
        Brush.verticalGradient(listOf(Color(0xFF3A3A44), Color(0xFF22222A)))
    }
    val cardShape = RoundedCornerShape(18.dp)

    Column(
        modifier = modifier
            .width(if (isTv) 250.dp else 210.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 18.dp,
                focusedScale = 1.045f,
                ringWidth = 1.5.dp,
            )
            .clip(cardShape)
            .background(if (isFocused) focusedCwBrush else restCwBrush)
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = if (isFocused) 0.34f else 0.09f),
                shape = cardShape,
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
                    text = if (progress.isNextEpisode) {
                        "Up Next" + (progress.nextEpisodeLabel?.let { " • $it" } ?: "")
                    } else {
                        progress.displayHost
                    },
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
        if (progress.isNextEpisode) {
            Text(
                text = "Next episode ready • Open to play",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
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
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun NativePosterCarousel(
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
            modifier = Modifier.padding(horizontal = if (isTv) 74.dp else 16.dp),
        )
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            contentPadding = PaddingValues(
                start = if (isTv) 74.dp else 16.dp,
                end = if (isTv) 20.dp else 16.dp,
                top = if (isTv) 10.dp else 4.dp,
                bottom = if (isTv) 10.dp else 4.dp,
            ),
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
internal fun NativePosterCard(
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
        // Artwork-only GPU focus scale + subtle glass rim so dark posters stand out cleanly against black.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(PosterAspectRatio)
                .tvFocusEffect(
                    focused = isFocused,
                    cornerRadius = 14.dp,
                    focusedScale = 1.045f,
                    ringWidth = 2.dp,
                )
                .clip(RoundedCornerShape(14.dp))
                .background(StreamFlowColors.SurfaceVariant)
                .border(1.dp, Color.White.copy(alpha = if (isFocused) 0.0f else 0.08f), RoundedCornerShape(14.dp)),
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
            // Apple TV-style ranked poster (matches reference 3.jpg): bold translucent rank numeral top-left
            // and title/genre softly grounded inside the card over a bottom gradient fade.
            if (rankNumber != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.32f),
                                0.32f to Color.Transparent,
                                0.60f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.86f),
                            ),
                        ),
                )
                Text(
                    text = "$rankNumber",
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 36.sp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 8.dp, top = 4.dp),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = content.title,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = content.genres.firstOrNull() ?: content.contentType.label,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (rankNumber == null) {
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



