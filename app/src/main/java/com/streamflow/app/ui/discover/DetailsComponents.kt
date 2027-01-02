package com.streamflow.app.ui.discover

import androidx.activity.compose.BackHandler
import android.view.KeyEvent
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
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
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.embeds.EmbedProvider
import com.streamflow.app.integrations.providers.TmdbContentDetails
import com.streamflow.app.integrations.providers.TmdbEpisodeDetails
import com.streamflow.app.playback.SourceHealthProbe
import com.streamflow.app.playback.SourceResolutionUpdate
import com.streamflow.app.playback.StreamScoring
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.components.pressFeedback
import com.streamflow.app.ui.components.rememberSkeletonStyle
import com.streamflow.app.ui.components.skeletonFill
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.theme.LocalScreenTransitionsEnabled
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

private val SourcesPanelShape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
private val SourcesPanelBrush = Brush.verticalGradient(listOf(Color(0xFF26262D), Color(0xFF141418)))
private val SourcesPanelBorder = Color.White.copy(alpha = 0.12f)
private val SourcesScrimColor = Color.Black.copy(alpha = 0.58f)
private val SourceRowShape = RoundedCornerShape(14.dp)
private val SourceRowBgIdle = Color.White.copy(alpha = 0.07f)
private val SourceRowBgFocused = Color.White.copy(alpha = 0.16f)
private val SourceRowBorderIdle = Color.White.copy(alpha = 0.08f)
private val SourceRowBorderFocused = Color.White.copy(alpha = 0.36f)
private val SourceBadgeShape = RoundedCornerShape(50)
private val SourceBadgeBgHighlight = Color.White.copy(alpha = 0.20f)
private val SourceBadgeBgIdle = Color.White.copy(alpha = 0.08f)
private val SourceBadgeTextIdle = Color.White.copy(alpha = 0.68f)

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
    onSelectFilter: (String) -> Unit,
    onRefreshStreams: () -> Unit,
    onOpenSourcesHub: (() -> Unit)?,
    onPlayCandidate: (ResolvedStreamCandidate) -> Unit,
    onLaunchEmbed: (EmbedProvider) -> Unit,
    onDismiss: () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val closeFocusRequester = remember { FocusRequester() }
    val transitionsEnabled = LocalScreenTransitionsEnabled.current

    val close: () -> Unit = {
        if (!closing) {
            closing = true
            visible = false
            scope.launch {
                // Match the 150 ms slide-out; skip the wait entirely when transitions are disabled.
                delay(if (transitionsEnabled) 155L else 0L)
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

    BackHandler(onBack = close)

    // Render inline inside MainActivity's window (NOT a separate Android Dialog window) so
    // WindowInsets.statusBars / navigationBars are always accurate on MIUI/HyperOS, Samsung,
    // Realme, and all gesture or 3-button nav phones — and avoid window-creation frame drops.
    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = if (transitionsEnabled) fadeIn(animationSpec = tween(150, easing = com.streamflow.app.ui.components.AppleTvEaseOut)) else EnterTransition.None,
            exit = if (transitionsEnabled) fadeOut(animationSpec = tween(120)) else ExitTransition.None,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SourcesScrimColor)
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
                    animationSpec = tween(180, easing = com.streamflow.app.ui.components.AppleTvEaseOut),
                    initialOffsetX = { it },
                )
            } else {
                EnterTransition.None
            },
            exit = if (transitionsEnabled) {
                slideOutHorizontally(
                    animationSpec = tween(140),
                    targetOffsetX = { it },
                )
            } else {
                ExitTransition.None
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(vertical = if (isTv) 12.dp else 8.dp)
                    .then(
                        if (isTv) {
                            Modifier.width(500.dp)
                        } else {
                            Modifier.widthIn(max = 420.dp).fillMaxWidth(0.92f)
                        },
                    )
                    .clip(SourcesPanelShape)
                    .background(SourcesPanelBrush)
                    .border(1.dp, SourcesPanelBorder, SourcesPanelShape)
                    .pointerInput(Unit) { detectTapGestures { } }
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
                                "Direct streams & web players"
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

                SourcesLazyList(
                    streamUpdate = streamUpdate,
                    selectedFilter = selectedFilter,
                    embedProviders = embedProviders,
                    onSelectFilter = onSelectFilter,
                    onRefreshStreams = onRefreshStreams,
                    onOpenSourcesHub = onOpenSourcesHub,
                    onPlayCandidate = onPlayCandidate,
                    onLaunchEmbed = onLaunchEmbed,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun RelatedSectionHeader(
    isTv: Boolean,
    modifier: Modifier = Modifier,
) {
    Text(
        text = "You May Also Like",
        style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
        modifier = modifier,
    )
}

@Composable
internal fun RelatedSectionLoadingRow(
    isTv: Boolean,
    modifier: Modifier = Modifier,
) {
    val cols = if (isTv) 5 else 2
    val skeletonStyle = rememberSkeletonStyle()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 10.dp),
    ) {
        repeat(cols) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(14.dp))
                    .skeletonFill(style = skeletonStyle, cornerRadius = 14.dp),
            )
        }
    }
}

@Composable
internal fun RelatedGridRow(
    rowItems: List<StreamContent>,
    cols: Int,
    posterWidthPx: Int,
    posterHeightPx: Int,
    isTv: Boolean,
    focusRequesterForId: ((String) -> FocusRequester)? = null,
    onSelectRelated: (StreamContent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 10.dp),
    ) {
        rowItems.forEachIndexed { colIdx, item ->
            val itemRequester = focusRequesterForId?.invoke(item.id)
            NativePosterCard(
                content = item,
                posterWidth = null,
                posterWidthPx = posterWidthPx,
                posterHeightPx = posterHeightPx,
                rankNumber = null,
                modifier = Modifier
                    .weight(1f)
                    .then(if (itemRequester != null) Modifier.focusRequester(itemRequester) else Modifier)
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

@Composable
internal fun EpisodesSection(
    seasons: List<com.streamflow.app.integrations.providers.TmdbSeasonSummary>,
    episodes: List<TmdbEpisodeDetails>,
    selectedSeason: Int,
    selectedEpisode: Int,
    loadingEpisode: Int?,
    isLoadingSeasons: Boolean = false,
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
                    contentType = { _, _ -> "season-tab" },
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
        } else if (isLoadingSeasons) {
            // Show season/episode skeletons instead of flashing the old offline S-/E- stepper on open.
            val skeletonStyle = rememberSkeletonStyle()
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                repeat(2) {
                    Box(
                        modifier = Modifier
                            .size(width = 86.dp, height = 34.dp)
                            .clip(SeasonTabShape)
                            .skeletonFill(style = skeletonStyle, cornerRadius = 17.dp),
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .size(width = 236.dp, height = 133.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .skeletonFill(style = skeletonStyle, cornerRadius = 12.dp),
                    )
                }
            }
        } else {
            // Simple fallback selector only when loaded offline / no TMDB season list exists.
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
            val epListState = remember(selectedSeason) { androidx.compose.foundation.lazy.LazyListState() }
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
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> idx >= episodes.lastIndex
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
                .tvClickable(onClick = onClick, pressedScale = 0.95f)
                .background(bgColor, SeasonTabShape)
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
        // Fixed indicator footprint toggled via alpha to avoid horizontal relayout on focus moves.
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(2.dp)
                .graphicsLayer { alpha = if (selected && !isFocused) 0.90f else 0f }
                .background(Color.White, SeasonTabShape),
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
    val showExpandedOverview = isLongPressedExpanded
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
            .pressFeedback(interactionSource = interactionSource, pressedScale = 0.97f)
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
                    focusedScale = 1.07f,
                    ringWidth = 0.dp,
                    clipShape = EpisodeThumbShape,
                )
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

            // Keep Play badge composed with GPU alpha so rapid D-pad scrubbing across episodes
            // avoids adding/removing layout nodes; spinner only mounts while actively launching.
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .align(Alignment.Center)
                    .graphicsLayer { alpha = if (isStarting || isFocused) 1f else 0f }
                    .background(Color.White.copy(alpha = 0.94f), CircleShape),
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
                        .background(Color.Black.copy(alpha = 0.72f), EpisodeRuntimeShape)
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

/**
 * Uses a LazyColumn inside the inline MainActivity overlay so Web Players remain reachable above
 * Android gesture / 3-button navigation bars on real phones, and composes only visible stream rows
 * while sources resolve live.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourcesLazyList(
    streamUpdate: SourceResolutionUpdate,
    selectedFilter: String,
    embedProviders: List<EmbedProvider>,
    onSelectFilter: (String) -> Unit,
    onRefreshStreams: () -> Unit,
    onOpenSourcesHub: (() -> Unit)?,
    onPlayCandidate: (ResolvedStreamCandidate) -> Unit,
    onLaunchEmbed: (EmbedProvider) -> Unit,
    modifier: Modifier = Modifier,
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

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            top = 12.dp,
            bottom = 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "sources-streams-header", contentType = "header") {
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
                        isSpinning = streamUpdate.isSearching,
                        onClick = onRefreshStreams,
                    )
                    if (onOpenSourcesHub != null) {
                        UniversalActionButton(label = "Manage", onClick = onOpenSourcesHub)
                    }
                }
            }
        }

        if (availableFilters.size > 2) {
            item(key = "sources-filters", contentType = "filters") {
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
        }

        if (filteredCandidates.isNotEmpty()) {
            val uniqueCandidates = filteredCandidates.distinctBy { it.id }
            items(
                items = uniqueCandidates,
                key = { candidate -> candidate.id },
                contentType = { "stream-row" },
            ) { candidate ->
                StreamSourceRow(
                    candidate = candidate,
                    onClick = { onPlayCandidate(candidate) },
                )
            }
        } else if (!streamUpdate.isSearching) {
            item(key = "sources-empty", contentType = "empty") {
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

        if (embedProviders.isNotEmpty()) {
            item(key = "sources-web-players", contentType = "web-players") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Web Players",
                        style = StreamFlowType.sectionTitleMobile,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        embedProviders.forEach { provider ->
                            UniversalActionButton(
                                label = provider.name,
                                icon = Icons.Filled.PlayArrow,
                                compact = true,
                                onClick = { onLaunchEmbed(provider) },
                            )
                        }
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
    val containerColor = if (isFocused) SourceRowBgFocused else SourceRowBgIdle
    val borderColor = if (isFocused) SourceRowBorderFocused else SourceRowBorderIdle
    val playTint = if (isFocused) Color.White else StreamFlowColors.Muted
    val detail = remember(candidate) {
        val isVerified = SourceHealthProbe.isKnownHealthy(candidate)
        val isFailed = SourceHealthProbe.isRecentlyFailed(candidate)
        listOfNotNull(
            candidate.displaySourceName,
            candidate.language,
            candidate.size,
            when {
                isVerified -> "Verified"
                isFailed -> "Unstable earlier"
                else -> null
            },
            candidate.subtitle?.takeIf { it.isNotBlank() },
        ).distinct().joinToString(" • ")
    }
    val capabilityTags = remember(candidate) { StreamScoring.capabilityTags(candidate) }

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
            .tvClickable(onClick = onClick, pressedScale = 0.985f)
            .clip(SourceRowShape)
            .background(containerColor)
            .border(
                1.dp,
                borderColor,
                SourceRowShape,
            )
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
            if (detail.isNotEmpty()) {
                Text(
                    text = detail,
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
            .clip(SourceBadgeShape)
            .background(if (highlight) SourceBadgeBgHighlight else SourceBadgeBgIdle)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (highlight) Color.White else SourceBadgeTextIdle,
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
    val ratingLabel = content.rating?.takeIf { it > 0.0 }?.let { "TMDB %.1f".format(Locale.US, it) }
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
                .pointerInput(Unit) { detectTapGestures { onDismiss() } }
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
                                itemsIndexed(statPills, key = { idx, pill -> "$idx-${pill.first}" }) { _, (text, isAccent) ->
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

