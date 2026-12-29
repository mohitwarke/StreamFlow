package com.streamflow.app.ui.discover

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.embeds.EmbedProvider
import com.streamflow.app.integrations.embeds.EmbedProviderRegistry
import com.streamflow.app.integrations.providers.TmdbContentDetails
import com.streamflow.app.integrations.providers.TmdbEpisodeDetails
import com.streamflow.app.playback.SourceHealthProbe
import com.streamflow.app.playback.SourceResolutionUpdate
import com.streamflow.app.playback.StreamScoring
import com.streamflow.app.ui.components.OfflineStatusBanner
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.theme.LocalScreenTransitionsEnabled
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SourcesDrawerDialog(
    isTv: Boolean,
    isSeriesLike: Boolean,
    selectedSeason: Int,
    selectedEpisode: Int,
    streamUpdate: SourceResolutionUpdate,
    selectedFilter: String,
    embedProviders: List<EmbedProvider>,
    savedWebsites: List<WebsiteItem>,
    hasDirectStream: Boolean,
    onSelectFilter: (String) -> Unit,
    onRefreshStreams: () -> Unit,
    onOpenSourcesHub: (() -> Unit)?,
    onPlayCandidate: (ResolvedStreamCandidate) -> Unit,
    onLaunchEmbed: (EmbedProvider) -> Unit,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onDismiss: () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val closeFocusRequester = remember { FocusRequester() }

    val close: () -> Unit = {
        if (!closing) {
            closing = true
            visible = false
            scope.launch {
                delay(190L)
                onDismiss()
            }
        }
    }

    LaunchedEffect(Unit) {
        visible = true
    }
    LaunchedEffect(visible) {
        if (visible) {
            repeat(6) {
                if (runCatching { closeFocusRequester.requestFocus() }.isSuccess) {
                    return@LaunchedEffect
                }
                delay(50L)
            }
        }
    }

    val transitionsEnabled = LocalScreenTransitionsEnabled.current
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = visible,
                enter = if (transitionsEnabled) fadeIn(animationSpec = tween(160)) else EnterTransition.None,
                exit = if (transitionsEnabled) fadeOut(animationSpec = tween(130)) else ExitTransition.None,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.58f))
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { close() })
                        },
                )
            }

            AnimatedVisibility(
                visible = visible,
                modifier = Modifier.align(Alignment.CenterEnd),
                enter = if (transitionsEnabled) {
                    slideInHorizontally(
                        animationSpec = tween(200),
                        initialOffsetX = { it },
                    )
                } else {
                    EnterTransition.None
                },
                exit = if (transitionsEnabled) {
                    slideOutHorizontally(
                        animationSpec = tween(150),
                        targetOffsetX = { it },
                    )
                } else {
                    ExitTransition.None
                },
            ) {
                val panelShape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .then(
                            if (isTv) {
                                Modifier.width(500.dp)
                            } else {
                                Modifier.widthIn(max = 420.dp).fillMaxWidth(0.92f)
                            },
                        )
                        .clip(panelShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF26262D), Color(0xFF141418)),
                            ),
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.12f), panelShape)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = if (isTv) 24.dp else 18.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (isTv) 20.dp else 14.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Sources",
                                style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
                            )
                            Text(
                                text = if (isSeriesLike) {
                                    "Streams for S${selectedSeason} E${selectedEpisode}"
                                } else {
                                    "Direct streams, web players & saved sites"
                                },
                                color = StreamFlowColors.Muted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        UniversalIconButton(
                            icon = Icons.Filled.Close,
                            contentDescription = "Close sources",
                            onClick = close,
                            modifier = Modifier.focusRequester(closeFocusRequester),
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .focusRestorer()
                            .padding(top = 12.dp, bottom = 24.dp),
                    ) {
                        SourcesSection(
                            streamUpdate = streamUpdate,
                            selectedFilter = selectedFilter,
                            embedProviders = embedProviders,
                            savedWebsites = savedWebsites,
                            hasDirectStream = hasDirectStream,
                            isSeriesLike = isSeriesLike,
                            selectedSeason = selectedSeason,
                            selectedEpisode = selectedEpisode,
                            onSelectFilter = onSelectFilter,
                            onRefreshStreams = onRefreshStreams,
                            onOpenSourcesHub = onOpenSourcesHub,
                            onPlayCandidate = onPlayCandidate,
                            onLaunchEmbed = onLaunchEmbed,
                            onOpenWebsite = onOpenWebsite,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun RelatedSection(
    items: List<StreamContent>,
    isLoading: Boolean,
    isTv: Boolean,
    onSelectRelated: (StreamContent) -> Unit,
) {
    if (!isLoading && items.isEmpty()) return
    val posterWidth: Dp = if (isTv) 142.dp else 118.dp
    val density = LocalDensity.current
    val posterWidthPx = with(density) { posterWidth.roundToPx() }
    val posterHeightPx = with(density) { (posterWidth * 1.5f).roundToPx() }
    Column(verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 10.dp)) {
        Text(
            text = "You May Also Like",
            style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
        )
        if (isLoading) {
            val cols = if (isTv) 6 else 3
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 10.dp),
            ) {
                repeat(cols) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.07f)),
                    )
                }
            }
        } else {
            val cols = if (isTv) 6 else 3
            val rows = remember(items, cols) { items.chunked(cols) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(if (isTv) 16.dp else 14.dp),
            ) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 10.dp),
                    ) {
                        rowItems.forEachIndexed { colIdx, item ->
                            // Reuse Homescreen NativePosterCard so ALL thumbnails match Apple TV style uniformly!
                            NativePosterCard(
                                content = item,
                                posterWidth = null,
                                posterWidthPx = posterWidthPx,
                                posterHeightPx = posterHeightPx,
                                rankNumber = null,
                                modifier = Modifier
                                    .weight(1f)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (ev.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_LEFT -> colIdx == 0
                                            KeyEvent.KEYCODE_DPAD_RIGHT -> colIdx == rowItems.lastIndex
                                            else -> false
                                        }
                                    },
                                onClick = { onSelectRelated(item) },
                            )
                        }
                        repeat(cols - rowItems.size) {
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EpisodesSection(
    seasons: List<com.streamflow.app.integrations.providers.TmdbSeasonSummary>,
    episodes: List<TmdbEpisodeDetails>,
    selectedSeason: Int,
    selectedEpisode: Int,
    loadingEpisode: Int?,
    focusRequesterForEpisode: (Int) -> FocusRequester,
    onSelectSeason: (Int) -> Unit,
    onSelectEpisodeAndPlay: (Int) -> Unit,
    onStepSeason: (Int) -> Unit,
    onStepEpisode: (Int) -> Unit,
    onBrowseSources: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            Text(
                text = "Episodes",
                style = StreamFlowType.sectionTitle,
            )
            if (episodes.isNotEmpty()) {
                Text(
                    text = "•  ${episodes.size}",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (seasons.isNotEmpty()) {
            val seasonListState = rememberLazyListState()
            val seasonScope = rememberCoroutineScope()
            val seasonRequesters = remember(seasons) { List(seasons.size) { FocusRequester() } }
            LazyRow(
                state = seasonListState,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(
                    items = seasons,
                    key = { _, it -> it.seasonNumber },
                ) { sIdx, season ->
                    AppleTvSeasonTab(
                        label = season.name,
                        selected = season.seasonNumber == selectedSeason,
                        onClick = { onSelectSeason(season.seasonNumber) },
                        modifier = Modifier
                            .focusRequester(seasonRequesters[sIdx])
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                                        if (sIdx > 0) {
                                            stepCarouselFocus(seasonScope, seasonListState, sIdx - 1) {
                                                seasonRequesters[it]
                                            }
                                        }
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        if (sIdx < seasons.lastIndex) {
                                            stepCarouselFocus(seasonScope, seasonListState, sIdx + 1) {
                                                seasonRequesters[it]
                                            }
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            },
                    )
                }
            }
        } else {
            // Simple fallback selector when offline / no TMDB season list
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UniversalActionButton(label = "S−", onClick = { onStepSeason(-1) })
                Text(
                    text = "S$selectedSeason",
                    color = StreamFlowColors.OnBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                UniversalActionButton(label = "S+", onClick = { onStepSeason(1) })
                UniversalActionButton(label = "E−", onClick = { onStepEpisode(-1) })
                Text(
                    text = "E$selectedEpisode",
                    color = StreamFlowColors.OnBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                UniversalActionButton(label = "E+", onClick = { onStepEpisode(1) })
                UniversalActionButton(label = "Play", isPrimary = true, onClick = onBrowseSources)
            }
        }

        if (episodes.isNotEmpty()) {
            val epListState = rememberLazyListState()
            val epScope = rememberCoroutineScope()
            LazyRow(
                state = epListState,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp),
            ) {
                itemsIndexed(
                    items = episodes,
                    key = { _, it -> "${it.seasonNumber}-${it.episodeNumber}" },
                    contentType = { _, _ -> "episode" },
                ) { idx, ep ->
                    EpisodeCard(
                        episode = ep,
                        isSelected = ep.episodeNumber == selectedEpisode,
                        isStarting = ep.episodeNumber == loadingEpisode,
                        modifier = Modifier
                            .focusRequester(focusRequesterForEpisode(ep.episodeNumber))
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                                        if (idx > 0) {
                                            stepCarouselFocus(epScope, epListState, idx - 1) { target ->
                                                focusRequesterForEpisode(episodes[target].episodeNumber)
                                            }
                                        }
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        if (idx < episodes.lastIndex) {
                                            stepCarouselFocus(epScope, epListState, idx + 1) { target ->
                                                focusRequesterForEpisode(episodes[target].episodeNumber)
                                            }
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            },
                        onClick = { onSelectEpisodeAndPlay(ep.episodeNumber) },
                    )
                }
            }
        }
    }
}

private val SeasonTabShape = RoundedCornerShape(50)

@Composable
private fun AppleTvSeasonTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        isFocused -> Color(0xFFF5F5F7)
        selected -> Color.White.copy(alpha = 0.14f)
        else -> Color.Transparent
    }
    val textColor = when {
        isFocused -> Color.Black
        selected -> Color.White
        else -> Color.White.copy(alpha = 0.42f)
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .onFocusChanged { isFocused = it.isFocused }
                .tvFocusEffect(
                    focused = isFocused,
                    cornerRadius = 18.dp,
                    focusedScale = 1.055f,
                    ringWidth = 0.dp,
                )
                .clip(SeasonTabShape)
                .background(bgColor)
                .tvClickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = textColor,
                fontSize = 14.sp,
                fontWeight = if (selected || isFocused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Subtle Apple TV underline bar under the active season when unfocused
        Box(
            modifier = Modifier
                .width(if (selected && !isFocused) 24.dp else 0.dp)
                .height(2.dp)
                .clip(SeasonTabShape)
                .background(Color.White.copy(alpha = if (selected && !isFocused) 0.90f else 0f)),
        )
    }
}

private val EpisodeThumbShape = RoundedCornerShape(14.dp)
private val EpisodePillShape = RoundedCornerShape(50)
private val EpisodeRuntimeShape = RoundedCornerShape(6.dp)
private val EpisodeScrimBrush = Brush.verticalGradient(
    0f to Color.Transparent,
    0.58f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.62f),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpisodeCard(
    episode: TmdbEpisodeDetails,
    isSelected: Boolean,
    isStarting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    var isFocused by remember { mutableStateOf(false) }
    var isLongPressedExpanded by remember { mutableStateOf(false) }
    val showExpandedOverview = (isTv && isFocused) || isLongPressedExpanded
    val cardWidth = if (isTv) 308.dp else 256.dp
    val interactionSource = remember { MutableInteractionSource() }
    val stillDensity = LocalDensity.current
    val stillWidthPx = with(stillDensity) { cardWidth.roundToPx() }.coerceAtLeast(512)
    val stillHeightPx = (stillWidthPx * 9) / 16

    val imageRequest = remember(episode.stillUrl, context, stillWidthPx) {
        episode.stillUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .placeholderMemoryCacheKey(url)
                .size(stillWidthPx, stillHeightPx)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }
    val episodeEyebrow = remember(episode.episodeNumber, episode.runtimeMinutes, episode.voteAverage) {
        listOfNotNull(
            "EPISODE ${episode.episodeNumber}",
            episode.runtimeMinutes?.let { "${it}m" },
            episode.voteAverage?.takeIf { it > 0.0 }?.let { "★ ${String.format(Locale.US, "%.1f", it)}" },
        ).joinToString("  •  ")
    }

    // Apple TV-style episode card: clean borderless 16:9 still that lifts on focus (artwork-only transform,
    // zero expanding outer box/padding jitter), with crisp left-aligned typography underneath.
    Column(
        modifier = modifier
            .width(cardWidth)
            .onFocusChanged { isFocused = it.isFocused }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = { isLongPressedExpanded = !isLongPressedExpanded },
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .tvFocusEffect(
                    focused = isFocused,
                    cornerRadius = 14.dp,
                    focusedScale = 1.06f,
                    softSheen = true,
                )
                .clip(EpisodeThumbShape)
                .background(StreamFlowColors.SurfaceVariant),
        ) {
            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = episode.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    tint = StreamFlowColors.Muted.copy(alpha = 0.42f),
                    modifier = Modifier
                        .size(34.dp)
                        .align(Alignment.Center),
                )
            }

            // Soft lower vignette so runtime / active state stay crisp without hiding artwork
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(EpisodeScrimBrush),
            )

            // Play indicator or starting spinner only when focused or actively launching (calm unfocused stills)
            if (isStarting || isFocused) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.94f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isStarting) {
                        CircularProgressIndicator(
                            color = Color.Black,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Play episode ${episode.episodeNumber}",
                            tint = Color.Black,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }

            // Top-left minimal pill only for the currently selected episode
            if (isSelected) {
                Text(
                    text = "S${episode.seasonNumber} E${episode.episodeNumber}",
                    color = Color.Black,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(EpisodePillShape)
                        .background(Color.White.copy(alpha = 0.94f))
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }

            // Bottom-right minimal runtime pill
            episode.runtimeMinutes?.let { runtime ->
                Text(
                    text = "${runtime}m",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clip(EpisodeRuntimeShape)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }

        // Apple TV clean typography hierarchy below artwork
        Column(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = episodeEyebrow,
                color = if (isFocused || isSelected) Color.White.copy(alpha = 0.80f) else Color.White.copy(alpha = 0.50f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = episode.name,
                color = if (isFocused) Color.White else StreamFlowColors.OnBackground.copy(alpha = 0.94f),
                fontSize = if (isTv) 15.sp else 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!episode.overview.isNullOrBlank()) {
                Text(
                    text = episode.overview,
                    color = if (isFocused) Color.White.copy(alpha = 0.74f) else StreamFlowColors.Muted.copy(alpha = 0.82f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = if (showExpandedOverview) 4 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SourcesSection(
    streamUpdate: SourceResolutionUpdate,
    selectedFilter: String,
    embedProviders: List<EmbedProvider>,
    savedWebsites: List<WebsiteItem>,
    hasDirectStream: Boolean,
    isSeriesLike: Boolean,
    selectedSeason: Int,
    selectedEpisode: Int,
    onSelectFilter: (String) -> Unit,
    onRefreshStreams: () -> Unit,
    onOpenSourcesHub: (() -> Unit)?,
    onPlayCandidate: (ResolvedStreamCandidate) -> Unit,
    onLaunchEmbed: (EmbedProvider) -> Unit,
    onOpenWebsite: (WebsiteItem) -> Unit,
) {
    val availableFilters = remember(streamUpdate.candidates) {
        buildList {
            add("All")
            addAll(streamUpdate.candidates.mapNotNull { it.qualityLabel }.distinct())
            streamUpdate.candidates.mapNotNull { it.formatLabel }.distinct().forEach {
                if (it !in this) add(it)
            }
        }
    }
    val filteredCandidates = remember(streamUpdate.candidates, selectedFilter) {
        if (selectedFilter == "All") {
            streamUpdate.candidates
        } else {
            streamUpdate.candidates.filter {
                it.qualityLabel.equals(selectedFilter, ignoreCase = true) ||
                    it.formatLabel.equals(selectedFilter, ignoreCase = true)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Direct / Addon / Scraper Streams
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Streams",
                        style = StreamFlowType.sectionTitleMobile,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (streamUpdate.isSearching) {
                        CircularProgressIndicator(
                            color = StreamFlowColors.Primary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UniversalIconButton(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "Refresh streams",
                        onClick = onRefreshStreams,
                    )
                    if (onOpenSourcesHub != null) {
                        UniversalActionButton(label = "Manage", onClick = onOpenSourcesHub)
                    }
                }
            }

            if (availableFilters.size > 2) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableFilters, key = { it }) { filterLabel ->
                        UniversalActionButton(
                            label = filterLabel,
                            isHighlighted = selectedFilter == filterLabel,
                            onClick = { onSelectFilter(filterLabel) },
                        )
                    }
                }
            }

            if (filteredCandidates.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    filteredCandidates.forEach { candidate ->
                        StreamSourceRow(
                            candidate = candidate,
                            onClick = { onPlayCandidate(candidate) },
                        )
                    }
                }
            } else if (!streamUpdate.isSearching) {
                Text(
                    text = if (streamUpdate.candidates.isEmpty()) {
                        "No direct streams found yet. Try a Web Player below or configure sources."
                    } else {
                        "No streams match '$selectedFilter'."
                    },
                    color = StreamFlowColors.Muted,
                    fontSize = 13.sp,
                )
            }
        }

        // Web Embed Fallback Players
        if (embedProviders.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Web Players",
                    style = StreamFlowType.sectionTitleMobile,
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(embedProviders, key = { it.id }) { provider ->
                        UniversalActionButton(
                            label = provider.name,
                            icon = Icons.Filled.PlayArrow,
                            onClick = { onLaunchEmbed(provider) },
                        )
                    }
                }
            }
        }

        // Saved Websites Fallback
        if (!hasDirectStream && savedWebsites.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Websites",
                    style = StreamFlowType.sectionTitleMobile,
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(savedWebsites.take(10), key = { it.id }) { site ->
                        UniversalActionButton(
                            label = site.name,
                            icon = Icons.Filled.Language,
                            onClick = { onOpenWebsite(site) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamSourceRow(
    candidate: ResolvedStreamCandidate,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val containerColor = if (isFocused) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.07f)
    val borderColor = if (isFocused) Color.White.copy(alpha = 0.36f) else Color.White.copy(alpha = 0.08f)
    val playTint = if (isFocused) Color.White else StreamFlowColors.Muted

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 16.dp,
                focusedScale = 1.012f,
                ringWidth = 0.dp,
            )
            .clip(shape)
            .background(containerColor)
            .border(
                1.dp,
                borderColor,
                shape,
            )
            .tvClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = candidate.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val isVerified = SourceHealthProbe.isKnownHealthy(candidate.url)
            val isFailed = SourceHealthProbe.isRecentlyFailed(candidate.url)
            val detail = listOfNotNull(
                candidate.sourceName,
                candidate.language,
                candidate.size,
                when {
                    isVerified -> "Verified"
                    isFailed -> "Unstable earlier"
                    else -> null
                },
                candidate.subtitle?.takeIf { it.isNotBlank() },
            ).distinct().joinToString(" • ")
            if (detail.isNotEmpty()) {
                Text(
                    text = detail,
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val capabilityTags = remember(candidate) { StreamScoring.capabilityTags(candidate) }
            if (capabilityTags.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 3.dp),
                ) {
                    capabilityTags.take(5).forEachIndexed { idx, tag ->
                        SourceBadge(
                            label = tag,
                            highlight = idx == 0 || tag == "Multi-Audio" || tag.startsWith("CC") || tag == "Subtitles",
                        )
                    }
                }
            }
        }
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = "Play stream",
            tint = playTint,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SourceBadge(
    label: String,
    highlight: Boolean,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (highlight) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (highlight) Color.White else Color.White.copy(alpha = 0.68f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

internal fun formatRuntime(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

@Composable
internal fun ContentInfoDialog(
    content: StreamContent,
    richDetails: TmdbContentDetails?,
    isSeriesLike: Boolean,
    isTv: Boolean,
    onDismiss: () -> Unit,
) {
    val closeFocusRequester = remember { FocusRequester() }
    val infoScrollState = rememberScrollState()
    val infoScope = rememberCoroutineScope()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        repeat(4) {
            if (runCatching { closeFocusRequester.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(40L)
        }
    }

    val synopsis = content.description?.trim().orEmpty()
    val releaseLabel = richDetails?.releaseDate?.takeIf { it.isNotBlank() }
        ?: content.releaseYear?.takeIf { it > 0 }?.toString()
    val ratingLabel = content.rating?.takeIf { it > 0.0 }?.let { "★ %.1f".format(Locale.US, it) }
    val runtimeLabel = content.runtimeMinutes?.takeIf { it > 0 }?.let { formatRuntime(it) }
    val genresList = content.genres.filter { it.isNotBlank() }
    val languageLabel = richDetails?.originalLanguage?.takeIf { it.isNotBlank() }?.let { code ->
        val locale = Locale.forLanguageTag(code)
        locale.getDisplayLanguage(Locale.ENGLISH).takeIf { it.isNotBlank() } ?: code.uppercase(Locale.US)
    }
    val directorsOrCreators = richDetails?.directorsOrCreators?.filter { it.isNotBlank() }.orEmpty()
    val castMembers = richDetails?.cast.orEmpty()
    val seasonCount = richDetails?.seasons?.size ?: 0
    val episodeCount = richDetails?.totalEpisodes ?: richDetails?.seasons?.sumOf { it.episodeCount }?.takeIf { it > 0 }
    val statusLabel = richDetails?.status?.takeIf { it.isNotBlank() }
    val networksList = richDetails?.networks?.filter { it.isNotBlank() }.orEmpty()

    val statPills = remember(
        releaseLabel,
        ratingLabel,
        runtimeLabel,
        seasonCount,
        episodeCount,
        statusLabel,
        languageLabel,
    ) {
        buildList {
            ratingLabel?.let { add(it to true) }
            releaseLabel?.let { add(it to false) }
            runtimeLabel?.let { add((if (isSeriesLike) "$it / ep" else it) to false) }
            if (isSeriesLike && seasonCount > 0) {
                add("$seasonCount ${if (seasonCount == 1) "Season" else "Seasons"}" to false)
            }
            if (isSeriesLike && episodeCount != null && episodeCount > 0) {
                add("$episodeCount Episodes" to false)
            }
            statusLabel?.let { add(it to false) }
            languageLabel?.let { add(it to false) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .clickable(onClick = onDismiss)
                // Allow TV D-pad UP/DOWN to smoothly scroll the Info dialog even with non-focusable text content.
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            infoScope.launch { infoScrollState.scrollBy(180f) }
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            infoScope.launch { infoScrollState.scrollBy(-180f) }
                            true
                        }
                        else -> false
                    }
                }
                .padding(horizontal = if (isTv) 48.dp else 16.dp, vertical = if (isTv) 28.dp else 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = if (isTv) 820.dp else 520.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF141419))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(26.dp))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(if (isTv) 28.dp else 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Header: Poster thumbnail + Title + Subtitle + Close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    val posterUrl = content.posterUrl?.takeIf { it.isNotBlank() }
                    Box(
                        modifier = Modifier
                            .width(if (isTv) 84.dp else 64.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF23232B)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Movie,
                            contentDescription = null,
                            tint = StreamFlowColors.Muted.copy(alpha = 0.5f),
                            modifier = Modifier.size(28.dp),
                        )
                        if (posterUrl != null) {
                            AsyncImage(
                                model = remember(posterUrl, context) {
                                    ImageRequest.Builder(context)
                                        .data(posterUrl)
                                        .memoryCacheKey(posterUrl)
                                        .diskCacheKey(posterUrl)
                                        .placeholderMemoryCacheKey(posterUrl)
                                        .size(240, 360)
                                        .allowHardware(true)
                                        .crossfade(false)
                                        .build()
                                },
                                contentDescription = content.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (isSeriesLike) "SERIES INFORMATION" else "MOVIE INFORMATION",
                            color = Color.White.copy(alpha = 0.52f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp,
                        )
                        Text(
                            text = content.title,
                            color = Color.White,
                            fontSize = if (isTv) 24.sp else 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (statPills.isNotEmpty()) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items(statPills, key = { it.first }) { (text, isAccent) ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (isAccent) Color(0xFFFFD60A).copy(alpha = 0.20f)
                                                else Color.White.copy(alpha = 0.10f),
                                            )
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = text,
                                            color = if (isAccent) Color(0xFFFFD60A) else Color.White.copy(alpha = 0.90f),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    UniversalIconButton(
                        icon = Icons.Filled.Close,
                        contentDescription = "Close info",
                        onClick = onDismiss,
                        modifier = Modifier.focusRequester(closeFocusRequester),
                    )
                }

                // Scrollable structured detail cards (driven by D-pad UP/DOWN on TV or touch swipe on mobile)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = if (isTv) 390.dp else 460.dp)
                        .verticalScroll(infoScrollState),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (synopsis.isNotEmpty()) {
                        InfoGlassCard(title = "Overview") {
                            Text(
                                text = synopsis,
                                color = Color.White.copy(alpha = 0.90f),
                                fontSize = if (isTv) 15.sp else 14.sp,
                                lineHeight = if (isTv) 22.sp else 21.sp,
                            )
                        }
                    }

                    if (genresList.isNotEmpty()) {
                        InfoGlassCard(title = "Genres") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(genresList, key = { it }) { genre ->
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(Color.White.copy(alpha = 0.11f))
                                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            text = genre,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (directorsOrCreators.isNotEmpty() || networksList.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (directorsOrCreators.isNotEmpty()) {
                                InfoGlassCard(
                                    title = if (isSeriesLike) "Creators" else "Director",
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = directorsOrCreators.joinToString(", "),
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 20.sp,
                                    )
                                }
                            }
                            if (networksList.isNotEmpty()) {
                                InfoGlassCard(
                                    title = "Network",
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = networksList.joinToString(", "),
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 20.sp,
                                    )
                                }
                            }
                        }
                    }

                    if (castMembers.isNotEmpty()) {
                        InfoGlassCard(title = "Cast") {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(vertical = 2.dp),
                            ) {
                                items(castMembers, key = { "${it.name}-${it.character.orEmpty()}" }) { member ->
                                    val initials = member.name
                                        .split(" ")
                                        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                                        .take(2)
                                        .joinToString("")
                                        .ifEmpty { "?" }
                                    Row(
                                        modifier = Modifier
                                            .widthIn(min = 148.dp, max = 210.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White.copy(alpha = 0.07f))
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF0A84FF).copy(alpha = 0.25f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = initials,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Text(
                                                text = member.name,
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (!member.character.isNullOrBlank()) {
                                                Text(
                                                    text = member.character,
                                                    color = StreamFlowColors.Muted,
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (synopsis.isEmpty() && statPills.isEmpty() && genresList.isEmpty() && castMembers.isEmpty()) {
                        Text(
                            text = "No additional metadata is currently available for this title.",
                            color = StreamFlowColors.Muted,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoGlassCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title.uppercase(Locale.US),
            color = Color.White.copy(alpha = 0.52f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
        )
        content()
    }
}

