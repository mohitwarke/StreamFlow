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
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import kotlinx.coroutines.delay
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.ui.components.TvAddWebsiteCard
import com.streamflow.app.ui.components.TvWebsiteCard
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvWebsitesScreen(
    websites: List<WebsiteItem>,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onShowWebsiteOptions: (WebsiteItem) -> Unit,
    onAddWebsiteClick: () -> Unit,
    modifier: Modifier = Modifier,
    isOverlayCovered: Boolean = false,
) {
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var lastOpenedWebsiteId by rememberSaveable { mutableStateOf<String?>(null) }
    val cardFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var wasOverlayCovered by remember { mutableStateOf(false) }

    LaunchedEffect(isOverlayCovered) {
        if (isOverlayCovered) {
            wasOverlayCovered = true
        } else if (wasOverlayCovered) {
            wasOverlayCovered = false
            val target = lastOpenedWebsiteId?.let { cardFocusRequesters[it] } ?: return@LaunchedEffect
            repeat(5) {
                if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
                delay(40L)
            }
        }
    }
    val selectedCategory = selectedCategoryName?.let { name ->
        WebsiteCategory.entries.find { it.name == name }
    }

    val filteredWebsites = androidx.compose.runtime.remember(websites, selectedCategory) {
        if (selectedCategory == null) {
            websites
        } else {
            websites.filter { it.category == selectedCategory }
        }
    }

    val streamingGroup = androidx.compose.runtime.remember(websites) {
        websites.filter { it.category != WebsiteCategory.OFFICIAL }
    }
    val officialGroup = androidx.compose.runtime.remember(websites) {
        websites.filter { it.category == WebsiteCategory.OFFICIAL }
    }
    val streamingRows = androidx.compose.runtime.remember(streamingGroup) { streamingGroup.chunked(3) }
    val officialRows = androidx.compose.runtime.remember(officialGroup) { officialGroup.chunked(3) }
    val rows = androidx.compose.runtime.remember(filteredWebsites) { filteredWebsites.chunked(3) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "websites-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Websites",
                        style = StreamFlowType.screenTitle,
                    )
                    Text(
                        text = "${filteredWebsites.size} website(s) available",
                        color = StreamFlowColors.Muted,
                        style = StreamFlowType.meta,
                    )
                }
                TvActionButton(
                    label = "+ Add Website",
                    isPrimary = true,
                    onClick = onAddWebsiteClick,
                )
            }
        }

        item(key = "websites-filters") {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                item(key = "filter-all") {
                    TvChipButton(
                        label = "All",
                        selected = selectedCategory == null,
                        onClick = { selectedCategoryName = null },
                    )
                }
                items(WebsiteCategory.entries, key = { it.name }) { category ->
                    TvChipButton(
                        label = category.label,
                        selected = selectedCategory == category,
                        onClick = { selectedCategoryName = category.name },
                    )
                }
            }
        }

        if (selectedCategory == null) {
            if (streamingRows.isNotEmpty()) {
                item(key = "section-streaming-header") {
                    Text(
                        text = "Streaming Sites (${streamingGroup.size})",
                        style = StreamFlowType.sectionTitle,
                    )
                }
                items(streamingRows.indices.toList(), key = { "stream-row-$it" }) { rowIndex ->
                    val rowItems = streamingRows[rowIndex]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        rowItems.forEach { website ->
                            TvWebsiteCard(
                                website = website,
                                modifier = Modifier.focusRequester(
                                    cardFocusRequesters.getOrPut(website.id) { FocusRequester() },
                                ),
                                onClick = {
                                    lastOpenedWebsiteId = website.id
                                    onOpenWebsite(website)
                                },
                                onLongClick = {
                                    lastOpenedWebsiteId = website.id
                                    onShowWebsiteOptions(website)
                                },
                            )
                        }
                        if (rowIndex == streamingRows.lastIndex && rowItems.size < 3) {
                            TvAddWebsiteCard(onClick = onAddWebsiteClick)
                        }
                    }
                }
                if (streamingRows.last().size == 3) {
                    item(key = "websites-add-row") {
                        TvAddWebsiteCard(onClick = onAddWebsiteClick)
                    }
                }
            }
            if (officialRows.isNotEmpty()) {
                item(key = "section-official-header") {
                    Text(
                        text = "Official Platforms (${officialGroup.size})",
                        style = StreamFlowType.sectionTitle,
                    )
                }
                items(officialRows.indices.toList(), key = { "official-row-$it" }) { rowIndex ->
                    val rowItems = officialRows[rowIndex]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        rowItems.forEach { website ->
                            TvWebsiteCard(
                                website = website,
                                modifier = Modifier.focusRequester(
                                    cardFocusRequesters.getOrPut(website.id) { FocusRequester() },
                                ),
                                onClick = {
                                    lastOpenedWebsiteId = website.id
                                    onOpenWebsite(website)
                                },
                                onLongClick = {
                                    lastOpenedWebsiteId = website.id
                                    onShowWebsiteOptions(website)
                                },
                            )
                        }
                    }
                }
            }
            if (streamingRows.isEmpty() && officialRows.isEmpty()) {
                item(key = "websites-empty-all") {
                    TvAddWebsiteCard(onClick = onAddWebsiteClick)
                }
            }
        } else if (rows.isEmpty()) {
            item(key = "websites-empty") {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        text = "No websites in this category yet.",
                        color = StreamFlowColors.Muted,
                        fontSize = 16.sp,
                    )
                    TvAddWebsiteCard(onClick = onAddWebsiteClick)
                }
            }
        } else {
            items(rows.indices.toList(), key = { "row-$it" }) { rowIndex ->
                val rowItems = rows[rowIndex]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    rowItems.forEach { website ->
                        TvWebsiteCard(
                            website = website,
                            modifier = Modifier.focusRequester(
                                cardFocusRequesters.getOrPut(website.id) { FocusRequester() },
                            ),
                            onClick = {
                                lastOpenedWebsiteId = website.id
                                onOpenWebsite(website)
                            },
                            onLongClick = {
                                lastOpenedWebsiteId = website.id
                                onShowWebsiteOptions(website)
                            },
                        )
                    }
                    if (rowIndex == rows.lastIndex && rowItems.size < 3) {
                        TvAddWebsiteCard(onClick = onAddWebsiteClick)
                    }
                }
            }

            if (rows.last().size == 3) {
                item(key = "websites-add-row-filtered") {
                    TvAddWebsiteCard(onClick = onAddWebsiteClick)
                }
            }
        }
    }
}
