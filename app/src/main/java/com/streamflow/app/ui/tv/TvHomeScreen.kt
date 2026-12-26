package com.streamflow.app.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.feature.home.StreamFlowUiState
import com.streamflow.app.ui.components.TvAddWebsiteCard
import com.streamflow.app.ui.components.TvContinueWatchingCard
import com.streamflow.app.ui.components.TvWebsiteCard
import com.streamflow.app.ui.theme.StreamFlowColors

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvHomeScreen(
    uiState: StreamFlowUiState,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onShowWebsiteOptions: (WebsiteItem) -> Unit,
    onResumeContinueWatching: (PlaybackProgress) -> Unit,
    onRemoveContinueWatching: (PlaybackProgress) -> Unit,
    onAddWebsiteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstItemFocusRequester = remember { FocusRequester() }

    val continueWatching = uiState.continueWatching
    val recentlyVisited = uiState.recentlyVisited
    val favorites = uiState.favorites
    val streaming = uiState.streamingWebsites
    val official = uiState.officialWebsites

    val firstRowKey = when {
        continueWatching.isNotEmpty() -> "continue"
        recentlyVisited.isNotEmpty() -> "recent"
        favorites.isNotEmpty() -> "favorites"
        streaming.isNotEmpty() -> "streaming"
        official.isNotEmpty() -> "official"
        else -> "quick_add"
    }

    LaunchedEffect(firstRowKey) {
        runCatching { firstItemFocusRequester.requestFocus() }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        item(key = "home-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Welcome to StreamFlow",
                        color = StreamFlowColors.OnBackground,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Press OK to open instantly • Hold OK for options",
                        color = StreamFlowColors.Muted,
                        fontSize = 15.sp,
                    )
                }
                TvActionButton(
                    label = "+ Add Website",
                    isPrimary = true,
                    onClick = onAddWebsiteClick,
                )
            }
        }

        if (continueWatching.isNotEmpty()) {
            item(key = "carousel-continue-watching") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Continue Watching",
                        color = StreamFlowColors.OnBackground,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRestorer(),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        itemsIndexed(
                            items = continueWatching,
                            key = { _, item -> "cw-${item.mediaKey}" },
                        ) { index, progressItem ->
                            val cardModifier = if (index == 0 && firstRowKey == "continue") {
                                Modifier.focusRequester(firstItemFocusRequester)
                            } else {
                                Modifier
                            }
                            TvContinueWatchingCard(
                                item = progressItem,
                                onClick = { onResumeContinueWatching(progressItem) },
                                onLongClick = { onRemoveContinueWatching(progressItem) },
                                modifier = cardModifier,
                            )
                        }
                    }
                }
            }
        }

        if (recentlyVisited.isNotEmpty()) {
            item(key = "carousel-recent") {
                WebsiteCarouselSection(
                    title = "Recently Visited",
                    websites = recentlyVisited,
                    onOpenWebsite = onOpenWebsite,
                    onShowWebsiteOptions = onShowWebsiteOptions,
                    initialFocusRequester = if (firstRowKey == "recent") firstItemFocusRequester else null,
                )
            }
        }

        if (favorites.isNotEmpty()) {
            item(key = "carousel-favorites") {
                WebsiteCarouselSection(
                    title = "Favorites",
                    websites = favorites,
                    onOpenWebsite = onOpenWebsite,
                    onShowWebsiteOptions = onShowWebsiteOptions,
                    initialFocusRequester = if (firstRowKey == "favorites") firstItemFocusRequester else null,
                )
            }
        }

        if (streaming.isNotEmpty()) {
            item(key = "carousel-streaming") {
                WebsiteCarouselSection(
                    title = "Streaming Sites",
                    websites = streaming,
                    onOpenWebsite = onOpenWebsite,
                    onShowWebsiteOptions = onShowWebsiteOptions,
                    includeAddCard = true,
                    onAddWebsiteClick = onAddWebsiteClick,
                    initialFocusRequester = if (firstRowKey == "streaming") firstItemFocusRequester else null,
                )
            }
        }

        if (official.isNotEmpty()) {
            item(key = "carousel-official") {
                WebsiteCarouselSection(
                    title = "Official Platforms",
                    websites = official,
                    onOpenWebsite = onOpenWebsite,
                    onShowWebsiteOptions = onShowWebsiteOptions,
                    initialFocusRequester = if (firstRowKey == "official") firstItemFocusRequester else null,
                )
            }
        }

        if (streaming.isEmpty() && official.isEmpty()) {
            item(key = "carousel-quick-add") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Get Started",
                        color = StreamFlowColors.OnBackground,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TvAddWebsiteCard(
                        onClick = onAddWebsiteClick,
                        modifier = if (firstRowKey == "quick_add") {
                            Modifier.focusRequester(firstItemFocusRequester)
                        } else {
                            Modifier
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun WebsiteCarouselSection(
    title: String,
    websites: List<WebsiteItem>,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onShowWebsiteOptions: (WebsiteItem) -> Unit,
    includeAddCard: Boolean = false,
    onAddWebsiteClick: (() -> Unit)? = null,
    initialFocusRequester: FocusRequester? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            color = StreamFlowColors.OnBackground,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )

        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(
                items = websites,
                key = { _, item -> "$title-${item.id}" },
            ) { index, website ->
                val cardModifier = if (index == 0 && initialFocusRequester != null) {
                    Modifier.focusRequester(initialFocusRequester)
                } else {
                    Modifier
                }
                TvWebsiteCard(
                    website = website,
                    onClick = { onOpenWebsite(website) },
                    onLongClick = { onShowWebsiteOptions(website) },
                    modifier = cardModifier,
                )
            }

            if (includeAddCard && onAddWebsiteClick != null) {
                item(key = "$title-add-website") {
                    TvAddWebsiteCard(onClick = onAddWebsiteClick)
                }
            }
        }
    }
}
