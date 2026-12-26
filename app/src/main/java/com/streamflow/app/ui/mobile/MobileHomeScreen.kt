package com.streamflow.app.ui.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.feature.home.StreamFlowUiState
import com.streamflow.app.ui.theme.StreamFlowColors

@Composable
fun MobileHomeScreen(
    uiState: StreamFlowUiState,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onToggleFavorite: (WebsiteItem) -> Unit,
    onEditWebsite: (WebsiteItem) -> Unit,
    onDeleteWebsite: (WebsiteItem) -> Unit,
    onResumeContinueWatching: (PlaybackProgress) -> Unit,
    onRemoveContinueWatching: (PlaybackProgress) -> Unit,
    onAddWebsiteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val columns = if (screenWidthDp >= 600) 3 else 2

    val continueWatching = uiState.continueWatching
    val recentlyVisited = uiState.recentlyVisited
    val favorites = uiState.favorites
    val streamingRows = androidx.compose.runtime.remember(uiState.streamingWebsites, columns) {
        uiState.streamingWebsites.chunked(columns)
    }
    val officialRows = androidx.compose.runtime.remember(uiState.officialWebsites, columns) {
        uiState.officialWebsites.chunked(columns)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "mobile-home-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "StreamFlow",
                        color = StreamFlowColors.Primary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Your streaming websites in one place",
                        color = StreamFlowColors.Muted,
                        fontSize = 13.sp,
                    )
                }
                FilledTonalButton(onClick = onAddWebsiteClick) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add")
                }
            }
        }

        if (continueWatching.isNotEmpty()) {
            item(key = "mobile-continue-watching") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Continue Watching",
                        color = StreamFlowColors.OnBackground,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(continueWatching, key = { "cw-${it.mediaKey}" }) { progressItem ->
                            MobileContinueWatchingCard(
                                item = progressItem,
                                onResume = { onResumeContinueWatching(progressItem) },
                                onRemove = { onRemoveContinueWatching(progressItem) },
                                modifier = Modifier.width(210.dp),
                            )
                        }
                    }
                }
            }
        }

        if (recentlyVisited.isNotEmpty()) {
            item(key = "mobile-recent") {
                MobileHorizontalCarousel(
                    title = "Recently Visited",
                    websites = recentlyVisited,
                    onOpenWebsite = onOpenWebsite,
                    onToggleFavorite = onToggleFavorite,
                    onEditWebsite = onEditWebsite,
                    onDeleteWebsite = onDeleteWebsite,
                )
            }
        }

        if (favorites.isNotEmpty()) {
            item(key = "mobile-favorites") {
                MobileHorizontalCarousel(
                    title = "Favorites",
                    websites = favorites,
                    onOpenWebsite = onOpenWebsite,
                    onToggleFavorite = onToggleFavorite,
                    onEditWebsite = onEditWebsite,
                    onDeleteWebsite = onDeleteWebsite,
                )
            }
        }

        item(key = "mobile-streaming-title") {
            Text(
                text = "Streaming Sites",
                color = StreamFlowColors.OnBackground,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (streamingRows.isEmpty()) {
            item(key = "mobile-streaming-empty") {
                Text(
                    text = "No streaming websites saved yet. Tap Add to register a URL.",
                    color = StreamFlowColors.Muted,
                    fontSize = 14.sp,
                )
            }
        } else {
            items(streamingRows.indices.toList(), key = { "stream-row-$it" }) { rowIndex ->
                val rowItems = streamingRows[rowIndex]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowItems.forEach { website ->
                        MobileWebsiteCard(
                            website = website,
                            onOpen = { onOpenWebsite(website) },
                            onToggleFavorite = { onToggleFavorite(website) },
                            onEdit = { onEditWebsite(website) },
                            onDelete = { onDeleteWebsite(website) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        if (officialRows.isNotEmpty()) {
            item(key = "mobile-official-title") {
                Text(
                    text = "Official Platforms",
                    color = StreamFlowColors.OnBackground,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            items(officialRows.indices.toList(), key = { "official-row-$it" }) { rowIndex ->
                val rowItems = officialRows[rowIndex]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowItems.forEach { website ->
                        MobileWebsiteCard(
                            website = website,
                            onOpen = { onOpenWebsite(website) },
                            onToggleFavorite = { onToggleFavorite(website) },
                            onEdit = { onEditWebsite(website) },
                            onDelete = { onDeleteWebsite(website) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileHorizontalCarousel(
    title: String,
    websites: List<WebsiteItem>,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onToggleFavorite: (WebsiteItem) -> Unit,
    onEditWebsite: (WebsiteItem) -> Unit,
    onDeleteWebsite: (WebsiteItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            color = StreamFlowColors.OnBackground,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(websites, key = { "$title-${it.id}" }) { website ->
                MobileWebsiteCard(
                    website = website,
                    onOpen = { onOpenWebsite(website) },
                    onToggleFavorite = { onToggleFavorite(website) },
                    onEdit = { onEditWebsite(website) },
                    onDelete = { onDeleteWebsite(website) },
                    modifier = Modifier.width(190.dp),
                )
            }
        }
    }
}
