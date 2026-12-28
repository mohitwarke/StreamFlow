package com.streamflow.app.ui.tv

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.streamflow.app.data.model.HistoryEntry
import com.streamflow.app.ui.theme.StreamFlowColors

@Composable
fun TvHistoryScreen(
    history: List<HistoryEntry>,
    onSelectHistoryEntry: (HistoryEntry) -> Unit,
    onRequestClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
                        color = StreamFlowColors.OnBackground,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                    )
                    Text(
                        text = "Recently opened websites on this device",
                        color = StreamFlowColors.Muted,
                        fontSize = 15.sp,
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
                Surface(
                    onClick = { onSelectHistoryEntry(entry) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(16.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = StreamFlowColors.Surface,
                        focusedContainerColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.10f),
                        contentColor = StreamFlowColors.OnSurface,
                        focusedContentColor = StreamFlowColors.OnBackground,
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(
                            border = BorderStroke(1.dp, StreamFlowColors.CardBorder),
                            shape = RoundedCornerShape(16.dp),
                        ),
                        focusedBorder = Border(
                            border = BorderStroke(2.5.dp, StreamFlowColors.FocusBorder),
                            shape = RoundedCornerShape(16.dp),
                        ),
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = entry.title,
                                color = StreamFlowColors.OnBackground,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = entry.url,
                                color = StreamFlowColors.Muted,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = formatRelativeTime(entry.visitedAt),
                            color = StreamFlowColors.Muted,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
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
