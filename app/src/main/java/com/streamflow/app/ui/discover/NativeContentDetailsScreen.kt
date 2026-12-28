package com.streamflow.app.ui.discover

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartDisplay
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.embeds.EmbedProvider
import com.streamflow.app.integrations.embeds.EmbedProviderRegistry
import com.streamflow.app.integrations.providers.TmdbContentDetails
import com.streamflow.app.integrations.providers.TmdbEpisodeDetails
import com.streamflow.app.playback.SourceResolutionUpdate
import com.streamflow.app.ui.components.StreamFlowBrandHeader
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.theme.StreamFlowColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

private enum class DetailsTab(val label: String) {
    EPISODES("Episodes"),
    SOURCES("Sources"),
    INFO("Info"),
}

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
    onResolveStreams: (content: StreamContent, season: Int, episode: Int) -> Flow<SourceResolutionUpdate> =
        { _, _, _ -> flowOf(SourceResolutionUpdate()) },
    onLaunchEmbed: (provider: EmbedProvider, season: Int, episode: Int) -> Unit = { _, _, _ -> },
    onLoadDetails: suspend (StreamContent) -> TmdbContentDetails? = { null },
    onLoadSeasonEpisodes: suspend (tmdbId: Int, seasonNumber: Int) -> List<TmdbEpisodeDetails> = { _, _ -> emptyList() },
    onOpenSources: (() -> Unit)? = null,
) {
    val primaryFocusRequester = remember { FocusRequester() }
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV

    LaunchedEffect(content.id) {
        runCatching { primaryFocusRequester.requestFocus() }
    }
    BackHandler(onBack = onBack)

    var richDetails by remember(content.id) { mutableStateOf<TmdbContentDetails?>(null) }
    var episodes by remember(content.id) { mutableStateOf<List<TmdbEpisodeDetails>>(emptyList()) }
    var streamUpdate by remember(content.id) { mutableStateOf(SourceResolutionUpdate()) }
    var selectedStreamFilter by remember(content.id) { mutableStateOf("All") }
    var resolveNonce by remember(content.id) { mutableIntStateOf(0) }

    LaunchedEffect(content.id) {
        richDetails = try {
            onLoadDetails(content)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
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
    val availableTabs = remember(isSeriesLike) {
        if (isSeriesLike) {
            listOf(DetailsTab.EPISODES, DetailsTab.SOURCES, DetailsTab.INFO)
        } else {
            listOf(DetailsTab.SOURCES, DetailsTab.INFO)
        }
    }
    var activeTab by remember(content.id, isSeriesLike) {
        mutableStateOf(if (isSeriesLike) DetailsTab.EPISODES else DetailsTab.SOURCES)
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

    LaunchedEffect(effectiveTmdbId, selectedSeason, isSeriesLike) {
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
            onResolveStreams(effectiveContent, selectedSeason, selectedEpisode).collect { update ->
                streamUpdate = update
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            streamUpdate = SourceResolutionUpdate(isSearching = false)
        }
    }

    val topCandidate = streamUpdate.candidates.firstOrNull()
    val primaryPlayAction: () -> Unit = {
        when {
            topCandidate != null -> onPlayCandidate(topCandidate)
            hasDirectStream -> onPlay()
            embedProviders.isNotEmpty() -> onLaunchEmbed(embedProviders.first(), selectedSeason, selectedEpisode)
            else -> onPlay()
        }
    }
    val primaryPlayLabel = when {
        isSeriesLike && topCandidate?.qualityLabel != null -> "Play S${selectedSeason}E${selectedEpisode} • ${topCandidate.qualityLabel}"
        isSeriesLike -> "Play S${selectedSeason}E${selectedEpisode}"
        topCandidate?.qualityLabel != null -> "Play • ${topCandidate.qualityLabel}"
        else -> "Play"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StreamFlowColors.Background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTv) 28.dp else 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Slim top bar with Back button + StreamFlow brand mark
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UniversalIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
            )
            StreamFlowBrandHeader(iconSize = 24.dp, fontSize = 15.sp)
        }

        // Clean Hero Backdrop
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isTv) 250.dp else 210.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(StreamFlowColors.Surface),
        ) {
            if (!heroImageUrl.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(heroImageUrl)
                        .size(780, 440)
                        .build(),
                    contentDescription = effectiveContent.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    error = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Movie,
                                contentDescription = null,
                                tint = StreamFlowColors.Muted,
                                modifier = Modifier.size(52.dp),
                            )
                        }
                    },
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Movie,
                        contentDescription = null,
                        tint = StreamFlowColors.Muted,
                        modifier = Modifier.size(52.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0x88000000), Color(0xE8000000)),
                        ),
                    ),
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .widthIn(max = 760.dp)
                    .padding(if (isTv) 22.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = effectiveContent.title,
                    color = Color.White,
                    fontSize = if (isTv) 28.sp else 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        effectiveContent.rating?.let { "★ %.1f".format(it) },
                        effectiveContent.releaseYear?.toString(),
                        effectiveContent.runtimeMinutes?.let { formatRuntime(it) },
                        effectiveContent.genres.take(2).takeIf { it.isNotEmpty() }?.joinToString(" / "),
                    ).joinToString("  •  "),
                    color = StreamFlowColors.Primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Single clean primary action bar
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item {
                UniversalActionButton(
                    label = primaryPlayLabel,
                    icon = Icons.Filled.PlayArrow,
                    isPrimary = true,
                    onClick = primaryPlayAction,
                    modifier = Modifier.focusRequester(primaryFocusRequester),
                )
            }
            item {
                UniversalActionButton(
                    label = if (isInWatchlist) "Saved" else "Watchlist",
                    icon = if (isInWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    isHighlighted = isInWatchlist,
                    onClick = onToggleWatchlist,
                )
            }
            if (effectiveContent.tmdbId != null) {
                item {
                    UniversalActionButton(
                        label = "Trailer",
                        icon = Icons.Filled.SmartDisplay,
                        onClick = onWatchTrailer,
                    )
                }
            }
        }

        // Clean segmented tab switcher (Episodes | Sources | Info)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            availableTabs.forEach { tab ->
                val countSuffix = if (tab == DetailsTab.SOURCES && streamUpdate.candidates.isNotEmpty()) {
                    " (${streamUpdate.candidates.size})"
                } else {
                    ""
                }
                UniversalActionButton(
                    label = "${tab.label}$countSuffix",
                    isHighlighted = activeTab == tab,
                    onClick = { activeTab = tab },
                )
            }
        }

        // Tab content
        when (activeTab) {
            DetailsTab.EPISODES -> {
                EpisodesSection(
                    seasons = richDetails?.seasons.orEmpty(),
                    episodes = episodes,
                    selectedSeason = selectedSeason,
                    selectedEpisode = selectedEpisode,
                    onSelectSeason = { seasonNum ->
                        selectedSeason = seasonNum
                        selectedEpisode = 1
                    },
                    onSelectEpisodeAndOpenSources = { epNum ->
                        selectedEpisode = epNum
                        activeTab = DetailsTab.SOURCES
                    },
                    onStepSeason = { delta ->
                        val next = (selectedSeason + delta).coerceAtLeast(1)
                        if (next != selectedSeason) {
                            selectedSeason = next
                            selectedEpisode = 1
                        }
                    },
                    onStepEpisode = { delta ->
                        selectedEpisode = (selectedEpisode + delta).coerceAtLeast(1)
                    },
                    onBrowseSources = { activeTab = DetailsTab.SOURCES },
                )
            }

            DetailsTab.SOURCES -> {
                SourcesSection(
                    streamUpdate = streamUpdate,
                    selectedFilter = selectedStreamFilter,
                    embedProviders = embedProviders,
                    savedWebsites = savedWebsites,
                    hasDirectStream = hasDirectStream,
                    isSeriesLike = isSeriesLike,
                    selectedSeason = selectedSeason,
                    selectedEpisode = selectedEpisode,
                    onSelectFilter = { selectedStreamFilter = it },
                    onRefreshStreams = { resolveNonce++ },
                    onOpenSourcesHub = onOpenSources,
                    onPlayCandidate = onPlayCandidate,
                    onLaunchEmbed = { provider ->
                        onLaunchEmbed(provider, selectedSeason, selectedEpisode)
                    },
                    onOpenWebsite = onOpenWebsite,
                )
            }

            DetailsTab.INFO -> {
                InfoSection(
                    content = effectiveContent,
                    richDetails = richDetails,
                    isSeriesLike = isSeriesLike,
                )
            }
        }
    }
}

@Composable
private fun EpisodesSection(
    seasons: List<com.streamflow.app.integrations.providers.TmdbSeasonSummary>,
    episodes: List<TmdbEpisodeDetails>,
    selectedSeason: Int,
    selectedEpisode: Int,
    onSelectSeason: (Int) -> Unit,
    onSelectEpisodeAndOpenSources: (Int) -> Unit,
    onStepSeason: (Int) -> Unit,
    onStepEpisode: (Int) -> Unit,
    onBrowseSources: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                UniversalActionButton(label = "Choose Source", isPrimary = true, onClick = onBrowseSources)
            }
        }

        if (episodes.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                episodes.forEach { ep ->
                    EpisodeRowCard(
                        episode = ep,
                        isSelected = ep.episodeNumber == selectedEpisode,
                        onClick = { onSelectEpisodeAndOpenSources(ep.episodeNumber) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeRowCard(
    episode: TmdbEpisodeDetails,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val borderColor = when {
        isFocused -> StreamFlowColors.FocusBorder
        isSelected -> StreamFlowColors.Primary
        else -> StreamFlowColors.CardBorder
    }
    val bgColor = if (isFocused) StreamFlowColors.SurfaceVariant else StreamFlowColors.Surface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(if (isFocused || isSelected) 2.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (isSelected) StreamFlowColors.Primary.copy(alpha = 0.2f) else StreamFlowColors.Background,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "${episode.episodeNumber}",
                color = if (isSelected) StreamFlowColors.Primary else StreamFlowColors.OnBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = episode.name,
                color = StreamFlowColors.OnBackground,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                episode.airDate,
                episode.runtimeMinutes?.let { "${it}m" },
            ).joinToString(" • ")
            if (meta.isNotEmpty()) {
                Text(text = meta, color = StreamFlowColors.Primary, fontSize = 11.sp)
            }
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
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = "Play episode",
            tint = if (isFocused || isSelected) StreamFlowColors.Primary else StreamFlowColors.Muted,
            modifier = Modifier.size(22.dp),
        )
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (isSeriesLike) {
                            "Direct Streams • S${selectedSeason}E${selectedEpisode}"
                        } else {
                            "Direct Streams"
                        },
                        color = StreamFlowColors.OnBackground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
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
                    color = StreamFlowColors.OnBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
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
                    color = StreamFlowColors.Muted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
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
    Column(
        modifier = Modifier.widthIn(max = 820.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!content.description.isNullOrBlank()) {
            Text(
                text = content.description,
                color = StreamFlowColors.OnSurface,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )
        }
        val metaLines = buildList {
            if (content.genres.isNotEmpty()) add("Genres: ${content.genres.joinToString(", ")}")
            richDetails?.directorsOrCreators?.takeIf { it.isNotEmpty() }?.let {
                add((if (isSeriesLike) "Creators: " else "Director: ") + it.joinToString(", "))
            }
            richDetails?.cast?.take(8)?.takeIf { it.isNotEmpty() }?.let { cast ->
                add("Cast: " + cast.joinToString(", ") { it.name })
            }
        }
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
    val borderColor = if (isFocused) StreamFlowColors.FocusBorder else StreamFlowColors.CardBorder
    val bgColor = if (isFocused) StreamFlowColors.SurfaceVariant else StreamFlowColors.Surface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(if (isFocused) 2.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = candidate.title,
                color = StreamFlowColors.OnBackground,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = listOfNotNull(
                candidate.sourceName,
                candidate.language,
                candidate.size,
                candidate.subtitle?.takeIf { it.isNotBlank() },
            ).joinToString(" • ")
            if (detail.isNotEmpty()) {
                Text(
                    text = detail,
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            candidate.qualityLabel?.takeIf { it.isNotBlank() }?.let {
                SourceBadge(label = it, highlight = true)
            }
            candidate.formatLabel?.takeIf { it.isNotBlank() }?.let {
                SourceBadge(label = it, highlight = false)
            }
            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "Play stream",
                tint = if (isFocused) StreamFlowColors.Primary else StreamFlowColors.Muted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SourceBadge(
    label: String,
    highlight: Boolean,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (highlight) StreamFlowColors.Primary.copy(alpha = 0.22f) else StreamFlowColors.Background)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            color = if (highlight) StreamFlowColors.Primary else StreamFlowColors.Muted,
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
