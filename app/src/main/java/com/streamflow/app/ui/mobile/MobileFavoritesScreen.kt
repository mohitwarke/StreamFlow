package com.streamflow.app.ui.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType

@Composable
fun MobileFavoritesScreen(
    favorites: List<WebsiteItem>,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onToggleFavorite: (WebsiteItem) -> Unit,
    onEditWebsite: (WebsiteItem) -> Unit,
    onDeleteWebsite: (WebsiteItem) -> Unit,
    onBrowseWebsites: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val columns = if (LocalConfiguration.current.screenWidthDp >= 600) 3 else 2
    val rows = androidx.compose.runtime.remember(favorites, columns) { favorites.chunked(columns) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "mobile-fav-header") {
            Text(
                text = "Favorites",
                style = StreamFlowType.screenTitleMobile,
            )
        }

        if (rows.isEmpty()) {
            item(key = "mobile-fav-empty") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "No favorite websites yet. Tap the star icon on any site to pin it here.",
                        color = StreamFlowColors.Muted,
                        style = StreamFlowType.meta,
                    )
                    MobilePillButton(
                        label = "Browse Websites",
                        primary = true,
                        onClick = onBrowseWebsites,
                    )
                }
            }
        } else {
            items(rows.indices.toList(), key = { "fav-row-$it" }) { rowIndex ->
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
