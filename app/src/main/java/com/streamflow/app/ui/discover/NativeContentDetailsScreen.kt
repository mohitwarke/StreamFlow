package com.streamflow.app.ui.discover

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
    var hasOpenedSourcesDrawer by remember(content.id) { mutableStateOf(false) }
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
    BackHandler(enabled = !isSourcesDrawerOpen && !isOverlayCovered, onBack = onBack)

    LaunchedEffect(isSourcesDrawerOpen) {
        if (!isSourcesDrawerOpen && hasOpenedSourcesDrawer) {
            delay(60L)
            runCatching { sourcesButtonFocusRequester.requestFocus() }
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

    val effectiveImdbId = content.imdbId ?: richDetails?.imdbId
    val effectiveTmdbId = content.tmdbId ?: richDetails?.tmdbId
    val effectiveContent = remember(content, richDetails) {
        content.copy(
            imdbId = effectiveImdbId,
            tmdbId = effectiveTmdbId,
            backdropUrl = content.backdropUrl ?: richDetails?.backdropUrl,
            posterUrl = content.posterUrl ?: richDetails?.posterUrl,
            description = content.description ?: richDetails?.overview,
            releaseYear = content.releaseYear ?: richDetails?.releaseYear,
            runtimeMinutes = content.runtimeMinutes ?: richDetails?.runtimeMinutes,
            rating = content.rating ?: richDetails?.voteAverage,
            genres = content.genres.ifEmpty { richDetails?.genres.orEmpty() },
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
                .heightIn(min = if (isTv) 260.dp else 210.dp)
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
                        .crossfade(220)
                        .build(),
                    contentDescription = effectiveContent.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            }

            // Top scrim darkens the upper artwork so the top-aligned details stay crisp.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to Color.Black.copy(alpha = 0.80f),
                                0.44f to Color.Black.copy(alpha = 0.46f),
                                0.76f to Color.Black.copy(alpha = 0.12f),
                                1f to Color.Transparent,
                            ),
                        ),
                    ),
            )
            // Bottom scrim melts artwork into the content surface.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to Color.Transparent,
                                0.48f to StreamFlowColors.Background.copy(alpha = 0.22f),
                                0.76f to StreamFlowColors.Background.copy(alpha = 0.78f),
                                1f to StreamFlowColors.Background,
                            ),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0f to Color.Black.copy(alpha = 0.58f),
                                0.58f to Color.Black.copy(alpha = 0.10f),
                                1f to Color.Transparent,
                            ),
                        ),
                    ),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(
                        start = if (isTv) 28.dp else 14.dp,
                        end = if (isTv) 32.dp else 16.dp,
                        top = if (isTv) 12.dp else 8.dp,
                        bottom = if (isTv) 20.dp else 16.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 6.dp),
            ) {
                UniversalIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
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

                // Movie/series summary sits directly below the rating line.
                val summaryText = effectiveContent.description?.trim().orEmpty()
                if (summaryText.isNotEmpty()) {
                    Text(
                        text = summaryText,
                        color = Color.White.copy(alpha = 0.86f),
                        fontSize = if (isTv) 14.sp else 13.sp,
                        lineHeight = if (isTv) 19.sp else 18.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = if (isTv) 720.dp else 500.dp),
                    )
                }

                // Single clean primary action bar (top-aligned with the details).
                LazyRow(
                    modifier = Modifier.padding(top = if (isTv) 4.dp else 2.dp),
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
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    start = if (isTv) 32.dp else 16.dp,
                    end = if (isTv) 32.dp else 16.dp,
                    top = if (isTv) 8.dp else 6.dp,
                    bottom = if (isTv) 44.dp else 32.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(if (isTv) 20.dp else 16.dp),
        ) {
            if (!isOnline) {
                OfflineStatusBanner(compact = true)
            }

            // Episodes first (for series), then Info, then related titles.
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

            InfoSection(
                content = effectiveContent,
                richDetails = richDetails,
                isSeriesLike = isSeriesLike,
            )

            RelatedSection(
                items = relatedItems,
                isLoading = isLoadingRelated,
                isTv = isTv,
                onSelectRelated = onSelectRelated,
            )
        }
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
            text = "More Like This",
            style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
        )
        if (isLoading) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 12.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            ) {
                items(count = 5) {
                    Box(
                        modifier = Modifier
                            .width(posterWidth)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.07f)),
                    )
                }
            }
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(
                    horizontal = if (isTv) 4.dp else 2.dp,
                    vertical = if (isTv) 8.dp else 4.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 12.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    RelatedPosterCard(
                        item = item,
                        posterWidth = posterWidth,
                        onClick = { onSelectRelated(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RelatedPosterCard(
    item: StreamContent,
    posterWidth: Dp,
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
                .size(widthPx, heightPx)
                .crossfade(false)
                .build()
        }
    }
    val meta = listOfNotNull(
        item.releaseYear?.toString(),
        item.contentType.label,
    ).joinToString("  •  ")

    Column(
        modifier = Modifier
            .width(posterWidth)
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
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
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
    val cardWidth = if (isTv) 300.dp else 256.dp
    val thumbShape = RoundedCornerShape(14.dp)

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

    Column(
        modifier = modifier
            .width(cardWidth)
            .onFocusChanged { isFocused = it.isFocused }
            .tvClickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Apple TV-style 16:9 thumbnail: GPU lift on focus applies only to the artwork (size unchanged).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .tvFocusEffect(
                    focused = isFocused,
                    cornerRadius = 14.dp,
                    focusedScale = 1.045f,
                    ringWidth = 0.dp,
                )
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!episode.overview.isNullOrBlank()) {
                Text(
                    text = episode.overview,
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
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
private fun InfoSection(
    content: StreamContent,
    richDetails: TmdbContentDetails?,
    isSeriesLike: Boolean,
) {
    // Summary/overview now lives in the hero directly below the rating; this section keeps
    // secondary metadata (genres, creators, cast) only.
    val metaLines = buildList {
        if (content.genres.isNotEmpty()) add("Genres: ${content.genres.joinToString(", ")}")
        richDetails?.directorsOrCreators?.takeIf { it.isNotEmpty() }?.let {
            add((if (isSeriesLike) "Creators: " else "Director: ") + it.joinToString(", "))
        }
        richDetails?.cast?.take(8)?.takeIf { it.isNotEmpty() }?.let { cast ->
            add("Cast: " + cast.joinToString(", ") { it.name })
        }
    }
    if (metaLines.isEmpty()) return
    Column(
        modifier = Modifier.widthIn(max = 820.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        metaLines.forEach { line ->
            Text(
                text = line,
                color = StreamFlowColors.Muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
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
