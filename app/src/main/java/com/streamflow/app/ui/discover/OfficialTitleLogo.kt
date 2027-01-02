package com.streamflow.app.ui.discover

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import com.streamflow.app.ui.components.AppleTvEaseOut
import com.streamflow.app.ui.theme.LocalScreenTransitionsEnabled

internal const val OfficialLogoDecodeWidthPx = 500
internal const val OfficialLogoDecodeHeightPx = 260

internal fun buildOfficialLogoRequest(context: Context, logoUrl: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(logoUrl)
        .memoryCacheKey(logoUrl)
        .diskCacheKey(logoUrl)
        .placeholderMemoryCacheKey(logoUrl)
        .size(OfficialLogoDecodeWidthPx, OfficialLogoDecodeHeightPx)
        .allowHardware(true)
        .crossfade(false)
        .build()

/** Enqueues an official title logo PNG into Coil's memory cache so Hero/Details render it on frame 1. */
internal fun prefetchOfficialTitleLogo(context: Context, logoUrl: String?) {
    val clean = logoUrl?.takeIf { it.isNotBlank() } ?: return
    val loader = context.imageLoader
    if (loader.memoryCache?.get(MemoryCache.Key(clean)) != null) return
    loader.enqueue(buildOfficialLogoRequest(context, clean))
}

/**
 * Shared GPU-smooth official TMDB title logo with instant memory-cache hit detection and clean text fallback.
 * If the logo bitmap is already warm in Coil's memory cache (e.g., preloaded on the Discover Hero), it displays
 * immediately on frame 1 with zero blank delay or crossfade flash.
 */
@Composable
internal fun OfficialTitleLogo(
    title: String,
    logoUrl: String?,
    fallbackStyle: TextStyle,
    maxLogoWidth: Dp,
    maxLogoHeight: Dp,
    maxFallbackWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val transitionsEnabled = LocalScreenTransitionsEnabled.current
    val cleanUrl = logoUrl?.takeIf { it.isNotBlank() }
    val cachedOnFirstFrame = remember(cleanUrl, context) {
        cleanUrl != null && context.imageLoader.memoryCache?.get(MemoryCache.Key(cleanUrl)) != null
    }
    val logoRequest = remember(cleanUrl, context) {
        cleanUrl?.let { buildOfficialLogoRequest(context, it) }
    }
    var logoLoaded by remember(cleanUrl) { mutableStateOf(cachedOnFirstFrame) }
    var logoFailed by remember(cleanUrl) { mutableStateOf(false) }
    val showLogo = logoRequest != null && !logoFailed
    val fadeDurationMs = if (!transitionsEnabled || cachedOnFirstFrame) 0 else 100
    val logoAlpha by animateFloatAsState(
        targetValue = if (showLogo && logoLoaded) 1f else 0f,
        animationSpec = tween(durationMillis = fadeDurationMs, easing = AppleTvEaseOut),
        label = "officialTitleLogoAlpha",
    )

    Box(
        modifier = modifier.widthIn(max = maxFallbackWidth),
        contentAlignment = Alignment.BottomStart,
    ) {
        if (!cachedOnFirstFrame || !showLogo) {
            Text(
                text = title,
                style = fallbackStyle,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer {
                    alpha = if (showLogo) 1f - logoAlpha else 1f
                },
            )
        }
        if (showLogo) {
            AsyncImage(
                model = logoRequest,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                onSuccess = { logoLoaded = true },
                onError = { logoFailed = true },
                modifier = Modifier
                    .widthIn(max = maxLogoWidth)
                    .heightIn(max = maxLogoHeight)
                    .graphicsLayer { alpha = logoAlpha },
            )
        }
    }
}
