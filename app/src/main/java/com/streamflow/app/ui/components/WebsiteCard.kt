package com.streamflow.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.ui.theme.StreamFlowColors

@Composable
fun TvWebsiteCard(
    website: WebsiteItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val accentColor = Color(website.accentColorHex)

    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.size(width = 200.dp, height = 122.dp),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(14.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = StreamFlowColors.Surface,
            focusedContainerColor = StreamFlowColors.SurfaceVariant,
            contentColor = StreamFlowColors.OnSurface,
            focusedContentColor = StreamFlowColors.OnBackground,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, StreamFlowColors.CardBorder),
                shape = RoundedCornerShape(14.dp),
            ),
            focusedBorder = Border(
                border = BorderStroke(2.5.dp, StreamFlowColors.FocusBorder),
                shape = RoundedCornerShape(14.dp),
            ),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                WebsiteAvatarBadge(
                    monogram = website.monogram,
                    faviconUrl = website.faviconUrl,
                    accentColor = accentColor,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (website.isFavorite) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "Favorite",
                            tint = StreamFlowColors.FavoriteGold,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(StreamFlowColors.Background)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = website.category.label,
                            color = StreamFlowColors.Muted,
                            fontSize = 11.sp,
                            maxLines = 1,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = website.name,
                    color = StreamFlowColors.OnBackground,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = website.displayHost,
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun WebsiteAvatarBadge(
    monogram: String,
    faviconUrl: String?,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(accentColor),
        contentAlignment = Alignment.Center,
    ) {
        if (!faviconUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(faviconUrl)
                    .size(64)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp)),
                loading = {
                    MonogramText(monogram = monogram)
                },
                error = {
                    MonogramText(monogram = monogram)
                },
            )
        } else {
            MonogramText(monogram = monogram)
        }
    }
}

@Composable
private fun MonogramText(monogram: String) {
    Text(
        text = monogram,
        color = StreamFlowColors.OnBackground,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}

@Composable
fun TvAddWebsiteCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(width = 200.dp, height = 122.dp),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(14.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = StreamFlowColors.Surface,
            focusedContainerColor = StreamFlowColors.Primary,
            contentColor = StreamFlowColors.Primary,
            focusedContentColor = StreamFlowColors.OnPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.5.dp, StreamFlowColors.CardBorder),
                shape = RoundedCornerShape(14.dp),
            ),
            focusedBorder = Border(
                border = BorderStroke(2.5.dp, StreamFlowColors.FocusBorder),
                shape = RoundedCornerShape(14.dp),
            ),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "Add Website",
                modifier = Modifier.size(32.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Add Website",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                text = "Enter custom URL",
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun TvContinueWatchingCard(
    item: PlaybackProgress,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.size(width = 236.dp, height = 122.dp),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(14.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = StreamFlowColors.Surface,
            focusedContainerColor = StreamFlowColors.SurfaceVariant,
            contentColor = StreamFlowColors.OnSurface,
            focusedContentColor = StreamFlowColors.OnBackground,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, StreamFlowColors.CardBorder),
                shape = RoundedCornerShape(14.dp),
            ),
            focusedBorder = Border(
                border = BorderStroke(2.5.dp, StreamFlowColors.FocusBorder),
                shape = RoundedCornerShape(14.dp),
            ),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Resume",
                        tint = StreamFlowColors.Primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = item.displayHost,
                        color = StreamFlowColors.Muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.remainingMinutes > 0) {
                    Text(
                        text = "${item.remainingMinutes}m left",
                        color = StreamFlowColors.Primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = item.title,
                    color = StreamFlowColors.OnBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(
                    progress = { item.progressFraction.coerceIn(0.03f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = StreamFlowColors.Primary,
                    trackColor = StreamFlowColors.Background,
                )
            }
        }
    }
}
