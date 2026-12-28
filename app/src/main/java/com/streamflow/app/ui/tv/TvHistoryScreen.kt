package com.streamflow.app.ui.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.streamflow.app.data.model.HistoryEntry
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType

@Composable
fun TvHistoryScreen(
    history: List<HistoryEntry>,
    onSelectHistoryEntry: (HistoryEntry) -> Unit,
    onRequestClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
    isOverlayCovered: Boolean = false,
) {
    var lastOpenedEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    val rowFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var wasOverlayCovered by remember { mutableStateOf(false) }

    LaunchedEffect(isOverlayCovered) {
        if (isOverlayCovered) {
            wasOverlayCovered = true
        } else if (wasOverlayCovered) {
            wasOverlayCovered = false
            val target = lastOpenedEntryId?.let { rowFocusRequesters[it] } ?: return@LaunchedEffect
            repeat(5) {
                if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
                delay(40L)
            }
        }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "history-header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "History",
                        style = StreamFlowType.screenTitle,
                    )
                    Text(
                        text = "Recently opened websites on this device",
                        color = StreamFlowColors.Muted,
                        style = StreamFlowType.meta,
                    )
                }
                if (history.isNotEmpty()) {
                    TvActionButton(
                        label = "Clear History",
                        isPrimary = false,
                        isDanger = true,
                        onClick = onRequestClearHistory,
                    )
                }
            }
        }

        if (history.isEmpty()) {
            item(key = "history-empty") {
                Text(
                    text = "Your browsing history is empty.",
                    color = StreamFlowColors.Muted,
                    fontSize = 16.sp,
                )
            }
        } else {
            items(history, key = { it.id }) { entry ->
                TvHistoryRow(
                    entry = entry,
                    modifier = Modifier.focusRequester(
                        rowFocusRequesters.getOrPut(entry.id) { FocusRequester() },
                    ),
                    onClick = {
                        lastOpenedEntryId = entry.id
                        onSelectHistoryEntry(entry)
                    },
                )
            }
        }
    }
}

@Composable
private fun TvHistoryRow(
    entry: HistoryEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val containerColor by animateColorAsState(
        targetValue = if (isFocused) Color(0xFFF2F2F7) else Color.White.copy(alpha = 0.065f),
        animationSpec = tween(160),
        label = "historyRowContainer",
    )
    val titleColor by animateColorAsState(
        targetValue = if (isFocused) Color.Black else Color.White,
        animationSpec = tween(160),
        label = "historyRowTitle",
    )
    val secondaryColor by animateColorAsState(
        targetValue = if (isFocused) Color.Black.copy(alpha = 0.58f) else StreamFlowColors.Muted,
        animationSpec = tween(160),
        label = "historyRowSecondary",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 16.dp,
                focusedScale = 1.015f,
                ringWidth = 0.dp,
            )
            .clip(shape)
            .background(containerColor)
            .border(1.dp, Color.White.copy(alpha = if (isFocused) 0.5f else 0.07f), shape)
            .tvClickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = entry.title,
                color = titleColor,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.url,
                color = secondaryColor,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = formatRelativeTime(entry.visitedAt),
            color = secondaryColor,
            fontSize = 13.sp,
        )
    }
}

private fun formatRelativeTime(timestampMs: Long): String {
    val diffMinutes = ((System.currentTimeMillis() - timestampMs) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMinutes < 1L -> "Just now"
        diffMinutes < 60L -> "${diffMinutes}m ago"
        diffMinutes < 24 * 60L -> "${diffMinutes / 60}h ago"
        else -> "${diffMinutes / (24 * 60)}d ago"
    }
}
