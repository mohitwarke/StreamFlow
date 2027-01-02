package com.streamflow.app.ui.discover

import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
 * Warms a clean textless Details hero image into disk cache (or memory + disk when [memoryCache] is true).
 * Keeping batch prefetches disk-only protects the 32 MB Coil RAM budget on 2 GB RAM TVs while
 * removing the slow network wait when a user opens Details.
 */
internal fun prefetchDetailsHeroImage(
    context: Context,
    imageUrl: String?,
    isTv: Boolean,
    memoryCache: Boolean = false,
) {
    val clean = imageUrl?.takeIf { it.isNotBlank() } ?: return
    val loader = context.imageLoader
    if (memoryCache && loader.memoryCache?.get(MemoryCache.Key(clean)) != null) return
    val request = ImageRequest.Builder(context)
        .data(clean)
        .memoryCacheKey(clean)
        .diskCacheKey(clean)
        .size(if (isTv) 1280 else 960, if (isTv) 720 else 1280)
        .allowHardware(true)
        .memoryCachePolicy(
            if (memoryCache) coil.request.CachePolicy.ENABLED else coil.request.CachePolicy.DISABLED,
        )
        .crossfade(false)
        .build()
    loader.enqueue(request)
}

/**
 * Shared GPU-smooth official title logo supporting a primary URL (TMDB) plus an automatic
 * fallback URL (Metahub CDN PNG covering movies, TV series, and anime).
 *
 * When a logo finishes loading, the hidden fallback Text is removed from layout so eyebrow labels
 * (MOVIE / SERIES) sit tightly against the actual graphic height with zero phantom whitespace.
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
    fallbackLogoUrl: String? = null,
) {
    val context = LocalContext.current
    val transitionsEnabled = LocalScreenTransitionsEnabled.current
    val candidates = remember(logoUrl, fallbackLogoUrl) {
        listOfNotNull(
            logoUrl?.takeIf { it.isNotBlank() },
            fallbackLogoUrl?.takeIf { it.isNotBlank() },
        ).distinct()
    }
    var attemptIndex by remember(candidates) { mutableStateOf(0) }
    val activeUrl = candidates.getOrNull(attemptIndex)
    val cachedOnFirstFrame = remember(activeUrl, context) {
        activeUrl != null && context.imageLoader.memoryCache?.get(MemoryCache.Key(activeUrl)) != null
    }
    val logoRequest = remember(activeUrl, context) {
        activeUrl?.let { buildOfficialLogoRequest(context, it) }
    }
    var logoLoaded by remember(activeUrl) { mutableStateOf(cachedOnFirstFrame) }
    val showLogo = logoRequest != null
    val fadeDurationMs = if (!transitionsEnabled || cachedOnFirstFrame) 0 else 120
    val logoAlpha = remember(activeUrl) { Animatable(if (showLogo && cachedOnFirstFrame) 1f else 0f) }
    LaunchedEffect(showLogo, logoLoaded, fadeDurationMs) {
        val target = if (showLogo && logoLoaded) 1f else 0f
        if (fadeDurationMs == 0) {
            logoAlpha.snapTo(target)
        } else {
            logoAlpha.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = fadeDurationMs, easing = AppleTvEaseOut),
            )
        }
    }

    Box(
        modifier = modifier
            .widthIn(max = maxFallbackWidth)
            .animateContentSize(
                animationSpec = tween(
                    durationMillis = if (transitionsEnabled) 160 else 0,
                    easing = AppleTvEaseOut,
                ),
            ),
        contentAlignment = Alignment.BottomStart,
    ) {
        if (!showLogo || !logoLoaded) {
            Text(
                text = title,
                style = fallbackStyle,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer {
                    alpha = if (showLogo) 1f - logoAlpha.value else 1f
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
                onError = {
                    if (attemptIndex + 1 < candidates.size) {
                        attemptIndex += 1
                    } else {
                        attemptIndex = candidates.size
                    }
                },
                modifier = Modifier
                    .widthIn(max = maxLogoWidth)
                    .heightIn(max = maxLogoHeight)
                    .graphicsLayer { alpha = logoAlpha.value },
            )
        }
    }
}
