package com.streamflow.app.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.ui.components.TvWebsiteCard
import com.streamflow.app.ui.theme.StreamFlowColors

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvFavoritesScreen(
    favorites: List<WebsiteItem>,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onShowWebsiteOptions: (WebsiteItem) -> Unit,
    onBrowseWebsites: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = androidx.compose.runtime.remember(favorites) { favorites.chunked(3) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "favorites-header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Favorites",
                    color = StreamFlowColors.OnBackground,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                )
                Text(
                    text = "Quick access to your pinned streaming websites",
                    color = StreamFlowColors.Muted,
                    fontSize = 15.sp,
                )
            }
        }

        if (rows.isEmpty()) {
            item(key = "favorites-empty") {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        text = "No favorite websites yet. Select any website to pin it here.",
                        color = StreamFlowColors.Muted,
                        fontSize = 16.sp,
                    )
                    TvActionButton(
                        label = "Browse Websites",
                        isPrimary = true,
                        onClick = onBrowseWebsites,
                    )
                }
            }
        } else {
            items(rows.indices.toList(), key = { "fav-row-$it" }) { rowIndex ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    rows[rowIndex].forEach { website ->
                        TvWebsiteCard(
                            website = website,
                            onClick = { onOpenWebsite(website) },
                            onLongClick = { onShowWebsiteOptions(website) },
                        )
                    }
                }
            }
        }
    }
}
