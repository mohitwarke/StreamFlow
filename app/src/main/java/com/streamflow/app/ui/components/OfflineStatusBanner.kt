package com.streamflow.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamflow.app.ui.theme.StreamFlowColors
import kotlin.random.Random

private val SARCASTIC_OFFLINE_LINES = listOf(
    "Unless you're planning to stream your own imagination, plug that Wi-Fi back in. I'll refresh automatically when it wakes up.",
    "Even your router decided to take a coffee break. Connect your internet and I'll auto-reload everything for you.",
    "No internet detected. Buffering on pure optimism isn't supported yet — reconnect and I'll handle the refresh.",
    "The internet has left the chat. Reconnect your Wi-Fi or Ethernet and I'll automatically snap right back.",
)

@Composable
fun OfflineStatusBanner(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val sarcasticNote = rememberSaveable {
        SARCASTIC_OFFLINE_LINES[Random.nextInt(SARCASTIC_OFFLINE_LINES.size)]
    }
    val shape = RoundedCornerShape(18.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFF28191B).copy(alpha = 0.88f))
            .border(1.dp, StreamFlowColors.FavoriteGold.copy(alpha = 0.35f), shape)
            .padding(horizontal = 16.dp, vertical = if (compact) 11.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 34.dp else 40.dp)
                .clip(CircleShape)
                .background(StreamFlowColors.FavoriteGold.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.WifiOff,
                contentDescription = "No internet connection",
                tint = StreamFlowColors.FavoriteGold,
                modifier = Modifier.size(if (compact) 18.dp else 20.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = "Connect your internet",
                color = Color.White,
                fontSize = if (compact) 14.sp else 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = sarcasticNote,
                color = Color.White.copy(alpha = 0.78f),
                fontSize = if (compact) 12.sp else 13.sp,
                lineHeight = 18.sp,
            )
        }
    }
}
