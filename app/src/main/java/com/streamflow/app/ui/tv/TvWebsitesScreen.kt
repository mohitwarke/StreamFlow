package com.streamflow.app.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.ui.components.TvAddWebsiteCard
import com.streamflow.app.ui.components.TvWebsiteCard
import com.streamflow.app.ui.theme.StreamFlowColors

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvWebsitesScreen(
    websites: List<WebsiteItem>,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onShowWebsiteOptions: (WebsiteItem) -> Unit,
    onAddWebsiteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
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
                        color = StreamFlowColors.OnBackground,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${filteredWebsites.size} website(s) available",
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

        if (rows.isEmpty()) {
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
                            onClick = { onOpenWebsite(website) },
                            onLongClick = { onShowWebsiteOptions(website) },
                        )
                    }
                    if (rowIndex == rows.lastIndex && rowItems.size < 3) {
                        TvAddWebsiteCard(onClick = onAddWebsiteClick)
                    }
                }
            }

            if (rows.last().size == 3) {
                item(key = "websites-add-row") {
                    TvAddWebsiteCard(onClick = onAddWebsiteClick)
                }
            }
        }
    }
}
