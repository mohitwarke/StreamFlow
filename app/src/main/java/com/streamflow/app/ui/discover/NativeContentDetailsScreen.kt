package com.streamflow.app.ui.discover

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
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

private val DetailsHorizontalScrim = Brush.horizontalGradient(
    colorStops = arrayOf(
        0f to Color.Black.copy(alpha = 0.36f),
        0.48f to Color.Transparent,
        1f to Color.Transparent,
    ),
)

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
    val context = LocalContext.current
    val primaryFocusRequester = remember { FocusRequester() }
    val sourcesButtonFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV

    var isSourcesDrawerOpen by remember(content.id) { mutableStateOf(false) }
    var isInfoDialogOpen by remember(content.id) { mutableStateOf(false) }
    var hasOpenedSourcesDrawer by remember(content.id) { mutableStateOf(false) }
    val infoButtonFocusRequester = remember { FocusRequester() }
    var hasOpenedInfoDialog by remember(content.id) { mutableStateOf(false) }
    var lastFocusedActionKey by remember(content.id) { mutableStateOf<String?>(null) }
    val episodeFocusRequesters = remember(content.id) { mutableMapOf<Int, FocusRequester>() }
    val relatedFocusRequesters = remember(content.id) { mutableMapOf<String, FocusRequester>() }
    // Preserves scroll position, focused card, and loaded related list across Related stack pushes (A -> B -> A).
    // Automatically cleared when Details closes completely (nativeContentStack empty).
    val savedPositionsByContentId = remember {
        mutableMapOf<String, Triple<Int, Int, String?>>()
    }
    val cachedRelatedByContentId = remember { mutableMapOf<String, List<StreamContent>>() }
    var pendingRestoreRelatedKey by remember(content.id) { mutableStateOf<String?>(null) }
    var wasOverlayCovered by remember(content.id) { mutableStateOf(false) }
    var wasOffline by remember(content.id) { mutableStateOf(!isOnline) }

    LaunchedEffect(content.id) {
        val saved = savedPositionsByContentId[content.id]
        if (saved != null) {
            listState.scrollToItem(saved.first, saved.second)
            lastFocusedActionKey = saved.third
            if (saved.third?.startsWith("related-") == true) {
                pendingRestoreRelatedKey = saved.third
            } else if (!isOverlayCovered) {
                val target = when (val key = saved.third) {
                    null, "play" -> primaryFocusRequester
                    else -> key.removePrefix("ep-").toIntOrNull()?.let { episodeFocusRequesters[it] } ?: primaryFocusRequester
                }
                repeat(5) {
                    if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
                    delay(32L)
                }
            }
        } else {
            listState.scrollToItem(0)
            if (!isOverlayCovered) {
                runCatching { primaryFocusRequester.requestFocus() }
            }
        }
    }
    BackHandler(enabled = !isSourcesDrawerOpen && !isInfoDialogOpen && !isOverlayCovered) {
        savedPositionsByContentId.remove(content.id)
        onBack()
    }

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
                    else -> when {
                        key.startsWith("related-") -> relatedFocusRequesters[key.removePrefix("related-")] ?: primaryFocusRequester
                        else -> key.removePrefix("ep-").toIntOrNull()?.let { episodeFocusRequesters[it] } ?: primaryFocusRequester
                    }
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
    var relatedItems by remember(content.id) {
        mutableStateOf(cachedRelatedByContentId[content.id].orEmpty())
    }
    var isLoadingRelated by remember(content.id) { mutableStateOf(false) }
    var showBelowFold by remember(content.id) {
        mutableStateOf(savedPositionsByContentId.containsKey(content.id))
    }
    LaunchedEffect(pendingRestoreRelatedKey, relatedItems, showBelowFold, isOverlayCovered) {
        val key = pendingRestoreRelatedKey ?: return@LaunchedEffect
        if (!isTv || isOverlayCovered || !showBelowFold || relatedItems.isEmpty()) return@LaunchedEffect
        val relId = key.removePrefix("related-")
        val requester = relatedFocusRequesters[relId] ?: return@LaunchedEffect
        repeat(8) {
            if (runCatching { requester.requestFocus() }.isSuccess) {
                pendingRestoreRelatedKey = null
                return@LaunchedEffect
            }
            delay(36L)
        }
        pendingRestoreRelatedKey = null
    }
    LaunchedEffect(content.id) {
        delay(32L)
        showBelowFold = true
    }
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
        if (cachedRelatedByContentId.containsKey(content.id)) {
            relatedItems = cachedRelatedByContentId[content.id].orEmpty()
            return@LaunchedEffect
        }
        isLoadingRelated = true
        val loadedRelated = try {
            onLoadRelated(effectiveContent)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        relatedItems = loadedRelated
        if (loadedRelated.isNotEmpty()) cachedRelatedByContentId[content.id] = loadedRelated
        isLoadingRelated = false
    }

    val heroImageUrl = effectiveContent.backdropUrl ?: effectiveContent.posterUrl
    val configuration = LocalConfiguration.current
    val heroDensity = LocalDensity.current
    val heroWidthPx = with(heroDensity) { configuration.screenWidthDp.dp.roundToPx() }.coerceIn(1280, 1920)
    val heroHeightPx = with(heroDensity) { configuration.screenHeightDp.dp.roundToPx() }.coerceIn(720, 1080)
    val heroImageRequest = remember(heroImageUrl, context, heroWidthPx, heroHeightPx) {
        heroImageUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .placeholderMemoryCacheKey(url)
                .size(heroWidthPx, heroHeightPx)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }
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
    val isPendingPlay = pendingPlayMovie || (pendingAutoPlayEpisode == selectedEpisode)
    val isPlayBusy = isPreparingPlayback

    val primaryPlayAction: () -> Unit = {
        lastFocusedActionKey = "play"
        if (!isPlayBusy) {
            if (isPendingPlay) {
                // Pressing Play again while checking servers (movie OR episode) immediately skips waiting.
                pendingPlayMovie = false
                pendingAutoPlayEpisode = null
                if (streamUpdate.candidates.isNotEmpty()) {
                    launchCandidates(streamUpdate.candidates, null)
                } else {
                    launchFallbackOrPlay(selectedEpisode)
                }
            } else {
                when {
                    streamUpdate.candidates.any { it.hasMultiAudio || it.qualityLabel in setOf("4K", "1440P", "1080P") } -> {
                        launchCandidates(streamUpdate.candidates, null)
                    }
                    !streamUpdate.isSearching && streamUpdate.candidates.isNotEmpty() -> {
                        launchCandidates(streamUpdate.candidates, null)
                    }
                    streamUpdate.isSearching -> {
                        if (isSeriesLike) {
                            pendingAutoPlayEpisode = selectedEpisode
                        } else {
                            pendingPlayMovie = true
                        }
                    }
                    else -> launchFallbackOrPlay(selectedEpisode)
                }
            }
        }
    }

    // Start immediately once a strong candidate arrives, at the 3.5s cap with any candidate, or when search finishes.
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
        val readyToLaunch = hasStrongCandidate ||
            !streamUpdate.isSearching ||
            (waitCapReached && streamUpdate.candidates.isNotEmpty())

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
        isPendingPlay && waitCapReached && streamUpdate.candidates.isEmpty() -> "Tap to Skip to Embed…"
        isPendingPlay -> if (streamUpdate.totalSources > 0) {
            "Checking (${streamUpdate.completedSources}/${streamUpdate.totalSources}) • Skip"
        } else {
            "Finding Best Source • Skip"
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
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(StreamFlowColors.Background),
        contentPadding = PaddingValues(bottom = if (isTv) 48.dp else 32.dp),
    ) {
        item(key = "details-hero", contentType = "details-hero") {
        // Edge-to-edge cinematic backdrop sized naturally to its foreground Column (no IntrinsicSize).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isTv) 380.dp else 300.dp)
                .background(StreamFlowColors.SurfaceVariant),
        ) {
            if (heroImageRequest != null) {
                AsyncImage(
                    model = heroImageRequest,
                    contentDescription = effectiveContent.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            } else {
                Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Movie,
                        contentDescription = null,
                        tint = StreamFlowColors.Muted.copy(alpha = 0.35f),
                        modifier = Modifier.size(if (isTv) 68.dp else 52.dp),
                    )
                }
            }

            val detailsBgColor = StreamFlowColors.Background
            val detailsVerticalScrim = remember(detailsBgColor) {
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color.Black.copy(alpha = 0.38f),
                        0.35f to Color.Transparent,
                        0.58f to detailsBgColor.copy(alpha = 0.45f),
                        0.80f to detailsBgColor.copy(alpha = 0.84f),
                        1f to detailsBgColor,
                    ),
                )
            }
            Box(modifier = Modifier.matchParentSize().background(detailsVerticalScrim))
            Box(modifier = Modifier.matchParentSize().background(DetailsHorizontalScrim))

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

                // Full movie/series synopsis sits directly below the rating line (never truncated).
                val summaryText = effectiveContent.description?.trim().orEmpty()
                if (summaryText.isNotEmpty()) {
                    Text(
                        text = summaryText,
                        color = Color.White.copy(alpha = 0.90f),
                        fontSize = if (isTv) 14.sp else 13.sp,
                        lineHeight = if (isTv) 20.sp else 19.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier
                            .widthIn(max = if (isTv) 740.dp else 520.dp)
                            .padding(vertical = if (isTv) 2.dp else 1.dp),
                    )
                }

                // Plain Row for 5 fixed action buttons (eliminates LazyRow subcomposition overhead).
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 2.dp, end = 2.dp, top = if (isTv) 8.dp else 6.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UniversalActionButton(
                        label = primaryPlayLabel,
                        icon = Icons.Filled.PlayArrow,
                        isPrimary = true,
                        isLoading = isPlayBusy,
                        onClick = primaryPlayAction,
                        modifier = Modifier.focusRequester(primaryFocusRequester),
                    )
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
                    UniversalActionButton(
                        label = if (isInWatchlist) "Saved" else "Watchlist",
                        icon = if (isInWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        isHighlighted = isInWatchlist,
                        onClick = onToggleWatchlist,
                        expandable = true,
                    )
                    if (effectiveContent.tmdbId != null) {
                        UniversalActionButton(
                            label = "Trailer",
                            icon = Icons.Filled.SmartDisplay,
                            onClick = onWatchTrailer,
                            expandable = true,
                        )
                    }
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

        if (!isOnline) {
            item(key = "details-offline", contentType = "banner") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (isTv) 40.dp else 16.dp,
                            end = if (isTv) 40.dp else 16.dp,
                            top = 10.dp,
                        ),
                ) {
                    OfflineStatusBanner(compact = true)
                }
            }
        }

        // Episodes first (for series), then related titles. Detailed Genres/Creators/Cast live in the ⓘ Info panel.
        if (isSeriesLike) {
            item(key = "details-episodes", contentType = "episodes") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (isTv) 40.dp else 16.dp,
                            end = if (isTv) 40.dp else 16.dp,
                            top = if (isTv) 12.dp else 10.dp,
                        ),
                ) {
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
            }
        }

        if (showBelowFold) {
            item(key = "details-related", contentType = "related") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(
                            start = if (isTv) 40.dp else 16.dp,
                            end = if (isTv) 40.dp else 16.dp,
                            top = if (isTv) 22.dp else 16.dp,
                        ),
                ) {
                    RelatedSection(
                        items = relatedItems,
                        isLoading = isLoadingRelated,
                        isTv = isTv,
                        focusRequesterForId = { relId ->
                            relatedFocusRequesters.getOrPut(relId) { FocusRequester() }
                        },
                        onSelectRelated = { related ->
                            lastFocusedActionKey = "related-${related.id}"
                            savedPositionsByContentId[content.id] = Triple(
                                listState.firstVisibleItemIndex,
                                listState.firstVisibleItemScrollOffset,
                                "related-${related.id}",
                            )
                            onSelectRelated(related)
                        },
                    )
                }
            }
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
