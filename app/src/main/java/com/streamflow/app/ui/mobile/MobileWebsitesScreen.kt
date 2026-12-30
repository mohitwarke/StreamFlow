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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType

@Composable
fun MobileWebsitesScreen(
    websites: List<WebsiteItem>,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onToggleFavorite: (WebsiteItem) -> Unit,
    onEditWebsite: (WebsiteItem) -> Unit,
    onDeleteWebsite: (WebsiteItem) -> Unit,
    onAddWebsiteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedCategory = selectedCategoryName?.let { name ->
        WebsiteCategory.entries.find { it.name == name }
    }

    val filtered = androidx.compose.runtime.remember(websites, selectedCategory, searchQuery) {
        websites.filter { site ->
            val matchesCategory = selectedCategory == null || site.category == selectedCategory
            val query = searchQuery.trim()
            val matchesQuery = query.isEmpty() ||
                site.name.contains(query, ignoreCase = true) ||
                site.displayHost.contains(query, ignoreCase = true)
            matchesCategory && matchesQuery
        }
    }

    val columns = if (LocalConfiguration.current.screenWidthDp >= 600) 3 else 2
    val favoritesGroup = androidx.compose.runtime.remember(websites) {
        websites.filter { it.isFavorite }
    }
    val recentlyUsedGroup = androidx.compose.runtime.remember(websites) {
        websites
            .filter { (it.lastVisitedAt ?: 0L) > 0L }
            .sortedByDescending { it.lastVisitedAt ?: 0L }
            .take(6)
    }
    val streamingGroup = androidx.compose.runtime.remember(filtered) {
        filtered.filter { it.category != WebsiteCategory.OFFICIAL }
    }
    val officialGroup = androidx.compose.runtime.remember(filtered) {
        filtered.filter { it.category == WebsiteCategory.OFFICIAL }
    }
    val streamingRows = androidx.compose.runtime.remember(streamingGroup, columns) { streamingGroup.chunked(columns) }
    val officialRows = androidx.compose.runtime.remember(officialGroup, columns) { officialGroup.chunked(columns) }
    val rows = androidx.compose.runtime.remember(filtered, columns) { filtered.chunked(columns) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "mobile-websites-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Websites",
                    style = StreamFlowType.screenTitleMobile,
                )
                MobilePillButton(
                    label = "Add",
                    icon = Icons.Filled.Add,
                    onClick = onAddWebsiteClick,
                )
            }
        }

        item(key = "mobile-websites-search") {
            MobileSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Search websites or domains",
            )
        }

        item(key = "mobile-websites-filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "all") {
                    MobileFilterPill(
                        label = "All",
                        selected = selectedCategory == null,
                        onClick = { selectedCategoryName = null },
                    )
                }
                items(WebsiteCategory.entries, key = { it.name }) { category ->
                    MobileFilterPill(
                        label = category.label,
                        selected = selectedCategory == category,
                        onClick = { selectedCategoryName = category.name },
                    )
                }
            }
        }

        if (selectedCategory == null && searchQuery.isBlank()) {
            if (favoritesGroup.isNotEmpty()) {
                item(key = "mobile-web-favorites-header") {
                    Text(
                        text = "Favorites (${favoritesGroup.size})",
                        style = StreamFlowType.sectionTitleMobile,
                    )
                }
                item(key = "mobile-web-favorites-shelf") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(end = 4.dp),
                    ) {
                        items(favoritesGroup, key = { "fav-${it.id}" }) { website ->
                            MobileWebsiteCard(
                                website = website,
                                onOpen = { onOpenWebsite(website) },
                                onToggleFavorite = { onToggleFavorite(website) },
                                onEdit = { onEditWebsite(website) },
                                onDelete = { onDeleteWebsite(website) },
                                modifier = Modifier.width(196.dp),
                            )
                        }
                    }
                }
            }
            if (recentlyUsedGroup.isNotEmpty()) {
                item(key = "mobile-web-recent-header") {
                    Text(
                        text = "Recently Used",
                        style = StreamFlowType.sectionTitleMobile,
                    )
                }
                item(key = "mobile-web-recent-shelf") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(end = 4.dp),
                    ) {
                        items(recentlyUsedGroup, key = { "recent-${it.id}" }) { website ->
                            MobileWebsiteCard(
                                website = website,
                                onOpen = { onOpenWebsite(website) },
                                onToggleFavorite = { onToggleFavorite(website) },
                                onEdit = { onEditWebsite(website) },
                                onDelete = { onDeleteWebsite(website) },
                                modifier = Modifier.width(196.dp),
                            )
                        }
                    }
                }
            }
            if (streamingRows.isNotEmpty()) {
                item(key = "mobile-web-streaming-header") {
                    Text(
                        text = "Streaming Sites (${streamingGroup.size})",
                        style = StreamFlowType.sectionTitleMobile,
                    )
                }
                items(streamingRows.indices.toList(), key = { "web-stream-row-$it" }) { rowIndex ->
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
                item(key = "mobile-web-official-header") {
                    Text(
                        text = "Official Platforms (${officialGroup.size})",
                        style = StreamFlowType.sectionTitleMobile,
                    )
                }
                items(officialRows.indices.toList(), key = { "web-official-row-$it" }) { rowIndex ->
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
        } else if (rows.isEmpty()) {
            item(key = "mobile-websites-empty") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "No matching websites found.",
                        color = StreamFlowColors.Muted,
                        fontSize = 14.sp,
                    )
                }
            }
        } else {
            items(rows.indices.toList(), key = { "web-row-$it" }) { rowIndex ->
                val rowItems = rows[rowIndex]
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
