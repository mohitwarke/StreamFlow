package com.streamflow.app.ui.discover

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.embeds.EmbedProvider
import com.streamflow.app.integrations.embeds.EmbedProviderRegistry
import com.streamflow.app.integrations.providers.TmdbCatalogClient
import com.streamflow.app.integrations.providers.TmdbContentDetails
import com.streamflow.app.integrations.providers.TmdbEpisodeDetails
import com.streamflow.app.playback.SourceResolutionUpdate
import com.streamflow.app.ui.components.AppleTvEaseOut
import com.streamflow.app.ui.components.OfflineStatusBanner
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.components.calculateMobileDetailsHeroHeightDp
import com.streamflow.app.ui.components.heroStretchHeight
import com.streamflow.app.ui.components.heroStretchZoom
import com.streamflow.app.ui.components.rememberHeroStretchState
import com.streamflow.app.ui.components.rememberSkeletonStyle
import com.streamflow.app.ui.components.skeletonFill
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

private val DetailsHorizontalScrim = Brush.horizontalGradient(
    colorStops = arrayOf(
        0f to Color.Black.copy(alpha = 0.36f),
        0.48f to Color.Transparent,
        1f to Color.Transparent,
    ),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NativeContentDetailsScreen(
    content: StreamContent,
    isInWatchlist: Boolean,
    onPlay: () -> Unit,
    onWatchTrailer: () -> Unit,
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
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    val transitionsEnabled = LocalScreenTransitionsEnabled.current
    val heroEntrance = remember(content.id, transitionsEnabled) {
        Animatable(if (transitionsEnabled) 0f else 1f)
    }
    LaunchedEffect(content.id, transitionsEnabled) {
        if (!transitionsEnabled) {
            heroEntrance.snapTo(1f)
        } else {
            heroEntrance.snapTo(0f)
            heroEntrance.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = if (isTv) 150 else 230,
                    easing = AppleTvEaseOut,
                ),
            )
        }
    }
    val primaryFocusRequester = remember(content.id) { FocusRequester() }
    val sourcesButtonFocusRequester = remember(content.id) { FocusRequester() }
    // Fresh LazyListState per title so pushing A -> B -> C via "You May Also Like" never carries
    // stale scroll/fling/nested-scroll lock state across screens.
    val listState = remember(content.id) { LazyListState() }

    var isSourcesDrawerOpen by remember(content.id) { mutableStateOf(false) }
    var isInfoDialogOpen by remember(content.id) { mutableStateOf(false) }
    var hasOpenedSourcesDrawer by remember(content.id) { mutableStateOf(false) }
    val infoButtonFocusRequester = remember(content.id) { FocusRequester() }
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
        if (!showBelowFold) {
            delay(if (isTv) 120L else 60L)
            showBelowFold = true
        }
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
        if (loadedRelated.isNotEmpty()) {
            if (cachedRelatedByContentId.size >= 16 && !cachedRelatedByContentId.containsKey(content.id)) {
                cachedRelatedByContentId.keys.firstOrNull()?.let { cachedRelatedByContentId.remove(it) }
            }
            cachedRelatedByContentId[content.id] = loadedRelated
        }
        isLoadingRelated = false
    }

    val placeholderHeroUrl = if (isTv) {
        effectiveContent.backdropUrl ?: effectiveContent.posterUrl
    } else {
        effectiveContent.posterUrl ?: effectiveContent.backdropUrl
    }
    val cachedArtwork = remember(effectiveContent.tmdbId, effectiveContent.contentType) {
        TmdbCatalogClient.getCachedDetailsArtwork(effectiveContent)
    }
    val preferredHeroUrl = if (isTv) {
        richDetails?.heroBackdropUrl ?: cachedArtwork?.heroBackdropUrl
    } else {
        richDetails?.heroPosterUrl ?: cachedArtwork?.heroPosterUrl
    }
    // Single clean reveal: on uncached online first opens (e.g. after Clear Data), avoid decoding
    // and flashing the text-baked default card poster just to swap it ~400 ms later.
    val isWaitingForCleanArtwork = preferredHeroUrl == null && !detailsLoaded && isOnline
    val heroImageUrl = when {
        preferredHeroUrl != null -> preferredHeroUrl
        isWaitingForCleanArtwork -> null
        else -> placeholderHeroUrl
    }
    val logoUrl = (richDetails?.logoUrl ?: cachedArtwork?.logoUrl)?.takeIf { it.isNotBlank() }
    val configuration = LocalConfiguration.current
    val heroDensity = LocalDensity.current
    val mobileHeroHeight = remember(configuration.screenWidthDp, configuration.screenHeightDp) {
        calculateMobileDetailsHeroHeightDp(configuration.screenWidthDp, configuration.screenHeightDp).dp
    }
    val mobileHeroHeightPx = with(heroDensity) { mobileHeroHeight.toPx() }
    val heroStretchState = rememberHeroStretchState(
        listState = listState,
        enabled = !isTv && transitionsEnabled,
    )
    // Cap decoded Details artwork (saves memory on 32 MB TV Coil cache while keeping mobile poster crisp).
    val heroWidthPx = if (isTv) {
        with(heroDensity) { configuration.screenWidthDp.dp.roundToPx() }.coerceIn(640, 1280)
    } else {
        with(heroDensity) { configuration.screenWidthDp.dp.roundToPx() }.coerceIn(540, 1080)
    }
    val heroHeightPx = if (isTv) {
        with(heroDensity) { configuration.screenHeightDp.dp.roundToPx() }.coerceIn(360, 720)
    } else {
        with(heroDensity) { mobileHeroHeight.roundToPx() }.coerceIn(720, 1440)
    }
    // Larger "You May Also Like" posters inside the Details content menu: 5 columns on TV
    // (~165 dp cards) and 2 on phones (~159 dp cards) instead of the old 6/3 grid.
    val relatedCols = if (isTv) 5 else 2
    val relatedPosterWidth = if (isTv) 168.dp else 160.dp
    val relatedPosterWidthPx = with(heroDensity) { relatedPosterWidth.roundToPx() }
    val relatedPosterHeightPx = with(heroDensity) { (relatedPosterWidth * 1.5f).roundToPx() }
    val relatedRows = remember(relatedItems, relatedCols) { relatedItems.chunked(relatedCols) }
    val heroImageRequest = remember(heroImageUrl, context, heroWidthPx, heroHeightPx, transitionsEnabled, isTv) {
        heroImageUrl?.takeIf { it.isNotBlank() }?.let { url ->
            val crossfadeMs = if (transitionsEnabled) {
                if (isTv) 160 else 200
            } else {
                0
            }
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .placeholderMemoryCacheKey(url)
                .size(heroWidthPx, heroHeightPx)
                .allowHardware(true)
                .crossfade(crossfadeMs)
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

    // Key source resolution on canonical identity (preferring TMDB ID over IMDb ID) so richDetails
    // filling in imdbId after initial load does NOT restart the collector or wipe found sources.
    val resolutionIdentity = remember(
        effectiveContent.id,
        effectiveContent.streamUrl,
        effectiveContent.tmdbId,
        effectiveContent.imdbId,
    ) {
        when {
            !effectiveContent.streamUrl.isNullOrBlank() -> "direct:${effectiveContent.id}"
            effectiveContent.tmdbId != null && effectiveContent.tmdbId > 0 -> "tmdb:${effectiveContent.tmdbId}"
            !effectiveContent.imdbId.isNullOrBlank() -> "imdb:${effectiveContent.imdbId.trim().lowercase()}"
            else -> "content:${effectiveContent.id}"
        }
    }
    LaunchedEffect(
        resolutionIdentity,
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

    val bestKnownQuality = bestKnownQualityLabel(
        streamUpdate.candidates.asSequence().map { it.qualityLabel },
    )
    val primaryPlayButton = buildPlayButtonContent(
        isSeriesLike = isSeriesLike,
        season = selectedSeason,
        episode = selectedEpisode,
        isPendingPlay = isPendingPlay,
        isPreparingPlayback = isPreparingPlayback,
        waitCapReached = waitCapReached,
        candidateCount = streamUpdate.candidates.size,
        completedSources = streamUpdate.completedSources,
        totalSources = streamUpdate.totalSources,
        qualityLabel = bestKnownQuality,
        hasMultiAudio = topCandidate?.hasMultiAudio == true,
        compact = false,
    )

    val detailsBringIntoViewSpec = if (isTv) TvDetailsBringIntoViewSpec else LocalBringIntoViewSpec.current
    val scrollOffsetPx = {
        if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset else mobileHeroHeightPx.toInt()
    }
    val headerCollapsed by remember(isTv, mobileHeroHeightPx) {
        derivedStateOf {
            if (isTv) false
            else scrollOffsetPx() > mobileHeroHeightPx * 0.45f
        }
    }
    androidx.compose.runtime.key(content.id) {
    Box(modifier = modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides detailsBringIntoViewSpec) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .then(if (!isTv) Modifier.nestedScroll(heroStretchState.nestedScrollConnection) else Modifier)
            .background(StreamFlowColors.Background),
        contentPadding = PaddingValues(bottom = if (isTv) 48.dp else 32.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
    ) {
        item(key = "details-hero", contentType = "details-hero") {
        // Edge-to-edge cinematic hero:
        // - TV stays compact so backdrop + title + synopsis + Play row fit inside 540.dp.
        // - Mobile highlights ~72% portrait poster with 0.5x parallax scroll & pull-down stretch
        //   (parallax portrait poster), pushing "You May Also Like" cleanly below the fold.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // Fluid Details arrival: TV gets a quick alpha fade; phones also settle from a
                // subtle 1.018x backdrop scale. GPU-only (no layout or content recomposition).
                .graphicsLayer {
                    val progress = heroEntrance.value
                    alpha = 0.82f + 0.18f * progress
                    val scale = if (isTv) 1f else 1.018f - 0.018f * progress
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
                .then(
                    if (isTv) {
                        Modifier.heightIn(min = 380.dp)
                    } else {
                        Modifier.heroStretchHeight(mobileHeroHeight) { heroStretchState.stretchPx }.clipToBounds()
                    },
                )
                .background(StreamFlowColors.SurfaceVariant),
        ) {
            if (heroImageRequest != null) {
                AsyncImage(
                    model = heroImageRequest,
                    contentDescription = effectiveContent.title,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier
                        .matchParentSize()
                        .then(
                            if (isTv) {
                                Modifier
                            } else {
                                Modifier
                                    .heroStretchZoom { heroStretchState.stretchPx }
                                    .graphicsLayer {
                                        clip = true
                                        translationY = scrollOffsetPx() * 0.5f
                                        scaleX = 1.04f
                                        scaleY = 1.04f
                                    }
                            },
                        ),
                )
            } else if (isWaitingForCleanArtwork) {
                val skeletonStyle = rememberSkeletonStyle()
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .skeletonFill(style = skeletonStyle, cornerRadius = 0.dp),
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
            val detailsVerticalScrim = remember(detailsBgColor, isTv) {
                if (isTv) {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.40f),
                            0.30f to Color.Transparent,
                            0.50f to detailsBgColor.copy(alpha = 0.56f),
                            0.74f to detailsBgColor.copy(alpha = 0.90f),
                            1f to detailsBgColor,
                        ),
                    )
                } else {
                    // Firmer lower gradient on mobile so eyebrow, logo/title, meta, and actions stay crisp over any poster.
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.36f),
                            0.28f to Color.Transparent,
                            0.44f to detailsBgColor.copy(alpha = 0.48f),
                            0.66f to detailsBgColor.copy(alpha = 0.88f),
                            0.84f to detailsBgColor.copy(alpha = 0.97f),
                            1f to detailsBgColor,
                        ),
                    )
                }
            }
            Box(modifier = Modifier.matchParentSize().background(detailsVerticalScrim))
            Box(modifier = Modifier.matchParentSize().background(DetailsHorizontalScrim))

            // Float Back button top-left so it doesn't push down the hero metadata/Play row.
            UniversalIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(
                        start = if (isTv) 40.dp else 16.dp,
                        top = if (isTv) 20.dp else 12.dp,
                    )
                    .onFocusChanged {
                        if (isTv && it.hasFocus && (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)) {
                            uiScope.launch { runCatching { listState.animateScrollToItem(0, 0) } }
                        }
                    },
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .animateContentSize(
                        animationSpec = tween(
                            durationMillis = if (transitionsEnabled) 160 else 0,
                            easing = AppleTvEaseOut,
                        ),
                    )
                    .padding(
                        start = if (isTv) 40.dp else 16.dp,
                        end = if (isTv) 40.dp else 16.dp,
                        top = if (isTv) 84.dp else 72.dp,
                        bottom = if (isTv) 20.dp else 18.dp,
                    ),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 7.dp),
            ) {
                val typeLabel = effectiveContent.contentType.label.uppercase()
                if (typeLabel.isNotBlank()) {
                    Text(
                        text = typeLabel,
                        color = Color.White.copy(alpha = 0.80f),
                        fontSize = if (isTv) 12.sp else 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.8.sp,
                    )
                }
                OfficialTitleLogo(
                    title = effectiveContent.title,
                    logoUrl = logoUrl,
                    fallbackLogoUrl = TmdbCatalogClient.metahubLogoUrl(effectiveImdbId),
                    fallbackStyle = if (isTv) StreamFlowType.heroTitle else StreamFlowType.heroTitleMobile,
                    maxLogoWidth = if (isTv) 400.dp else 280.dp,
                    maxLogoHeight = if (isTv) 84.dp else 72.dp,
                    maxFallbackWidth = if (isTv) 780.dp else 520.dp,
                )
                val metaText = remember(effectiveContent) {
                    listOfNotNull(
                        effectiveContent.rating?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "TMDB %.1f", it) },
                        effectiveContent.releaseYear?.toString(),
                        effectiveContent.runtimeMinutes?.let { formatRuntime(it) },
                        effectiveContent.genres.take(2).takeIf { it.isNotEmpty() }?.joinToString(" / "),
                    ).joinToString("  •  ")
                }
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

                // Compact synopsis left-aligned in StreamFlow's signature hero position;
                // tapping/clicking expands or collapses smoothly in place.
                val summaryText = effectiveContent.description?.trim().orEmpty()
                if (summaryText.isNotEmpty()) {
                    var isSynopsisExpanded by remember(content.id) { mutableStateOf(false) }
                    var hasSynopsisOverflow by remember(content.id, summaryText) { mutableStateOf(false) }
                    val collapsedLines = if (isTv) 3 else 2
                    Column(
                        modifier = Modifier
                            .widthIn(max = if (isTv) 740.dp else 520.dp)
                            .animateContentSize(
                                animationSpec = if (transitionsEnabled) {
                                    tween(durationMillis = 200, easing = AppleTvEaseOut)
                                } else {
                                    tween(durationMillis = 0)
                                },
                            )
                            .clickable(enabled = hasSynopsisOverflow || isSynopsisExpanded) {
                                isSynopsisExpanded = !isSynopsisExpanded
                            }
                            .padding(vertical = if (isTv) 2.dp else 1.dp),
                    ) {
                        Text(
                            text = summaryText,
                            color = Color.White.copy(alpha = 0.90f),
                            fontSize = if (isTv) 14.sp else 13.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Normal,
                            maxLines = if (isSynopsisExpanded) Int.MAX_VALUE else collapsedLines,
                            overflow = TextOverflow.Ellipsis,
                            onTextLayout = { layout ->
                                if (!isSynopsisExpanded) hasSynopsisOverflow = layout.hasVisualOverflow
                            },
                        )
                        if (hasSynopsisOverflow || isSynopsisExpanded) {
                            Text(
                                text = if (isSynopsisExpanded) "Show less" else "More",
                                color = Color.White.copy(alpha = 0.62f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }

                val sourcesLabel = if (!streamUpdate.isSearching && streamUpdate.candidates.isNotEmpty()) {
                    "Sources (${streamUpdate.candidates.size})"
                } else {
                    "Sources"
                }
                if (isTv) {
                    // Keep TV action row widths fixed (icon circles for secondary actions) so D-pad Left/Right
                    // never triggers Row relayout / horizontal button jumps on Mali-470 TVs.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 2.dp, end = 2.dp, top = 8.dp, bottom = 4.dp)
                            .onFocusChanged {
                                if (it.hasFocus && (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)) {
                                    uiScope.launch { runCatching { listState.animateScrollToItem(0, 0) } }
                                }
                            },
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UniversalActionButton(
                            label = primaryPlayButton.label,
                            badge = primaryPlayButton.qualityBadge,
                            status = primaryPlayButton.status,
                            icon = Icons.Filled.PlayArrow,
                            isPrimary = true,
                            isLoading = primaryPlayButton.showSpinner,
                            onClick = primaryPlayAction,
                            modifier = Modifier.focusRequester(primaryFocusRequester),
                        )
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
                        UniversalIconButton(
                            icon = if (isInWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = if (isInWatchlist) "Saved to Watchlist" else "Add to Watchlist",
                            popKey = isInWatchlist,
                            onClick = onToggleWatchlist,
                        )
                        if (effectiveContent.tmdbId != null) {
                            UniversalIconButton(
                                icon = Icons.Filled.SmartDisplay,
                                contentDescription = "Watch Trailer",
                                onClick = onWatchTrailer,
                            )
                        }
                        UniversalIconButton(
                            icon = Icons.Filled.Info,
                            contentDescription = "Info",
                            onClick = {
                                hasOpenedInfoDialog = true
                                isInfoDialogOpen = true
                            },
                            modifier = Modifier.focusRequester(infoButtonFocusRequester),
                        )
                    }
                } else {
                    // Mobile two-row layout: Play (weight 1f, 46.dp pill) alongside Watchlist/Trailer/Info
                    // (40.dp circles) on row 1, keeping Sources (40.dp compact pill) in its exact spot on row 2.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 2.dp, end = 2.dp, top = 8.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            UniversalActionButton(
                                label = primaryPlayButton.label,
                                badge = primaryPlayButton.qualityBadge,
                                status = primaryPlayButton.status,
                                cycleBadgeWithStatus = true,
                                icon = Icons.Filled.PlayArrow,
                                isPrimary = true,
                                isLoading = primaryPlayButton.showSpinner,
                                onClick = primaryPlayAction,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 46.dp)
                                    .focusRequester(primaryFocusRequester),
                            )
                            UniversalIconButton(
                                icon = if (isInWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = if (isInWatchlist) "Saved to Watchlist" else "Add to Watchlist",
                                popKey = isInWatchlist,
                                size = 40.dp,
                                iconSize = 18.dp,
                                onClick = onToggleWatchlist,
                            )
                            if (effectiveContent.tmdbId != null) {
                                UniversalIconButton(
                                    icon = Icons.Filled.SmartDisplay,
                                    contentDescription = "Watch Trailer",
                                    size = 40.dp,
                                    iconSize = 18.dp,
                                    onClick = onWatchTrailer,
                                )
                            }
                            UniversalIconButton(
                                icon = Icons.Filled.Info,
                                contentDescription = "Info",
                                size = 40.dp,
                                iconSize = 18.dp,
                                onClick = {
                                    hasOpenedInfoDialog = true
                                    isInfoDialogOpen = true
                                },
                                modifier = Modifier.focusRequester(infoButtonFocusRequester),
                            )
                        }
                        UniversalActionButton(
                            label = sourcesLabel,
                            icon = Icons.AutoMirrored.Filled.List,
                            isHighlighted = isSourcesDrawerOpen,
                            compact = true,
                            onClick = {
                                hasOpenedSourcesDrawer = true
                                isSourcesDrawerOpen = true
                            },
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .focusRequester(sourcesButtonFocusRequester),
                        )
                    }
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
                        isLoadingSeasons = !detailsLoaded && isOnline,
                        focusRequesterForEpisode = { epNum ->
                            episodeFocusRequesters.getOrPut(epNum) { FocusRequester() }
                        },
                        onSelectSeason = { seasonNum ->
                            if (seasonNum != selectedSeason) {
                                streamUpdate = SourceResolutionUpdate(isSearching = true)
                                waitCapReached = false
                            }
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
                                    if (epNum != selectedEpisode) {
                                        streamUpdate = SourceResolutionUpdate(isSearching = true)
                                        waitCapReached = false
                                    }
                                    selectedEpisode = epNum
                                    pendingAutoPlayEpisode = epNum
                                }
                            }
                        },
                        onStepSeason = { delta ->
                            val next = (selectedSeason + delta).coerceAtLeast(1)
                            if (next != selectedSeason) {
                                streamUpdate = SourceResolutionUpdate(isSearching = true)
                                waitCapReached = false
                                selectedSeason = next
                                selectedEpisode = 1
                                pendingAutoPlayEpisode = null
                            }
                        },
                        onStepEpisode = { delta ->
                            val next = (selectedEpisode + delta).coerceAtLeast(1)
                            if (next != selectedEpisode) {
                                streamUpdate = SourceResolutionUpdate(isSearching = true)
                                waitCapReached = false
                            }
                            selectedEpisode = next
                            pendingAutoPlayEpisode = null
                        },
                        onBrowseSources = primaryPlayAction,
                    )
                }
            }
        }

        if (showBelowFold && (isLoadingRelated || relatedItems.isNotEmpty())) {
            item(key = "details-related-header", contentType = "related-header") {
                RelatedSectionHeader(
                    isTv = isTv,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (isTv) 40.dp else 16.dp,
                            end = if (isTv) 40.dp else 16.dp,
                            top = if (isTv) 20.dp else 16.dp,
                            bottom = if (isTv) 10.dp else 10.dp,
                        ),
                )
            }
            if (isLoadingRelated && relatedItems.isEmpty()) {
                item(key = "details-related-loading", contentType = "related-loading") {
                    RelatedSectionLoadingRow(
                        isTv = isTv,
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(
                                start = if (isTv) 40.dp else 16.dp,
                                end = if (isTv) 40.dp else 16.dp,
                            ),
                    )
                }
            } else {
                itemsIndexed(
                    items = relatedRows,
                    key = { rowIdx, _ -> "details-related-row-$rowIdx" },
                    contentType = { _, _ -> "related-row" },
                ) { rowIdx, rowItems ->
                    RelatedGridRow(
                        rowItems = rowItems,
                        cols = relatedCols,
                        posterWidthPx = relatedPosterWidthPx,
                        posterHeightPx = relatedPosterHeightPx,
                        isTv = isTv,
                        focusRequesterForId = { relId ->
                            relatedFocusRequesters.getOrPut(relId) { FocusRequester() }
                        },
                        onSelectRelated = { related ->
                            lastFocusedActionKey = "related-${related.id}"
                            if (savedPositionsByContentId.size >= 16 && !savedPositionsByContentId.containsKey(content.id)) {
                                savedPositionsByContentId.keys.firstOrNull()?.let { savedPositionsByContentId.remove(it) }
                            }
                            savedPositionsByContentId[content.id] = Triple(
                                listState.firstVisibleItemIndex,
                                listState.firstVisibleItemScrollOffset,
                                "related-${related.id}",
                            )
                            onSelectRelated(related)
                        },
                        modifier = Modifier
                            .then(if (rowIdx == relatedRows.lastIndex) Modifier.navigationBarsPadding() else Modifier)
                            .padding(
                                start = if (isTv) 40.dp else 16.dp,
                                end = if (isTv) 40.dp else 16.dp,
                                bottom = if (isTv) 16.dp else 14.dp,
                            ),
                    )
                }
            }
        }
    }
    }

    if (!isTv && headerCollapsed) {
        // Sticky floating top bar fades in smoothly once the mobile hero scrolls past midpoint.
        // Alpha is computed inside graphicsLayer so scroll frames never recompose Details.
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .graphicsLayer {
                    val offsetPx = if (listState.firstVisibleItemIndex == 0) {
                        listState.firstVisibleItemScrollOffset.toFloat()
                    } else {
                        mobileHeroHeightPx
                    }
                    alpha = ((offsetPx - mobileHeroHeightPx * 0.45f) / (mobileHeroHeightPx * 0.25f)).coerceIn(0f, 1f)
                }
                .background(StreamFlowColors.Background.copy(alpha = 0.92f))
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            UniversalIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
                size = 38.dp,
                iconSize = 18.dp,
            )
            Text(
                text = effectiveContent.title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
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
            onDismiss = { isSourcesDrawerOpen = false },
        )
    }
    }
    }
}

/**
 * TV Details vertical scroll policy:
 * - Items already comfortably visible (e.g. Play / action buttons while the full hero fits)
 *   trigger zero scroll so the poster is NEVER cut in half on DPAD_DOWN to Play.
 * - Moving DOWN to Episodes or You May Also Like scrolls that row cleanly into view.
 */
internal fun calculateTvDetailsScrollDistance(
    offset: Float,
    size: Float,
    containerSize: Float,
): Float {
    if (containerSize <= 0f) return 0f
    val itemSize = size.coerceAtLeast(0f)
    val comfortTop = containerSize * 0.04f
    val comfortBottom = containerSize * 0.94f
    if (offset >= comfortTop && offset + itemSize <= comfortBottom) return 0f
    return when {
        offset < comfortTop -> offset - comfortTop
        itemSize > comfortBottom - comfortTop -> offset - comfortTop
        else -> (offset + itemSize) - comfortBottom
    }
}

@OptIn(ExperimentalFoundationApi::class)
private val TvDetailsBringIntoViewSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(
        offset: Float,
        size: Float,
        containerSize: Float,
    ): Float = calculateTvDetailsScrollDistance(offset, size, containerSize)
}
