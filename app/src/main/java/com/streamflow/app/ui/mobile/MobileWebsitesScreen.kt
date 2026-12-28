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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.ui.theme.StreamFlowColors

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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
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
                    color = StreamFlowColors.OnBackground,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                )
                FilledTonalButton(onClick = onAddWebsiteClick) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add")
                }
            }
        }

        item(key = "mobile-websites-search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search websites or domains", color = StreamFlowColors.Muted) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = StreamFlowColors.Muted) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedTextColor = StreamFlowColors.OnBackground,
                    unfocusedTextColor = StreamFlowColors.OnBackground,
                    focusedContainerColor = StreamFlowColors.Surface,
                    unfocusedContainerColor = StreamFlowColors.Surface,
                    focusedBorderColor = StreamFlowColors.FocusBorder.copy(alpha = 0.45f),
                    unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    cursorColor = StreamFlowColors.Primary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item(key = "mobile-websites-filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "all") {
                    FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategoryName = null },
                        label = { Text("All") },
                    )
                }
                items(WebsiteCategory.entries, key = { it.name }) { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategoryName = category.name },
                        label = { Text(category.label) },
                    )
                }
            }
        }

        if (selectedCategory == null && searchQuery.isBlank()) {
            if (streamingRows.isNotEmpty()) {
                item(key = "mobile-web-streaming-header") {
                    Text(
                        text = "Streaming Sites (${streamingGroup.size})",
                        color = StreamFlowColors.OnBackground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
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
                        color = StreamFlowColors.OnBackground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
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
