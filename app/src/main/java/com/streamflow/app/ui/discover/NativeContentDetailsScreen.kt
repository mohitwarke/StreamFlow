package com.streamflow.app.ui.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.embeds.EmbedProvider
import com.streamflow.app.integrations.embeds.EmbedProviderRegistry
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.theme.StreamFlowColors

@Composable
fun NativeContentDetailsScreen(
    content: StreamContent,
    isInWatchlist: Boolean,
    savedWebsites: List<WebsiteItem>,
    onPlay: () -> Unit,
    onWatchTrailer: () -> Unit,
    onLaunchEmbed: (provider: EmbedProvider, season: Int, episode: Int) -> Unit = { _, _, _ -> },
    onOpenWebsite: (WebsiteItem) -> Unit,
    onToggleWatchlist: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryFocusRequester = remember { FocusRequester() }
    LaunchedEffect(content.id) {
        runCatching { primaryFocusRequester.requestFocus() }
    }

    BackHandler(onBack = onBack)

    val heroImageUrl = content.backdropUrl ?: content.posterUrl
    val hasDirectStream = !content.streamUrl.isNullOrBlank()
    val embedProviders = remember(content.id, content.tmdbId, content.imdbId, content.contentType) {
        EmbedProviderRegistry.forContent(content)
    }
    var selectedSeason by remember(content.id) { mutableIntStateOf(1) }
    var selectedEpisode by remember(content.id) { mutableIntStateOf(1) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(StreamFlowColors.Background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            UniversalIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                onClick = onBack,
            )
            Text(
                text = content.sourceName,
                color = StreamFlowColors.Muted,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(StreamFlowColors.Surface),
            contentAlignment = Alignment.Center,
        ) {
            if (!heroImageUrl.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(heroImageUrl)
                        .size(780, 440)
                        .build(),
                    contentDescription = content.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    error = {
                        Icon(
                            imageVector = Icons.Filled.Movie,
                            contentDescription = null,
                            tint = StreamFlowColors.Muted,
                            modifier = Modifier.size(56.dp),
                        )
                    },
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    tint = StreamFlowColors.Muted,
                    modifier = Modifier.size(56.dp),
                )
            }
        }

        Column(
            modifier = Modifier.widthIn(max = 780.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = content.title,
                color = StreamFlowColors.OnBackground,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
            )

            Text(
                text = listOfNotNull(
                    content.rating?.let { "★ %.1f".format(it) },
                    content.contentType.label,
                    content.category,
                    content.releaseYear?.toString(),
                    if (hasDirectStream) "Native ExoPlayer" else "TMDB Catalog",
                ).joinToString("  •  "),
                color = StreamFlowColors.Primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )

            if (!content.description.isNullOrBlank()) {
                Text(
                    text = content.description,
                    color = StreamFlowColors.OnSurface,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                )
            }

            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (hasDirectStream) {
                    UniversalActionButton(
                        label = "Play Now",
                        icon = Icons.Filled.PlayArrow,
                        isPrimary = true,
                        onClick = onPlay,
                        modifier = Modifier.focusRequester(primaryFocusRequester),
                    )
                } else if (content.tmdbId != null) {
                    UniversalActionButton(
                        label = "Watch Trailer",
                        icon = Icons.Filled.SmartDisplay,
                        isPrimary = true,
                        onClick = onWatchTrailer,
                        modifier = Modifier.focusRequester(primaryFocusRequester),
                    )
                }
                UniversalActionButton(
                    label = if (isInWatchlist) "In Watchlist" else "Add to Watchlist",
                    icon = if (isInWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    isHighlighted = isInWatchlist,
                    onClick = onToggleWatchlist,
                    modifier = if (!hasDirectStream && content.tmdbId == null) {
                        Modifier.focusRequester(primaryFocusRequester)
                    } else {
                        Modifier
                    },
                )
            }

            if (!hasDirectStream && embedProviders.isNotEmpty()) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (content.contentType == ContentType.SERIES) {
                            "Play Episode via Embed Player (S$selectedSeason • E$selectedEpisode)"
                        } else {
                            "Play via Embed Player"
                        },
                        color = StreamFlowColors.Primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (content.contentType == ContentType.SERIES) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                UniversalActionButton(
                                    label = "S−",
                                    onClick = { if (selectedSeason > 1) selectedSeason-- },
                                )
                            }
                            item {
                                UniversalActionButton(
                                    label = "S$selectedSeason +",
                                    onClick = { selectedSeason++ },
                                )
                            }
                            item {
                                UniversalActionButton(
                                    label = "E−",
                                    onClick = { if (selectedEpisode > 1) selectedEpisode-- },
                                )
                            }
                            item {
                                UniversalActionButton(
                                    label = "E$selectedEpisode +",
                                    onClick = { selectedEpisode++ },
                                )
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(embedProviders, key = { it.id }) { provider ->
                            UniversalActionButton(
                                label = provider.name,
                                icon = Icons.Filled.PlayArrow,
                                isPrimary = provider == embedProviders.first(),
                                onClick = { onLaunchEmbed(provider, selectedSeason, selectedEpisode) },
                            )
                        }
                    }
                }
            }

            if (!hasDirectStream && savedWebsites.isNotEmpty()) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Open on Your Saved Websites",
                        color = StreamFlowColors.Muted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
}
