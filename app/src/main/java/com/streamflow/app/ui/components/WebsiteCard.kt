package com.streamflow.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.ui.theme.StreamFlowColors

private val TvCardShape = RoundedCornerShape(18.dp)

/**
 * tvOS-style website tile. Card footprint stays 224x132dp (unchanged); focus adds GPU-only
 * spring lift + ambient shadow and a subtle brighten instead of a thick outline ring.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvWebsiteCard(
    website: WebsiteItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val accentColor = Color(website.accentColorHex)
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val bgTop by animateColorAsState(
        targetValue = if (isFocused) Color(0xFF40404A) else Color(0xFF24242A),
        animationSpec = tween(170),
        label = "websiteCardBgTop",
    )
    val bgBottom by animateColorAsState(
        targetValue = if (isFocused) Color(0xFF26262D) else Color(0xFF18181D),
        animationSpec = tween(170),
        label = "websiteCardBgBottom",
    )
    val borderColor by animateColorAsState(
        targetValue = Color.White.copy(alpha = if (isFocused) 0.34f else 0.08f),
        animationSpec = tween(170),
        label = "websiteCardBorder",
    )

    Column(
        modifier = modifier
            .size(width = 224.dp, height = 132.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 18.dp,
                focusedScale = 1.06f,
                ringWidth = 0.dp,
            )
            .clip(TvCardShape)
            .background(
                Brush.verticalGradient(
                    listOf(bgTop, bgBottom),
                ),
            )
            .border(
                width = 1.dp,
                color = borderColor,
                shape = TvCardShape,
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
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
                        modifier = Modifier.size(17.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.32f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = website.category.label,
                        color = Color.White.copy(alpha = 0.68f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = website.name,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = website.displayHost,
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
            .clip(RoundedCornerShape(13.dp))
            .background(accentColor),
        contentAlignment = Alignment.Center,
    ) {
        MonogramText(monogram = monogram)
        if (!faviconUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(faviconUrl)
                    .size(64)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp)),
            )
        }
    }
}

@Composable
private fun MonogramText(monogram: String) {
    Text(
        text = monogram,
        color = Color.White,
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
    var isFocused by remember { mutableStateOf(false) }
    val contentColor by animateColorAsState(
        targetValue = if (isFocused) Color.Black else Color.White,
        animationSpec = tween(170),
        label = "addCardContent",
    )
    val secondaryColor by animateColorAsState(
        targetValue = if (isFocused) Color.Black.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.5f),
        animationSpec = tween(170),
        label = "addCardSecondary",
    )
    val bgTop by animateColorAsState(
        targetValue = if (isFocused) Color(0xFFF5F5F7) else Color.White.copy(alpha = 0.09f),
        animationSpec = tween(170),
        label = "addCardBgTop",
    )
    val bgBottom by animateColorAsState(
        targetValue = if (isFocused) Color(0xFFDEDEE4) else Color.White.copy(alpha = 0.04f),
        animationSpec = tween(170),
        label = "addCardBgBottom",
    )
    val borderColor by animateColorAsState(
        targetValue = Color.White.copy(alpha = if (isFocused) 0.9f else 0.10f),
        animationSpec = tween(170),
        label = "addCardBorder",
    )

    Column(
        modifier = modifier
            .size(width = 224.dp, height = 132.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 18.dp,
                focusedScale = 1.06f,
                ringWidth = 0.dp,
            )
            .clip(TvCardShape)
            .background(
                Brush.verticalGradient(listOf(bgTop, bgBottom)),
            )
            .border(
                width = 1.dp,
                color = borderColor,
                shape = TvCardShape,
            )
            .tvClickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = "Add Website",
            tint = contentColor,
            modifier = Modifier.size(30.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Add Website",
            color = contentColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Text(
            text = "Enter custom URL",
            color = secondaryColor,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvContinueWatchingCard(
    item: PlaybackProgress,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val bgTop by animateColorAsState(
        targetValue = if (isFocused) Color(0xFF40404A) else Color(0xFF24242A),
        animationSpec = tween(170),
        label = "continueCardBgTop",
    )
    val bgBottom by animateColorAsState(
        targetValue = if (isFocused) Color(0xFF26262D) else Color(0xFF18181D),
        animationSpec = tween(170),
        label = "continueCardBgBottom",
    )
    val borderColor by animateColorAsState(
        targetValue = Color.White.copy(alpha = if (isFocused) 0.34f else 0.08f),
        animationSpec = tween(170),
        label = "continueCardBorder",
    )

    Column(
        modifier = modifier
            .size(width = 248.dp, height = 132.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 18.dp,
                focusedScale = 1.06f,
                ringWidth = 0.dp,
            )
            .clip(TvCardShape)
            .background(
                Brush.verticalGradient(listOf(bgTop, bgBottom)),
            )
            .border(
                width = 1.dp,
                color = borderColor,
                shape = TvCardShape,
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(16.dp),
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
                    tint = Color.White,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = item.displayHost,
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.remainingMinutes > 0) {
                Text(
                    text = "${item.remainingMinutes}m left",
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = item.title,
                color = Color.White,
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
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.16f),
            )
        }
    }
}
