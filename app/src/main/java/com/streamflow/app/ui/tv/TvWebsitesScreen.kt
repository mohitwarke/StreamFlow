package com.streamflow.app.ui.tv

import android.view.KeyEvent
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.ui.components.TvAddWebsiteCard
import com.streamflow.app.ui.components.TvWebsiteCard
import com.streamflow.app.ui.discover.stepCarouselFocus
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import kotlinx.coroutines.delay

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
    val filterRequesters = remember { List(WebsiteCategory.entries.size + 1) { FocusRequester() } }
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

    val favoritesGroup = remember(websites) {
        websites.filter { it.isFavorite }
    }
    val recentlyUsedGroup = remember(websites) {
        websites
            .filter { (it.lastVisitedAt ?: 0L) > 0L }
            .sortedByDescending { it.lastVisitedAt ?: 0L }
            .take(6)
    }
    val filteredWebsites = remember(websites, selectedCategory) {
        if (selectedCategory == null) {
            websites
        } else {
            websites.filter { it.category == selectedCategory }
        }
    }

    val streamingGroup = remember(websites) {
        websites.filter { it.category != WebsiteCategory.OFFICIAL }
    }
    val officialGroup = remember(websites) {
        websites.filter { it.category == WebsiteCategory.OFFICIAL }
    }
    val streamingRows = remember(streamingGroup) { streamingGroup.chunked(3) }
    val officialRows = remember(officialGroup) { officialGroup.chunked(3) }
    val rows = remember(filteredWebsites) { filteredWebsites.chunked(3) }

    @Composable
    fun WebsiteGridRow(
        rowKeyPrefix: String,
        rowItems: List<WebsiteItem>,
        showAddCardAtEnd: Boolean = false,
    ) {
        val addCardRequester = remember(rowKeyPrefix) { FocusRequester() }
        val totalCount = rowItems.size + if (showAddCardAtEnd) 1 else 0
        fun reqFor(col: Int): FocusRequester =
            if (col < rowItems.size) {
                cardFocusRequesters.getOrPut("$rowKeyPrefix-${rowItems[col].id}") { FocusRequester() }
            } else {
                addCardRequester
            }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            rowItems.forEachIndexed { colIdx, website ->
                val cardKey = "$rowKeyPrefix-${website.id}"
                TvWebsiteCard(
                    website = website,
                    modifier = Modifier
                        .focusRequester(reqFor(colIdx))
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    if (colIdx > 0) {
                                        runCatching { reqFor(colIdx - 1).requestFocus() }
                                        true
                                    } else {
                                        // Only leftmost card opens the sidebar
                                        false
                                    }
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    if (colIdx < totalCount - 1) {
                                        runCatching { reqFor(colIdx + 1).requestFocus() }
                                    }
                                    true
                                }
                                else -> false
                            }
                        },
                    onClick = {
                        lastOpenedWebsiteId = cardKey
                        onOpenWebsite(website)
                    },
                    onLongClick = {
                        lastOpenedWebsiteId = cardKey
                        onShowWebsiteOptions(website)
                    },
                )
            }
            if (showAddCardAtEnd) {
                TvAddWebsiteCard(
                    onClick = onAddWebsiteClick,
                    modifier = Modifier
                        .focusRequester(addCardRequester)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    if (rowItems.isNotEmpty()) {
                                        runCatching { reqFor(rowItems.lastIndex).requestFocus() }
                                        true
                                    } else {
                                        false
                                    }
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> true
                                else -> false
                            }
                        },
                )
            }
        }
    }

    @Composable
    fun WebsiteHorizontalShelf(
        shelfKey: String,
        title: String,
        items: List<WebsiteItem>,
    ) {
        val listState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = title,
                style = StreamFlowType.sectionTitle,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRestorer(),
            ) {
                itemsIndexed(
                    items = items,
                    key = { _, it -> "$shelfKey-${it.id}" },
                ) { idx, website ->
                    val cardKey = "$shelfKey-${website.id}"
                    TvWebsiteCard(
                        website = website,
                        modifier = Modifier
                            .focusRequester(cardFocusRequesters.getOrPut(cardKey) { FocusRequester() })
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                                        if (idx > 0) {
                                            stepCarouselFocus(scope, listState, idx - 1) { target ->
                                                cardFocusRequesters.getOrPut("$shelfKey-${items[target].id}") { FocusRequester() }
                                            }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        if (idx < items.lastIndex) {
                                            stepCarouselFocus(scope, listState, idx + 1) { target ->
                                                cardFocusRequesters.getOrPut("$shelfKey-${items[target].id}") { FocusRequester() }
                                            }
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            },
                        onClick = {
                            lastOpenedWebsiteId = cardKey
                            onOpenWebsite(website)
                        },
                        onLongClick = {
                            lastOpenedWebsiteId = cardKey
                            onShowWebsiteOptions(website)
                        },
                    )
                }
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "websites-header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvChipButton(
                    label = "All",
                    selected = selectedCategory == null,
                    onClick = { selectedCategoryName = null },
                    modifier = Modifier
                        .focusRequester(filterRequesters[0])
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> false
                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    runCatching { filterRequesters[1].requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        },
                )
                WebsiteCategory.entries.forEachIndexed { idx, category ->
                    val fIdx = idx + 1
                    TvChipButton(
                        label = category.label,
                        selected = selectedCategory == category,
                        onClick = { selectedCategoryName = category.name },
                        modifier = Modifier
                            .focusRequester(filterRequesters[fIdx])
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                                        runCatching { filterRequesters[fIdx - 1].requestFocus() }
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        if (fIdx < filterRequesters.lastIndex) {
                                            runCatching { filterRequesters[fIdx + 1].requestFocus() }
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            },
                    )
                }
            }
        }

        if (selectedCategory == null) {
            if (favoritesGroup.isNotEmpty()) {
                item(key = "section-favorites") {
                    WebsiteHorizontalShelf(
                        shelfKey = "fav",
                        title = "Favorites (${favoritesGroup.size})",
                        items = favoritesGroup,
                    )
                }
            }
            if (recentlyUsedGroup.isNotEmpty()) {
                item(key = "section-recent") {
                    WebsiteHorizontalShelf(
                        shelfKey = "recent",
                        title = "Recently Used",
                        items = recentlyUsedGroup,
                    )
                }
            }
            if (streamingRows.isNotEmpty()) {
                item(key = "section-streaming-header") {
                    Text(
                        text = "Streaming Sites (${streamingGroup.size})",
                        style = StreamFlowType.sectionTitle,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
                itemsIndexed(streamingRows, key = { idx, _ -> "stream-row-$idx" }) { rowIndex, rowItems ->
                    WebsiteGridRow(
                        rowKeyPrefix = "stream-$rowIndex",
                        rowItems = rowItems,
                        showAddCardAtEnd = rowIndex == streamingRows.lastIndex && rowItems.size < 3,
                    )
                }
                if (streamingRows.last().size == 3) {
                    item(key = "websites-add-row") {
                        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            TvAddWebsiteCard(onClick = onAddWebsiteClick)
                        }
                    }
                }
            }
            if (officialRows.isNotEmpty()) {
                item(key = "section-official-header") {
                    Text(
                        text = "Official Platforms (${officialGroup.size})",
                        style = StreamFlowType.sectionTitle,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
                itemsIndexed(officialRows, key = { idx, _ -> "official-row-$idx" }) { rowIndex, rowItems ->
                    WebsiteGridRow(
                        rowKeyPrefix = "official-$rowIndex",
                        rowItems = rowItems,
                    )
                }
            }
            if (streamingRows.isEmpty() && officialRows.isEmpty()) {
                item(key = "websites-empty-all") {
                    Row(modifier = Modifier.padding(horizontal = 8.dp)) {
                        TvAddWebsiteCard(onClick = onAddWebsiteClick)
                    }
                }
            }
        } else if (rows.isEmpty()) {
            item(key = "websites-empty") {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = "No websites in this category yet.",
                        color = StreamFlowColors.Muted,
                        fontSize = 16.sp,
                    )
                    TvAddWebsiteCard(onClick = onAddWebsiteClick)
                }
            }
        } else {
            itemsIndexed(rows, key = { idx, _ -> "row-$idx" }) { rowIndex, rowItems ->
                WebsiteGridRow(
                    rowKeyPrefix = "cat-$rowIndex",
                    rowItems = rowItems,
                )
            }
        }
    }
}
