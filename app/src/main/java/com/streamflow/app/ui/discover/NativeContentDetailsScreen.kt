package com.streamflow.app.ui.discover

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.gestures.detectTapGestures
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
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

@Composable
fun NativeContentDetailsScreen(
    content: StreamContent,
    isInWatchlist: Boolean,
    savedWebsites: List<WebsiteItem>,
    onPlay: () -> Unit,
    onWatchTrailer: () -> Unit,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onToggleWatchlist: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onPlayCandidate: (ResolvedStreamCandidate) -> Unit = { onPlay() },
    onPlayQueue: (suspend (candidates: List<ResolvedStreamCandidate>, preferred: ResolvedStreamCandidate?, season: Int?, episode: Int?) -> Unit)? = null,
    onResolveStreams: (content: StreamContent, season: Int, episode: Int) -> Flow<SourceResolutionUpdate> =
        { _, _, _ -> flowOf(SourceResolutionUpdate()) },
    onLaunchEmbed: (provider: EmbedProvider, season: Int, episode: Int) -> Unit = { _, _, _ -> },
    onLoadDetails: suspend (StreamContent) -> TmdbContentDetails? = { null },
    onLoadSeasonEpisodes: suspend (tmdbId: Int, seasonNumber: Int) -> List<TmdbEpisodeDetails> = { _, _ -> emptyList() },
    onLoadRelated: suspend (StreamContent) -> List<StreamContent> = { emptyList() },
    onSelectRelated: (StreamContent) -> Unit = {},
    onOpenSources: (() -> Unit)? = null,
    isOnline: Boolean = true,
    isOverlayCovered: Boolean = false,
) {
    val primaryFocusRequester = remember { FocusRequester() }
    val sourcesButtonFocusRequester = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV

    var isSourcesDrawerOpen by remember(content.id) { mutableStateOf(false) }
    var isInfoDialogOpen by remember(content.id) { mutableStateOf(false) }
    var isSynopsisExpanded by remember(content.id) { mutableStateOf(false) }
    var hasOpenedSourcesDrawer by remember(content.id) { mutableStateOf(false) }
    val infoButtonFocusRequester = remember { FocusRequester() }
    var hasOpenedInfoDialog by remember(content.id) { mutableStateOf(false) }
    var lastFocusedActionKey by remember(content.id) { mutableStateOf<String?>(null) }
    val episodeFocusRequesters = remember(content.id) { mutableMapOf<Int, FocusRequester>() }
    var wasOverlayCovered by remember(content.id) { mutableStateOf(false) }
    var wasOffline by remember(content.id) { mutableStateOf(!isOnline) }

    LaunchedEffect(content.id) {
        scrollState.scrollTo(0)
        if (!isOverlayCovered) {
            runCatching { primaryFocusRequester.requestFocus() }
        }
    }
    BackHandler(enabled = !isSourcesDrawerOpen && !isInfoDialogOpen && !isOverlayCovered, onBack = onBack)

    LaunchedEffect(isSourcesDrawerOpen) {
        if (!isSourcesDrawerOpen && hasOpenedSourcesDrawer) {
            delay(60L)
            runCatching { sourcesButtonFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(isInfoDialogOpen) {
        if (!isInfoDialogOpen && hasOpenedInfoDialog) {
            delay(60L)
            runCatching { infoButtonFocusRequester.requestFocus() }
        }
    }

    // Restore focus directly back to the exact episode card or Play button when returning from Player/WebView.
    LaunchedEffect(isTv, isOverlayCovered) {
        if (isOverlayCovered) {
            wasOverlayCovered = true
        } else if (wasOverlayCovered) {
            wasOverlayCovered = false
            if (isTv) {
                val targetRequester = when (val key = lastFocusedActionKey) {
                    "play" -> primaryFocusRequester
                    null -> primaryFocusRequester
                    else -> key.removePrefix("ep-").toIntOrNull()?.let { episodeFocusRequesters[it] } ?: primaryFocusRequester
                }
                repeat(5) {
                    if (runCatching { targetRequester.requestFocus() }.isSuccess) return@LaunchedEffect
                    delay(40L)
                }
            }
        }
    }

    var richDetails by remember(content.id) { mutableStateOf<TmdbContentDetails?>(null) }
    var detailsLoaded by remember(content.id) { mutableStateOf(false) }
    var episodes by remember(content.id) { mutableStateOf<List<TmdbEpisodeDetails>>(emptyList()) }
    var relatedItems by remember(content.id) { mutableStateOf<List<StreamContent>>(emptyList()) }
    var isLoadingRelated by remember(content.id) { mutableStateOf(false) }
    var streamUpdate by remember(content.id) { mutableStateOf(SourceResolutionUpdate()) }
    var selectedStreamFilter by remember(content.id) { mutableStateOf("All") }
    var resolveNonce by remember(content.id) { mutableIntStateOf(0) }
    val uiScope = rememberCoroutineScope()

    LaunchedEffect(isOnline) {
        if (!isOnline) {
            wasOffline = true
        } else if (wasOffline) {
            wasOffline = false
            resolveNonce++
        }
    }

    LaunchedEffect(content.id, resolveNonce) {
        richDetails = try {
            onLoadDetails(content)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        detailsLoaded = true
    }

    val effectiveImdbId = content.imdbId?.takeIf { it.isNotBlank() } ?: richDetails?.imdbId?.takeIf { it.isNotBlank() }
    val effectiveTmdbId = content.tmdbId?.takeIf { it > 0 } ?: richDetails?.tmdbId?.takeIf { it > 0 }
    val effectiveContent = remember(content, richDetails) {
        content.copy(
            imdbId = effectiveImdbId,
            tmdbId = effectiveTmdbId,
            backdropUrl = content.backdropUrl?.takeIf { it.isNotBlank() } ?: richDetails?.backdropUrl?.takeIf { it.isNotBlank() },
            posterUrl = content.posterUrl?.takeIf { it.isNotBlank() } ?: richDetails?.posterUrl?.takeIf { it.isNotBlank() },
            description = content.description?.takeIf { it.isNotBlank() } ?: richDetails?.overview?.takeIf { it.isNotBlank() },
            releaseYear = content.releaseYear?.takeIf { it > 0 } ?: richDetails?.releaseYear?.takeIf { it > 0 },
            runtimeMinutes = content.runtimeMinutes?.takeIf { it > 0 } ?: richDetails?.runtimeMinutes?.takeIf { it > 0 },
            rating = content.rating?.takeIf { it > 0.0 } ?: richDetails?.voteAverage?.takeIf { it > 0.0 },
            genres = content.genres.filter { it.isNotBlank() }.ifEmpty { richDetails?.genres.orEmpty().filter { it.isNotBlank() } },
        )
    }

    val isSeriesLike = effectiveContent.contentType == ContentType.SERIES ||
        effectiveContent.contentType == ContentType.EPISODE

    LaunchedEffect(content.id, detailsLoaded) {
        if (!detailsLoaded) return@LaunchedEffect
        isLoadingRelated = true
        relatedItems = try {
            onLoadRelated(effectiveContent)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        isLoadingRelated = false
    }

    val heroImageUrl = effectiveContent.backdropUrl ?: effectiveContent.posterUrl
    val hasDirectStream = !effectiveContent.streamUrl.isNullOrBlank()
    val embedProviders = remember(
        effectiveContent.id,
        effectiveContent.tmdbId,
        effectiveContent.imdbId,
        effectiveContent.contentType,
    ) {
        EmbedProviderRegistry.forContent(effectiveContent)
    }

    var selectedSeason by remember(content.id) { mutableIntStateOf(content.seasonNumber ?: 1) }
    var selectedEpisode by remember(content.id) { mutableIntStateOf(content.episodeNumber ?: 1) }
    var pendingAutoPlayEpisode by remember(content.id) { mutableStateOf<Int?>(null) }
    var pendingPlayMovie by remember(content.id) { mutableStateOf(false) }
    var isPreparingPlayback by remember(content.id) { mutableStateOf(false) }
    var waitCapReached by remember(content.id, selectedSeason, selectedEpisode, resolveNonce) { mutableStateOf(false) }

    LaunchedEffect(effectiveTmdbId, selectedSeason, isSeriesLike, resolveNonce) {
        val tmdbId = effectiveTmdbId
        episodes = if (tmdbId != null && isSeriesLike) {
            try {
                onLoadSeasonEpisodes(tmdbId, selectedSeason)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
    }

    LaunchedEffect(
        effectiveContent.id,
        effectiveContent.imdbId,
        effectiveContent.tmdbId,
        selectedSeason,
        selectedEpisode,
        resolveNonce,
    ) {
        try {
            streamUpdate = SourceResolutionUpdate(isSearching = true)
            onResolveStreams(effectiveContent, selectedSeason, selectedEpisode).collect { update ->
                streamUpdate = update
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            streamUpdate = SourceResolutionUpdate(isSearching = false)
        }
    }

    val launchCandidates: (List<ResolvedStreamCandidate>, ResolvedStreamCandidate?) -> Unit = { queue, preferred ->
        if (onPlayQueue != null) {
            uiScope.launch {
                isPreparingPlayback = true
                try {
                    onPlayQueue(
                        queue,
                        preferred,
                        if (isSeriesLike) selectedSeason else null,
                        if (isSeriesLike) selectedEpisode else null,
                    )
                } finally {
                    isPreparingPlayback = false
                }
            }
        } else {
            val chosen = preferred ?: queue.firstOrNull()
            if (chosen != null) onPlayCandidate(chosen) else onPlay()
        }
    }

    val launchFallbackOrPlay: (Int) -> Unit = { ep ->
        when {
            hasDirectStream -> onPlay()
            embedProviders.isNotEmpty() -> onLaunchEmbed(embedProviders.first(), selectedSeason, ep)
            else -> onPlay()
        }
    }

    // Cap wait time once a good Multi-Audio / 1080p+ / 720p stream is ready so one hung scraper doesn't stall playback.
    LaunchedEffect(pendingPlayMovie, pendingAutoPlayEpisode, selectedSeason, selectedEpisode) {
        if (!pendingPlayMovie && pendingAutoPlayEpisode == null) {
            waitCapReached = false
            return@LaunchedEffect
        }
        waitCapReached = false
        delay(3_500L)
        waitCapReached = true
    }

    val topCandidate = streamUpdate.candidates.firstOrNull()
    val isPlayBusy = pendingPlayMovie || isPreparingPlayback || (pendingAutoPlayEpisode == selectedEpisode)

    val primaryPlayAction: () -> Unit = {
        lastFocusedActionKey = "play"
        if (!isPlayBusy) {
            when {
                !streamUpdate.isSearching && streamUpdate.candidates.isNotEmpty() -> {
                    launchCandidates(streamUpdate.candidates, null)
                }
                streamUpdate.isSearching -> {
                    pendingPlayMovie = true
                }
                else -> launchFallbackOrPlay(selectedEpisode)
            }
        }
    }

    // Direct-start playback once all servers finish OR wait cap is reached with candidates available.
    LaunchedEffect(
        pendingPlayMovie,
        pendingAutoPlayEpisode,
        selectedEpisode,
        streamUpdate.candidates,
        streamUpdate.isSearching,
        waitCapReached,
    ) {
        val targetEp = pendingAutoPlayEpisode
        val waitingForMovie = pendingPlayMovie
        val waitingForEpisode = targetEp != null && targetEp == selectedEpisode
        if (!waitingForMovie && !waitingForEpisode) return@LaunchedEffect

        val hasStrongCandidate = streamUpdate.candidates.any {
            it.hasMultiAudio || it.qualityLabel in setOf("4K", "1440P", "1080P")
        }
        val readyToLaunch = !streamUpdate.isSearching ||
            (waitCapReached && streamUpdate.candidates.isNotEmpty()) ||
            (waitCapReached && hasStrongCandidate)

        if (readyToLaunch) {
            pendingPlayMovie = false
            pendingAutoPlayEpisode = null
            if (streamUpdate.candidates.isNotEmpty()) {
                launchCandidates(streamUpdate.candidates, null)
            } else {
                launchFallbackOrPlay(targetEp ?: selectedEpisode)
            }
        }
    }

    val primaryPlayLabel = when {
        pendingPlayMovie -> if (streamUpdate.totalSources > 0) {
            "Checking Servers (${streamUpdate.completedSources}/${streamUpdate.totalSources})…"
        } else {
            "Finding Best Source…"
        }
        isPreparingPlayback -> "Verifying Stream…"
        isSeriesLike && topCandidate != null -> buildString {
            append("Play S${selectedSeason}E${selectedEpisode}")
            topCandidate.qualityLabel?.let { append(" • $it") }
            if (topCandidate.hasMultiAudio) append(" • Multi-Audio")
        }
        isSeriesLike -> "Play S${selectedSeason}E${selectedEpisode}"
        topCandidate != null -> buildString {
            append("Play")
            topCandidate.qualityLabel?.let { append(" • $it") }
            if (topCandidate.hasMultiAudio) append(" • Multi-Audio")
        }
        else -> "Play"
    }

    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamFlowColors.Background)
            .verticalScroll(scrollState),
    ) {
        // Edge-to-edge cinematic backdrop sized naturally to its foreground Column (no IntrinsicSize,
        // which is forbidden around SubcomposeLayout children like LazyRow) so Episodes follow right below Play.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isTv) 380.dp else 300.dp)
                .background(StreamFlowColors.SurfaceVariant),
        ) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    tint = StreamFlowColors.Muted.copy(alpha = 0.35f),
                    modifier = Modifier.size(if (isTv) 68.dp else 52.dp),
                )
            }
            if (!heroImageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(heroImageUrl)
                        .crossfade(false)
                        .build(),
                    contentDescription = effectiveContent.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            }

            // Lighter top scrim keeps the upper banner artwork clearly visible while keeping Back crisp.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to Color.Black.copy(alpha = 0.38f),
                                0.35f to Color.Transparent,
                                0.58f to StreamFlowColors.Background.copy(alpha = 0.45f),
                                0.80f to StreamFlowColors.Background.copy(alpha = 0.84f),
                                1f to StreamFlowColors.Background,
                            ),
                        ),
                    ),
            )
            // Soft left-side scrim for crisp typography without darkening the right side of the banner.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to Color.Black.copy(alpha = 0.36f),
                                0.48f to Color.Transparent,
                                1f to Color.Transparent,
                            ),
                        ),
                    ),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(
                        start = if (isTv) 40.dp else 16.dp,
                        end = if (isTv) 40.dp else 16.dp,
                        top = if (isTv) 22.dp else 12.dp,
                        bottom = if (isTv) 24.dp else 18.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(if (isTv) 10.dp else 7.dp),
            ) {
                UniversalIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                )

                // Breathing room so the banner artwork is clearly visible above the title.
                androidx.compose.foundation.layout.Spacer(
                    modifier = Modifier.height(if (isTv) 128.dp else 96.dp),
                )

                val typeLabel = effectiveContent.contentType.label.uppercase()
                if (typeLabel.isNotBlank()) {
                    Text(
                        text = typeLabel,
                        color = Color.White.copy(alpha = 0.76f),
                        fontSize = if (isTv) 12.sp else 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.8.sp,
                    )
                }
                Text(
                    text = effectiveContent.title,
                    style = if (isTv) StreamFlowType.heroTitle else StreamFlowType.heroTitleMobile,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = if (isTv) 780.dp else 520.dp),
                )
                val metaText = listOfNotNull(
                    effectiveContent.rating?.let { "★ %.1f".format(it) },
                    effectiveContent.releaseYear?.toString(),
                    effectiveContent.runtimeMinutes?.let { formatRuntime(it) },
                    effectiveContent.genres.take(2).takeIf { it.isNotEmpty() }?.joinToString(" / "),
                ).joinToString("  •  ")
                if (metaText.isNotEmpty()) {
                    Text(
                        text = metaText,
                        color = Color.White.copy(alpha = 0.82f),
                        style = StreamFlowType.meta,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = if (isTv) 780.dp else 520.dp),
                    )
                }

                // Movie/series summary sits directly below the rating line; focusable on TV & tappable on mobile to expand.
                val summaryText = effectiveContent.description?.trim().orEmpty()
                if (summaryText.isNotEmpty()) {
                    var summaryFocused by remember { mutableStateOf(false) }
                    val summaryShape = RoundedCornerShape(12.dp)
                    Column(
                        modifier = Modifier
                            .widthIn(max = if (isTv) 740.dp else 520.dp)
                            .onFocusChanged { summaryFocused = it.isFocused }
                            .clip(summaryShape)
                            .background(
                                if (summaryFocused) Color.White.copy(alpha = 0.14f)
                                else Color.Transparent,
                            )
                            .border(
                                width = if (summaryFocused) 1.dp else 0.dp,
                                color = if (summaryFocused) Color.White.copy(alpha = 0.45f) else Color.Transparent,
                                shape = summaryShape,
                            )
                            .tvClickable { isSynopsisExpanded = !isSynopsisExpanded }
                            .padding(horizontal = if (summaryFocused) 10.dp else 0.dp, vertical = if (summaryFocused) 6.dp else 2.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = summaryText,
                            color = Color.White.copy(alpha = 0.90f),
                            fontSize = if (isTv) 14.sp else 13.sp,
                            lineHeight = if (isTv) 20.sp else 19.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = if (isSynopsisExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (summaryText.length > 120 || isSynopsisExpanded) {
                            Text(
                                text = if (isSynopsisExpanded) "Show less ▲" else "Read full synopsis ▼",
                                color = if (summaryFocused) Color.White else Color.White.copy(alpha = 0.72f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // Single clean primary action bar with safe padding so focus scaling never clips Play or edge buttons.
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (isTv) 6.dp else 4.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item {
                        UniversalActionButton(
                            label = primaryPlayLabel,
                            icon = Icons.Filled.PlayArrow,
                            isPrimary = true,
                            isLoading = isPlayBusy,
                            onClick = primaryPlayAction,
                            modifier = Modifier.focusRequester(primaryFocusRequester),
                        )
                    }
                    item {
                        val sourcesLabel = if (!streamUpdate.isSearching && streamUpdate.candidates.isNotEmpty()) {
                            "Sources (${streamUpdate.candidates.size})"
                        } else {
                            "Sources"
                        }
                        UniversalActionButton(
                            label = sourcesLabel,
                            icon = Icons.AutoMirrored.Filled.List,
                            isHighlighted = isSourcesDrawerOpen,
                            onClick = {
                                hasOpenedSourcesDrawer = true
                                isSourcesDrawerOpen = true
                            },
                            modifier = Modifier.focusRequester(sourcesButtonFocusRequester),
                        )
                    }
                    item {
                        UniversalActionButton(
                            label = if (isInWatchlist) "Saved" else "Watchlist",
                            icon = if (isInWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            isHighlighted = isInWatchlist,
                            onClick = onToggleWatchlist,
                            expandable = true,
                        )
                    }
                    if (effectiveContent.tmdbId != null) {
                        item {
                            UniversalActionButton(
                                label = "Trailer",
                                icon = Icons.Filled.SmartDisplay,
                                onClick = onWatchTrailer,
                                expandable = true,
                            )
                        }
                    }
                    item {
                        UniversalActionButton(
                            label = "Info",
                            icon = Icons.Filled.Info,
                            isHighlighted = isInfoDialogOpen,
                            onClick = {
                                hasOpenedInfoDialog = true
                                isInfoDialogOpen = true
                            },
                            expandable = true,
                            modifier = Modifier.focusRequester(infoButtonFocusRequester),
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    start = if (isTv) 40.dp else 16.dp,
                    end = if (isTv) 40.dp else 16.dp,
                    top = if (isTv) 10.dp else 8.dp,
                    bottom = if (isTv) 48.dp else 32.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(if (isTv) 22.dp else 16.dp),
        ) {
            if (!isOnline) {
                OfflineStatusBanner(compact = true)
            }

            // Episodes first (for series), then related titles. Detailed Genres/Creators/Cast live in the ⓘ Info panel.
            if (isSeriesLike) {
                EpisodesSection(
                    seasons = richDetails?.seasons.orEmpty(),
                    episodes = episodes,
                    selectedSeason = selectedSeason,
                    selectedEpisode = selectedEpisode,
                    loadingEpisode = pendingAutoPlayEpisode ?: if (isPreparingPlayback) selectedEpisode else null,
                    focusRequesterForEpisode = { epNum ->
                        episodeFocusRequesters.getOrPut(epNum) { FocusRequester() }
                    },
                    onSelectSeason = { seasonNum ->
                        selectedSeason = seasonNum
                        selectedEpisode = 1
                        pendingAutoPlayEpisode = null
                        pendingPlayMovie = false
                    },
                    onSelectEpisodeAndPlay = { epNum ->
                        lastFocusedActionKey = "ep-$epNum"
                        if (!isPreparingPlayback) {
                            if (epNum == selectedEpisode && !streamUpdate.isSearching && streamUpdate.candidates.isNotEmpty()) {
                                launchCandidates(streamUpdate.candidates, null)
                            } else {
                                selectedEpisode = epNum
                                pendingAutoPlayEpisode = epNum
                            }
                        }
                    },
                    onStepSeason = { delta ->
                        val next = (selectedSeason + delta).coerceAtLeast(1)
                        if (next != selectedSeason) {
                            selectedSeason = next
                            selectedEpisode = 1
                            pendingAutoPlayEpisode = null
                        }
                    },
                    onStepEpisode = { delta ->
                        selectedEpisode = (selectedEpisode + delta).coerceAtLeast(1)
                        pendingAutoPlayEpisode = null
                    },
                    onBrowseSources = primaryPlayAction,
                )
            }

            RelatedSection(
                items = relatedItems,
                isLoading = isLoadingRelated,
                isTv = isTv,
                onSelectRelated = onSelectRelated,
            )
        }
    }

    if (isInfoDialogOpen) {
        ContentInfoDialog(
            content = effectiveContent,
            richDetails = richDetails,
            isSeriesLike = isSeriesLike,
            isTv = isTv,
            onDismiss = { isInfoDialogOpen = false },
        )
    }

    if (isSourcesDrawerOpen) {
        SourcesDrawerDialog(
            isTv = isTv,
            isSeriesLike = isSeriesLike,
            selectedSeason = selectedSeason,
            selectedEpisode = selectedEpisode,
            streamUpdate = streamUpdate,
            selectedFilter = selectedStreamFilter,
            embedProviders = embedProviders,
            savedWebsites = savedWebsites,
            hasDirectStream = hasDirectStream,
            onSelectFilter = { selectedStreamFilter = it },
            onRefreshStreams = { resolveNonce++ },
            onOpenSourcesHub = onOpenSources?.let { hub ->
                {
                    isSourcesDrawerOpen = false
                    hub()
                }
            },
            onPlayCandidate = { candidate ->
                isSourcesDrawerOpen = false
                launchCandidates(streamUpdate.candidates, candidate)
            },
            onLaunchEmbed = { provider ->
                isSourcesDrawerOpen = false
                onLaunchEmbed(provider, selectedSeason, selectedEpisode)
            },
            onOpenWebsite = { site ->
                isSourcesDrawerOpen = false
                onOpenWebsite(site)
            },
            onDismiss = { isSourcesDrawerOpen = false },
        )
    }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SourcesDrawerDialog(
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
                enter = fadeIn(animationSpec = tween(180)),
                exit = fadeOut(animationSpec = tween(150)),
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
                enter = slideInHorizontally(
                    animationSpec = tween(240),
                    initialOffsetX = { it },
                ),
                exit = slideOutHorizontally(
                    animationSpec = tween(180),
                    targetOffsetX = { it },
                ),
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
private fun RelatedSection(
    items: List<StreamContent>,
    isLoading: Boolean,
    isTv: Boolean,
    onSelectRelated: (StreamContent) -> Unit,
) {
    if (!isLoading && items.isEmpty()) return
    val posterWidth: Dp = if (isTv) 142.dp else 118.dp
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
                        rowItems.forEach { item ->
                            RelatedPosterCard(
                                item = item,
                                posterWidth = posterWidth,
                                modifier = Modifier.weight(1f),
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
private fun RelatedPosterCard(
    item: StreamContent,
    posterWidth: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val density = LocalDensity.current
    val widthPx = with(density) { posterWidth.roundToPx() }
    val heightPx = with(density) { (posterWidth * 1.5f).roundToPx() }
    val imageModel = remember(item.posterUrl, item.id, widthPx, heightPx) {
        item.posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .placeholderMemoryCacheKey(url)
                .size(widthPx, heightPx)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }
    val meta = remember(item.releaseYear, item.contentType) {
        listOfNotNull(
            item.releaseYear?.toString(),
            item.contentType.label,
        ).joinToString("  •  ")
    }

    Column(
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused }
            .tvClickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .tvFocusEffect(
                    focused = isFocused,
                    cornerRadius = 14.dp,
                    focusedScale = 1.045f,
                    ringWidth = 2.dp,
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
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            item.rating?.takeIf { it > 0.0 }?.let { rating ->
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
        Column(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = item.title,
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

@Composable
private fun EpisodesSection(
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
        Text(
            text = "Episodes",
            style = StreamFlowType.sectionTitle,
        )
        if (seasons.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(seasons, key = { it.seasonNumber }) { season ->
                    UniversalActionButton(
                        label = season.name,
                        isHighlighted = season.seasonNumber == selectedSeason,
                        onClick = { onSelectSeason(season.seasonNumber) },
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
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp),
            ) {
                items(episodes, key = { "${it.seasonNumber}-${it.episodeNumber}" }) { ep ->
                    EpisodeCard(
                        episode = ep,
                        isSelected = ep.episodeNumber == selectedEpisode,
                        isStarting = ep.episodeNumber == loadingEpisode,
                        modifier = Modifier.focusRequester(focusRequesterForEpisode(ep.episodeNumber)),
                        onClick = { onSelectEpisodeAndPlay(ep.episodeNumber) },
                    )
                }
            }
        }
    }
}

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
    val showFullContext = (isTv && isFocused) || isLongPressedExpanded
    val cardWidth = if (isTv) 300.dp else 256.dp
    val thumbShape = RoundedCornerShape(14.dp)
    val cardShape = RoundedCornerShape(16.dp)
    val interactionSource = remember { MutableInteractionSource() }

    val imageRequest = remember(episode.stillUrl) {
        episode.stillUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(512, 288)
                .crossfade(false)
                .build()
        }
    }
    val borderColor by animateColorAsState(
        targetValue = when {
            isSelected && !isFocused -> Color.White.copy(alpha = 0.55f)
            isFocused -> Color.White.copy(alpha = 0.42f)
            else -> Color.White.copy(alpha = 0.08f)
        },
        animationSpec = tween(180),
        label = "episodeCardBorder",
    )
    val playCircleColor by animateColorAsState(
        targetValue = if (isFocused || isStarting) Color.White.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.6f),
        animationSpec = tween(160),
        label = "episodePlayCircle",
    )
    val playIconTint by animateColorAsState(
        targetValue = if (isFocused) Color.Black else Color.White,
        animationSpec = tween(160),
        label = "episodePlayTint",
    )
    val badgeBg by animateColorAsState(
        targetValue = if (isSelected) Color.White else Color.Black.copy(alpha = 0.72f),
        animationSpec = tween(160),
        label = "episodeBadgeBg",
    )
    val badgeText by animateColorAsState(
        targetValue = if (isSelected) Color.Black else Color.White,
        animationSpec = tween(160),
        label = "episodeBadgeText",
    )
    val contextMetaColor by animateColorAsState(
        targetValue = if (isFocused || isSelected) Color.White.copy(alpha = 0.82f) else StreamFlowColors.Muted,
        animationSpec = tween(160),
        label = "episodeMetaColor",
    )
    val titleColor by animateColorAsState(
        targetValue = if (isFocused) Color.White else StreamFlowColors.OnBackground,
        animationSpec = tween(160),
        label = "episodeTitleColor",
    )

    val expandedCardBg by animateColorAsState(
        targetValue = if (showFullContext) Color.White.copy(alpha = 0.11f) else Color.Transparent,
        animationSpec = tween(150),
        label = "episodeCardExpandedBg",
    )

    Column(
        modifier = modifier
            .width(cardWidth)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = showFullContext,
                cornerRadius = 16.dp,
                focusedScale = 1.045f,
                ringWidth = 0.dp,
            )
            .clip(cardShape)
            .background(expandedCardBg)
            .animateContentSize(animationSpec = tween(180))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = { isLongPressedExpanded = !isLongPressedExpanded },
            )
            .padding(if (showFullContext) 8.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Apple TV-style 16:9 thumbnail
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(thumbShape)
                .background(StreamFlowColors.SurfaceVariant)
                .border(
                    width = if (isSelected && !isFocused) 1.5.dp else 1.dp,
                    color = borderColor,
                    shape = thumbShape,
                ),
        ) {
            // Layered fallback icon when stillUrl is absent or loading
            Icon(
                imageVector = Icons.Filled.Movie,
                contentDescription = null,
                tint = StreamFlowColors.Muted.copy(alpha = 0.4f),
                modifier = Modifier
                    .size(34.dp)
                    .align(Alignment.Center),
            )

            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = episode.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Bottom gradient scrim for legible badges
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.72f),
                        ),
                    ),
            )

            // Play indicator or starting spinner on focus/selection
            if (isStarting || isFocused || isSelected) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(playCircleColor),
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
                            tint = playIconTint,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            }

            // Episode badge (bottom-left)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(badgeBg)
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "S${episode.seasonNumber} E${episode.episodeNumber}",
                    color = badgeText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            // Runtime badge (bottom-right)
            episode.runtimeMinutes?.let { runtime ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "${runtime}m",
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        // Context metadata below thumbnail
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val contextMeta = listOfNotNull(
                "EPISODE ${episode.episodeNumber}",
                episode.voteAverage?.takeIf { it > 0.0 }?.let { "★ ${String.format(Locale.US, "%.1f", it)}" },
                episode.airDate?.takeIf { it.isNotBlank() },
            ).joinToString("  •  ")
            Text(
                text = contextMeta,
                color = contextMetaColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = episode.name,
                color = titleColor,
                fontSize = if (isTv) 15.sp else 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (showFullContext) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!episode.overview.isNullOrBlank()) {
                Text(
                    text = episode.overview,
                    color = if (showFullContext) Color.White.copy(alpha = 0.85f) else StreamFlowColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = if (showFullContext) 17.sp else 16.sp,
                    maxLines = if (showFullContext) Int.MAX_VALUE else 2,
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
    val containerColor by animateColorAsState(
        targetValue = if (isFocused) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.07f),
        animationSpec = tween(160),
        label = "sourceRowContainer",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) Color.White.copy(alpha = 0.36f) else Color.White.copy(alpha = 0.08f),
        animationSpec = tween(160),
        label = "sourceRowBorder",
    )
    val playTint by animateColorAsState(
        targetValue = if (isFocused) Color.White else StreamFlowColors.Muted,
        animationSpec = tween(160),
        label = "sourceRowPlayTint",
    )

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

private fun formatRuntime(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

@Composable
private fun ContentInfoDialog(
    content: StreamContent,
    richDetails: TmdbContentDetails?,
    isSeriesLike: Boolean,
    isTv: Boolean,
    onDismiss: () -> Unit,
) {
    val closeFocusRequester = remember { FocusRequester() }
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
                                model = remember(posterUrl) {
                                    ImageRequest.Builder(context)
                                        .data(posterUrl)
                                        .size(240, 360)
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

                // Scrollable structured detail cards
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = if (isTv) 390.dp else 460.dp)
                        .verticalScroll(rememberScrollState()),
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
