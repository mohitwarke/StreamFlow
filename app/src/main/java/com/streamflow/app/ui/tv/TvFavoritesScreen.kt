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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.ui.components.TvWebsiteCard
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvFavoritesScreen(
    favorites: List<WebsiteItem>,
    onOpenWebsite: (WebsiteItem) -> Unit,
    onShowWebsiteOptions: (WebsiteItem) -> Unit,
    onBrowseWebsites: () -> Unit,
    modifier: Modifier = Modifier,
    isOverlayCovered: Boolean = false,
) {
    val rows = remember(favorites) { favorites.chunked(3) }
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "favorites-header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Favorites",
                    style = StreamFlowType.screenTitle,
                )
                Text(
                    text = "Quick access to your pinned streaming websites",
                    color = StreamFlowColors.Muted,
                    style = StreamFlowType.meta,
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
    }
}
