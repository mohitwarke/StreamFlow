package com.streamflow.app.ui.discover

import android.view.KeyEvent
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalMovies
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SentimentVerySatisfied
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.providers.TmdbCatalogClient
import com.streamflow.app.integrations.providers.TmdbDetailsArtwork
import com.streamflow.app.ui.components.AppleTvEaseOut
import com.streamflow.app.ui.components.SkeletonStyle
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.components.animatedFocusColor
import com.streamflow.app.ui.components.rememberSkeletonStyle
import com.streamflow.app.ui.components.skeletonFill
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.theme.LocalScreenTransitionsEnabled
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PosterAspectRatio = 2f / 3f

// Hoisted shared shapes & gradients avoid allocating objects on every card/frame during TV scrolling.
private val PosterCardShape = RoundedCornerShape(14.dp)
private val PosterBadgeShape = RoundedCornerShape(6.dp)
private val GenreCardShape = RoundedCornerShape(18.dp)
private val PillShape = RoundedCornerShape(15.dp)
private val RankedPosterGradient = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.30f),
    0.32f to Color.Transparent,
    0.60f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.86f),
)
private val HeroHorizontalScrimColorStart = Color.Black.copy(alpha = 0.78f)
private val HeroHorizontalScrimColorMid = Color.Black.copy(alpha = 0.36f)
private val HeroPlayGlassBg = Color.Black.copy(alpha = 0.72f)
private val HeroPlayGlassBorder = Color.White.copy(alpha = 0.28f)
private val HeroNextGlassBg = Color(0xFF0E0E12).copy(alpha = 0.72f)
private val HeroNextGlassBorder = Color.White.copy(alpha = 0.16f)
private val RestCwBrush = Brush.verticalGradient(listOf(Color(0xFF282830), Color(0xFF17171C)))
private val FocusedCwBrush = Brush.verticalGradient(listOf(Color(0xFF3A3A44), Color(0xFF22222A)))
private val ActiveGenreBrush = Brush.linearGradient(listOf(Color(0xFFF5F5F7), Color(0xFFE5E5EA)))
private val RatingBadgeBg = Color.Black.copy(alpha = 0.72f)
private val HeroDotInactive = Color.White.copy(alpha = 0.36f)
private val HeroPlayShape = RoundedCornerShape(50)
private val HeroDotShape = RoundedCornerShape(3.dp)

/**
 * Full-bleed Apple TV-style hero banner matching the reference layout (1.1.jpg / 2.jpg):
 * edge-to-edge artwork fading smoothly into AMOLED black at the bottom,
 * scrollable via touch swipe (HorizontalPager), D-pad Left/Right on controls, arrow buttons, or clickable dots.
 * On TV, Left on slide 0 opens the sidebar; Left on slides > 0 steps back to the previous featured title.
 */
@Composable
internal fun AppleTvHeroBanner(
    items: List<StreamContent>,
    isTv: Boolean,
    autoRotate: Boolean,
    startPadding: Dp,
    endPadding: Dp,
    onPlay: (StreamContent) -> Unit,
    onSelectDetails: (StreamContent) -> Unit,
    modifier: Modifier = Modifier,
    playFocusRequester: FocusRequester? = null,
    onControlFocused: (() -> Unit)? = null,
    onLoadHeroArtwork: (suspend (StreamContent) -> TmdbDetailsArtwork?)? = null,
    topBarOverlay: (@Composable () -> Unit)? = null,
    bottomContent: (@Composable () -> Unit)? = null,
) {
    val uniqueItems = remember(items) {
        items.distinctBy { TmdbCatalogClient.stableContentKey(it) }.take(6)
    }
    if (uniqueItems.isEmpty()) return
    val itemCount = uniqueItems.size
    val looping = itemCount > 1
    // Virtual looping range prevents a backward sweep across intermediate slides when wrapping last -> 0.
    val initialVirtualPage = remember(itemCount) { if (looping) heroInitialVirtualPage(itemCount) else 0 }
    val pagerState = rememberPagerState(
        initialPage = initialVirtualPage,
        pageCount = { if (looping) 2_000 else 1 },
    )
    val transitionsEnabled = LocalScreenTransitionsEnabled.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var heroControlsFocused by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }
    val safeIndex by remember(pagerState, itemCount, looping) {
        derivedStateOf { if (looping) heroLogicalIndex(pagerState.currentPage, itemCount) else 0 }
    }
    // Pre-seeded synchronously from TMDB's session artwork cache so logos apply on frame 1.
    val heroArtworkByKey = remember(uniqueItems) {
        androidx.compose.runtime.mutableStateMapOf<String, TmdbDetailsArtwork>().apply {
            uniqueItems.forEach { candidate ->
                TmdbCatalogClient.getCachedDetailsArtwork(candidate)?.let { cached ->
                    put(TmdbCatalogClient.stableContentKey(candidate), cached)
                }
            }
        }
    }
    // Prefetch lightweight `/images` metadata in parallel + warm logo PNGs in Coil memory cache for Hero slides.
    // Prioritizes the currently visible slide first so both Hero and Details open with instant logos.
    LaunchedEffect(uniqueItems, onLoadHeroArtwork) {
        val active = safeIndex.coerceIn(0, uniqueItems.lastIndex)
        val ordered = buildList {
            add(uniqueItems[active])
            uniqueItems.forEachIndexed { idx, candidate ->
                if (idx != active) add(candidate)
            }
        }
        suspend fun loadAndWarm(candidate: StreamContent) {
            val key = TmdbCatalogClient.stableContentKey(candidate)
            val artwork = heroArtworkByKey[key]
                ?: TmdbCatalogClient.getCachedDetailsArtwork(candidate)
                ?: try {
                    onLoadHeroArtwork?.invoke(candidate)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            if (artwork != null) {
                heroArtworkByKey[key] = artwork
                prefetchOfficialTitleLogo(
                    context,
                    artwork.logoUrl ?: TmdbCatalogClient.metahubLogoUrl(candidate.imdbId),
                )
                prefetchDetailsHeroImage(
                    context = context,
                    imageUrl = if (isTv) artwork.heroBackdropUrl else artwork.heroPosterUrl,
                    isTv = isTv,
                    memoryCache = false,
                )
            }
        }
        // Load active slide first for fastest visible swap, then fetch the remaining slides in parallel.
        ordered.firstOrNull()?.let { loadAndWarm(it) }
        val rest = ordered.drop(1)
        if (rest.isNotEmpty()) {
            coroutineScope {
                rest.map { candidate -> async { loadAndWarm(candidate) } }.awaitAll()
            }
        }
    }
    val fallbackPlayRequester = remember { FocusRequester() }
    val internalPlayRequester = playFocusRequester ?: fallbackPlayRequester
    val infoFocusRequester = remember { FocusRequester() }
    val nextFocusRequester = remember { FocusRequester() }

    suspend fun advanceTo(virtualPage: Int) {
        if (transitionsEnabled) {
            pagerState.animateScrollToPage(
                page = virtualPage,
                animationSpec = tween(durationMillis = 520, easing = AppleTvEaseOut),
            )
        } else {
            pagerState.scrollToPage(virtualPage)
        }
    }

    fun goToLogicalPage(target: Int) {
        val currentLogical = if (looping) heroLogicalIndex(pagerState.currentPage, itemCount) else 0
        val clamped = target.coerceIn(0, uniqueItems.lastIndex)
        if (clamped == currentLogical) return
        interactionNonce++
        val delta = if (looping && currentLogical == uniqueItems.lastIndex && clamped == 0) {
            1
        } else {
            clamped - currentLogical
        }
        val destPage = (pagerState.currentPage + delta).coerceIn(0, pagerState.pageCount - 1)
        onControlFocused?.invoke()
        scope.launch {
            advanceTo(destPage)
            onControlFocused?.invoke()
        }
    }

    // Keep parent LazyColumn pinned only while Hero ACTION controls hold focus (never hijack Continue Watching).
    LaunchedEffect(heroControlsFocused) {
        if (heroControlsFocused) onControlFocused?.invoke()
    }

    // Smooth looping auto-advance every 6.5s while Hero is actually visible and idle.
    // Do NOT key on pagerState.isScrollInProgress — animateScrollToPage flips that flag and would cancel itself!
    LaunchedEffect(uniqueItems, autoRotate, heroControlsFocused, interactionNonce, transitionsEnabled) {
        if (!autoRotate || heroControlsFocused || !looping) return@LaunchedEffect
        while (true) {
            delay(6_500L)
            if (pagerState.isScrollInProgress) continue
            val atEnd = pagerState.currentPage >= pagerState.pageCount - 1
            val nextVirtual = nextHeroVirtualPage(pagerState.currentPage, pagerState.pageCount, initialVirtualPage)
            if (atEnd) {
                pagerState.scrollToPage(nextVirtual)
            } else {
                advanceTo(nextVirtual)
            }
        }
    }

    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val density = LocalDensity.current
    val screenHeightDp = configuration.screenHeightDp
    val hasBottomContent = bottomContent != null
    val heroHeight = heroBannerHeight(isTv = isTv, screenHeightDp = screenHeightDp)
    // Right-size decoded hero bitmaps so mobile & low-RAM TVs avoid over-allocating GPU textures.
    // Mobile allows up to 960x640 for the taller ~50% Hero; TV stays at 1280x720.
    val backdropWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }
        .coerceIn(480, if (isTv) 1280 else 960)
    val backdropHeightPx = with(density) {
        (if (hasBottomContent) heroHeight + 170.dp else heroHeight).roundToPx()
    }.coerceIn(270, if (isTv) 720 else 640)
    // Reserve room for the floating top bar overlay so long Hero titles / metadata can
    // never climb underneath the filter pills; if content still needs more room, the
    // Box grows below `heroHeight` instead of overlapping the top bar.
    val topBarReserve = if (isTv) 68.dp else 58.dp
    val bgColor = StreamFlowColors.Background

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (hasBottomContent) Modifier else Modifier.heightIn(min = heroHeight))
            .background(bgColor)
            // Tap-the-banner affordance for phones only: on TV `clickable` adds a focusable
            // container around the whole Hero, which would create a stray D-pad focus stop
            // (TV already has explicit Play / Details controls).
            .then(
                if (isTv) {
                    Modifier
                } else {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelectDetails(uniqueItems[safeIndex]) },
                    )
                },
            ),
    ) {
        HeroBackdropPager(
            pagerState = pagerState,
            uniqueItems = uniqueItems,
            itemCount = itemCount,
            looping = looping,
            isTv = isTv,
            backdropWidthPx = backdropWidthPx,
            backdropHeightPx = backdropHeightPx,
            bgColor = bgColor,
            modifier = Modifier.matchParentSize(),
        )

        val detailsAndControls: @Composable (Modifier) -> Unit = { controlsModifier ->
            val activeItem = uniqueItems[safeIndex]
            val activeLogoUrl = heroArtworkByKey[TmdbCatalogClient.stableContentKey(activeItem)]?.logoUrl
            HeroDetailsAndControlsOverlay(
                item = activeItem,
                logoUrl = activeLogoUrl,
                itemCount = itemCount,
                safeIndex = safeIndex,
                isTv = isTv,
                startPadding = startPadding,
                endPadding = endPadding,
                topReserve = if (hasBottomContent) 0.dp else topBarReserve,
                internalPlayRequester = internalPlayRequester,
                infoFocusRequester = infoFocusRequester,
                nextFocusRequester = nextFocusRequester,
                onControlsFocusChanged = { heroControlsFocused = it },
                onControlFocused = onControlFocused,
                onGoToLogicalPage = ::goToLogicalPage,
                onPlay = onPlay,
                onSelectDetails = onSelectDetails,
                modifier = controlsModifier,
            )
        }

        if (hasBottomContent) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (topBarOverlay != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = startPadding, end = endPadding, top = if (isTv) 12.dp else 10.dp),
                    ) {
                        topBarOverlay()
                    }
                }
                Spacer(modifier = Modifier.height(if (isTv) 20.dp else 24.dp))
                detailsAndControls(Modifier)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HeroDotsIndicator(
                        itemCount = itemCount,
                        safeIndex = safeIndex,
                        isTv = isTv,
                        onSelectPage = ::goToLogicalPage,
                    )
                }
                bottomContent.invoke()
            }
        } else {
            if (topBarOverlay != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(start = startPadding, end = endPadding, top = if (isTv) 16.dp else 12.dp),
                ) {
                    topBarOverlay()
                }
            }
            detailsAndControls(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = if (isTv) 22.dp else 20.dp),
            )
            HeroDotsIndicator(
                itemCount = itemCount,
                safeIndex = safeIndex,
                isTv = isTv,
                onSelectPage = ::goToLogicalPage,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp),
            )
        }
    }
}

/**
 * Isolated backdrop pager + single fused scrim draw pass (horizontal + top + bottom).
 * Merging both scrims cuts an entire full-width overdraw layer on both mobile and Mali-470 TVs.
 */
@Composable
private fun HeroBackdropPager(
    pagerState: androidx.compose.foundation.pager.PagerState,
    uniqueItems: List<StreamContent>,
    itemCount: Int,
    looping: Boolean,
    isTv: Boolean,
    backdropWidthPx: Int,
    backdropHeightPx: Int,
    bgColor: Color,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Box(modifier = modifier) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isTv && looping,
            // Avoid composing 3 full-screen backdrops on 2 GB TVs; mobile keeps 1 neighbor pre-decoded
            // at capped resolution for instant touch swipe without double-blend crossfade stalls.
            beyondViewportPageCount = if (isTv) 0 else 1,
            key = { page -> "$page-${TmdbCatalogClient.stableContentKey(uniqueItems[page % itemCount])}" },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val pageItem = uniqueItems[page % itemCount]
            val imageUrl = pageItem.backdropUrl ?: pageItem.posterUrl
            val imageRequest = remember(imageUrl, context, backdropWidthPx, backdropHeightPx) {
                imageUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    ImageRequest.Builder(context)
                        .data(url)
                        .memoryCacheKey(url)
                        .diskCacheKey(url)
                        .placeholderMemoryCacheKey(url)
                        .size(backdropWidthPx, backdropHeightPx)
                        .allowHardware(true)
                        .crossfade(0)
                        .build()
                }
            }
            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = pageItem.title,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val width = size.width
                    val height = size.height
                    val topFade = minOf((if (isTv) 84.dp else 72.dp).toPx(), height * 0.45f)
                    val bottomFade = maxOf(
                        (if (isTv) 150.dp else 130.dp).toPx(),
                        height * 0.44f,
                    ).coerceAtMost(height)
                    val bottomStart = height - bottomFade
                    val topBrush = Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.50f), Color.Transparent),
                        startY = 0f,
                        endY = topFade,
                    )
                    val bottomBrush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Transparent,
                            0.38f to bgColor.copy(alpha = 0.42f),
                            0.72f to bgColor.copy(alpha = 0.88f),
                            1f to bgColor,
                        ),
                        startY = bottomStart,
                        endY = height,
                    )
                    val horizontalBrush = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0f to HeroHorizontalScrimColorStart,
                            0.38f to HeroHorizontalScrimColorMid,
                            0.72f to Color.Transparent,
                            1f to Color.Transparent,
                        ),
                        startX = 0f,
                        endX = width,
                    )
                    onDrawBehind {
                        drawRect(brush = horizontalBrush)
                        if (topFade > 0f) {
                            drawRect(
                                brush = topBrush,
                                topLeft = Offset.Zero,
                                size = Size(width, topFade),
                            )
                        }
                        if (bottomFade > 0f) {
                            drawRect(
                                brush = bottomBrush,
                                topLeft = Offset(0f, bottomStart),
                                size = Size(width, bottomFade),
                            )
                        }
                    }
                },
        )
    }
}

@Composable
private fun HeroDetailsAndControlsOverlay(
    item: StreamContent,
    logoUrl: String?,
    itemCount: Int,
    safeIndex: Int,
    isTv: Boolean,
    startPadding: Dp,
    endPadding: Dp,
    topReserve: Dp,
    internalPlayRequester: FocusRequester,
    infoFocusRequester: FocusRequester,
    nextFocusRequester: FocusRequester,
    onControlsFocusChanged: (Boolean) -> Unit,
    onControlFocused: (() -> Unit)?,
    onGoToLogicalPage: (Int) -> Unit,
    onPlay: (StreamContent) -> Unit,
    onSelectDetails: (StreamContent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val metaLine = remember(item.contentType, item.genres, item.releaseYear, item.rating) {
        listOfNotNull(
            item.contentType.label,
            item.genres.firstOrNull(),
            item.releaseYear?.toString(),
            item.rating?.takeIf { it > 0.0 }?.let { "★ ${String.format(java.util.Locale.US, "%.1f", it)}" },
        ).joinToString("  •  ")
    }
    Column(
        modifier = modifier
            .padding(
                start = startPadding,
                end = endPadding,
                top = topReserve,
            )
            .fillMaxWidth(if (isTv) 0.56f else 0.90f),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 6.dp),
    ) {
        OfficialTitleLogo(
            title = item.title,
            logoUrl = logoUrl,
            fallbackLogoUrl = TmdbCatalogClient.metahubLogoUrl(item.imdbId),
            fallbackStyle = if (isTv) StreamFlowType.heroTitle else StreamFlowType.heroTitleMobile,
            maxLogoWidth = if (isTv) 340.dp else 240.dp,
            maxLogoHeight = if (isTv) 76.dp else 62.dp,
            maxFallbackWidth = if (isTv) 620.dp else 440.dp,
        )
        if (metaLine.isNotEmpty()) {
            Text(
                text = metaLine,
                color = Color.White.copy(alpha = 0.86f),
                fontSize = if (isTv) 13.sp else 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        item.description?.takeIf { it.isNotBlank() }?.let { desc ->
            Text(
                text = desc.trim(),
                color = Color.White.copy(alpha = 0.78f),
                fontSize = if (isTv) 13.sp else 12.sp,
                lineHeight = if (isTv) 18.sp else 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier
                .padding(top = 6.dp)
                .onFocusChanged { onControlsFocusChanged(it.hasFocus) },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            var playFocused by remember { mutableStateOf(false) }
            val playSolidWhite = playFocused || !isTv
            val playColorSpec = tween<Color>(durationMillis = 135, easing = AppleTvEaseOut)
            val playBg = animatedFocusColor(
                targetValue = if (playSolidWhite) Color.White else HeroPlayGlassBg,
                animate = !isTv,
                animationSpec = playColorSpec,
                label = "heroPlayBg",
            )
            val playFg = animatedFocusColor(
                targetValue = if (playSolidWhite) Color.Black else Color.White,
                animate = !isTv,
                animationSpec = playColorSpec,
                label = "heroPlayFg",
            )
            val playBorder = animatedFocusColor(
                targetValue = if (playSolidWhite) Color.Transparent else HeroPlayGlassBorder,
                animate = !isTv,
                animationSpec = playColorSpec,
                label = "heroPlayBorder",
            )
            Row(
                modifier = Modifier
                    .height(if (isTv) 42.dp else 38.dp)
                    .focusRequester(internalPlayRequester)
                    .onFocusChanged {
                        playFocused = it.isFocused
                        if (it.isFocused) onControlFocused?.invoke()
                    }
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                if (safeIndex > 0) {
                                    onGoToLogicalPage(safeIndex - 1)
                                    true
                                } else {
                                    false
                                }
                            }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                runCatching { infoFocusRequester.requestFocus() }
                                true
                            }
                            else -> false
                        }
                    }
                    .tvFocusEffect(focused = playFocused, cornerRadius = 21.dp, focusedScale = 1.06f, ringWidth = 0.dp)
                    .tvClickable(pressedScale = 0.95f) { onPlay(item) }
                    .background(playBg, HeroPlayShape)
                    .border(
                        width = 1.dp,
                        color = playBorder,
                        shape = HeroPlayShape,
                    )
                    .padding(horizontal = if (isTv) 24.dp else 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = playFg,
                    modifier = Modifier.size(19.dp),
                )
                Text(
                    text = "Play",
                    color = playFg,
                    fontSize = if (isTv) 14.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                modifier = Modifier.onFocusChanged { if (it.hasFocus) onControlFocused?.invoke() },
            ) {
                UniversalIconButton(
                    icon = Icons.Filled.Info,
                    contentDescription = "Details",
                    onClick = { onSelectDetails(item) },
                    modifier = Modifier
                        .focusRequester(infoFocusRequester)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    runCatching { internalPlayRequester.requestFocus() }
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    if (itemCount > 1) {
                                        runCatching { nextFocusRequester.requestFocus() }
                                    }
                                    true
                                }
                                else -> false
                            }
                        },
                )
            }
            if (itemCount > 1) {
                var nextFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .size(if (isTv) 42.dp else 38.dp)
                        .focusRequester(nextFocusRequester)
                        .onFocusChanged {
                            nextFocused = it.isFocused
                            if (it.isFocused) onControlFocused?.invoke()
                        }
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    runCatching { infoFocusRequester.requestFocus() }
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    onGoToLogicalPage(if (safeIndex < itemCount - 1) safeIndex + 1 else 0)
                                    true
                                }
                                else -> false
                            }
                        }
                        .tvFocusEffect(
                            focused = nextFocused,
                            cornerRadius = 21.dp,
                            focusedScale = 1.07f,
                            ringWidth = 0.dp,
                        )
                        .tvClickable(pressedScale = 0.93f) {
                            onGoToLogicalPage(if (safeIndex < itemCount - 1) safeIndex + 1 else 0)
                        }
                        .clip(CircleShape)
                        .background(if (nextFocused) Color.White else HeroNextGlassBg)
                        .border(
                            width = 1.dp,
                            color = if (nextFocused) Color.Transparent else HeroNextGlassBorder,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = "Next featured",
                        tint = if (nextFocused) Color.Black else Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroDotsIndicator(
    itemCount: Int,
    safeIndex: Int,
    isTv: Boolean,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (itemCount <= 1) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isTv) {
            Icon(
                imageVector = Icons.Filled.ChevronLeft,
                contentDescription = "Previous featured",
                tint = Color.White.copy(alpha = if (safeIndex > 0) 0.72f else 0.22f),
                modifier = Modifier.size(16.dp),
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(itemCount) { i ->
                val isActive = i == safeIndex
                Box(
                    modifier = Modifier
                        .size(width = if (isActive) 18.dp else 6.dp, height = 5.dp)
                        .then(
                            if (!isTv) {
                                Modifier.tvClickable(pressedScale = 0.88f) { onSelectPage(i) }
                            } else {
                                Modifier
                            },
                        )
                        .clip(HeroDotShape)
                        .background(if (isActive) Color.White else HeroDotInactive),
                )
            }
        }
        if (isTv) {
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = "Next featured",
                tint = Color.White.copy(alpha = if (safeIndex < itemCount - 1) 0.72f else 0.22f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    focusRequester: FocusRequester,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.09f))
            .border(
                width = if (isFocused) 1.5.dp else 1.dp,
                color = if (isFocused) Color.White.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.08f),
                shape = shape,
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = StreamFlowColors.Muted,
            modifier = Modifier.size(18.dp),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "Search movies, shows, or IMDb ID",
                    color = StreamFlowColors.Muted.copy(alpha = 0.8f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { isFocused = it.isFocused },
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Clear search",
                tint = StreamFlowColors.Muted,
                modifier = Modifier
                    .size(18.dp)
                    .tvClickable { onQueryChange("") },
            )
        }
    }
}

@Composable
internal fun SearchHistoryStrip(
    history: List<String>,
    onSelectQuery: (String) -> Unit,
    onRemoveQuery: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Recent Searches",
                color = StreamFlowColors.Muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Clear",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.tvClickable(onClick = onClearAll),
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
        ) {
            items(history, key = { "hist-$it" }, contentType = { "search-hist" }) { past ->
                var focused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .onFocusChanged { focused = it.isFocused }
                        .tvFocusEffect(focused = focused, cornerRadius = 16.dp, focusedScale = 1.04f, ringWidth = 0.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (focused) Color.White else Color.White.copy(alpha = 0.08f))
                        .tvClickable { onSelectQuery(past) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = if (focused) Color.Black else StreamFlowColors.Muted,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = past,
                        color = if (focused) Color.Black else Color.White.copy(alpha = 0.90f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Remove $past",
                        tint = if (focused) Color.Black.copy(alpha = 0.6f) else StreamFlowColors.Muted,
                        modifier = Modifier
                            .size(13.dp)
                            .tvClickable { onRemoveQuery(past) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun SearchSuggestionsPanel(
    suggestions: List<StreamContent>,
    onSelectSuggestion: (StreamContent) -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1A1A20).copy(alpha = 0.94f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
            .padding(vertical = 4.dp),
    ) {
        suggestions.forEach { item ->
            var focused by remember { mutableStateOf(false) }
            val meta = remember(item.releaseYear, item.contentType) {
                listOfNotNull(item.releaseYear?.toString(), item.contentType.label).joinToString(" • ")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .tvClickable(pressedScale = 0.985f) { onSelectSuggestion(item) }
                    .background(if (focused) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val thumbUrl = item.posterUrl?.takeIf { it.isNotBlank() }
                Box(
                    modifier = Modifier
                        .size(width = 30.dp, height = 44.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(StreamFlowColors.SurfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (thumbUrl != null) {
                        AsyncImage(
                            model = remember(thumbUrl, context) {
                                ImageRequest.Builder(context)
                                    .data(thumbUrl)
                                    .memoryCacheKey(thumbUrl)
                                    .diskCacheKey(thumbUrl)
                                    .placeholderMemoryCacheKey(thumbUrl)
                                    .size(90, 132)
                                    .allowHardware(true)
                                    .crossfade(false)
                                    .build()
                            },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Movie,
                            contentDescription = null,
                            tint = StreamFlowColors.Muted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            color = StreamFlowColors.Muted,
                            fontSize = 11.sp,
                            maxLines = 1,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = StreamFlowColors.Muted.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
internal val LocalPlatformBringIntoViewSpec = androidx.compose.runtime.staticCompositionLocalOf<BringIntoViewSpec?> { null }

internal fun stepCarouselFocus(
    scope: kotlinx.coroutines.CoroutineScope,
    listState: androidx.compose.foundation.lazy.LazyListState,
    targetIndex: Int,
    requesterAt: (Int) -> FocusRequester,
) {
    // Fast synchronous path when the target item is already composed:
    // let PivotBringIntoViewSpec glide the carousel smoothly without competing manual scroll calls.
    if (runCatching { requesterAt(targetIndex).requestFocus() }.isSuccess) {
        return
    }
    scope.launch {
        runCatching { listState.animateScrollToItem(targetIndex) }
        repeat(4) {
            if (runCatching { requesterAt(targetIndex).requestFocus() }.isSuccess) return@launch
            delay(16L)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun CategoriesShelf(
    genres: List<String>,
    selectedCategory: String?,
    isLoading: Boolean,
    isTv: Boolean,
    focusRequesterForGenre: (String) -> FocusRequester,
    onSelectCategory: (String) -> Unit,
    onClear: () -> Unit,
    onItemFocused: (String) -> Unit = {},
) {
    val rowListState = rememberLazyListState()
    val rowScope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isTv) 66.dp else 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Categories",
                    style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
                )
                if (isLoading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            if (selectedCategory != null) {
                DiscoverFilterPill(
                    label = "Clear: $selectedCategory  ✕",
                    selected = true,
                    onClick = onClear,
                )
            }
        }
        val pivotSpec = LocalPlatformBringIntoViewSpec.current ?: LocalBringIntoViewSpec.current
        androidx.compose.runtime.CompositionLocalProvider(LocalBringIntoViewSpec provides pivotSpec) {
        LazyRow(
            state = rowListState,
            modifier = Modifier
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 10.dp),
            contentPadding = PaddingValues(
                start = if (isTv) 66.dp else 16.dp,
                end = if (isTv) 20.dp else 16.dp,
                top = 8.dp,
                bottom = 10.dp,
            ),
        ) {
            itemsIndexed(
                items = genres,
                key = { _, it -> "category-chip-$it" },
                contentType = { _, _ -> "genre-card" },
            ) { idx, category ->
                AppleTvGenreCard(
                    genre = category,
                    selected = selectedCategory == category,
                    isTv = isTv,
                    modifier = Modifier
                        .focusRequester(focusRequesterForGenre(category))
                        .onFocusChanged { if (it.hasFocus) onItemFocused("genre-$category") }
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    if (idx > 0) {
                                        stepCarouselFocus(rowScope, rowListState, idx - 1) {
                                            focusRequesterForGenre(genres[it])
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> idx >= genres.lastIndex
                                else -> false
                            }
                        },
                    onClick = { onSelectCategory(category) },
                )
            }
        }
        }
    }
}

/**
 * Redesigned Apple TV Editorial Glass Genre Tile:
 * calm matte obsidian-slate surface with a restrained curated tint wash (no garish rainbow blocks),
 * crisp icon inside a frosted top-left badge, bold title bottom-left, and soft white lift on focus.
 */
@Composable
private fun AppleTvGenreCard(
    genre: String,
    selected: Boolean,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val style = remember(genre) { genreVisualStyle(genre) }
    val restBrush = remember(style.startColor, selected) {
        Brush.linearGradient(
            listOf(
                style.startColor.copy(alpha = if (selected) 0.44f else 0.24f),
                Color(0xFF0C0C10),
            ),
        )
    }

    val textColor = if (isFocused) Color.Black else Color.White
    val iconBg = when {
        isFocused -> Color.Black.copy(alpha = 0.08f)
        selected -> style.startColor.copy(alpha = 0.42f)
        else -> style.startColor.copy(alpha = 0.22f)
    }
    val iconTint = if (isFocused) Color.Black else Color.White.copy(alpha = 0.94f)

    Box(
        modifier = modifier
            .width(if (isTv) 182.dp else 144.dp)
            .height(if (isTv) 88.dp else 68.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 18.dp,
                focusedScale = 1.06f,
                ringWidth = 0.dp,
            )
            .tvClickable(onClick = onClick, pressedScale = 0.96f)
            .clip(GenreCardShape)
            .background(if (isFocused) ActiveGenreBrush else restBrush)
            .border(
                width = 1.dp,
                color = when {
                    isFocused -> Color.Transparent
                    selected -> style.startColor.copy(alpha = 0.78f)
                    else -> Color.White.copy(alpha = 0.10f)
                },
                shape = GenreCardShape,
            ),
    ) {
        // Subtle bottom accent bar gives each genre a distinct curated identity without loud fills.
        if (!isFocused) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(style.startColor.copy(alpha = if (selected) 0.90f else 0.50f)),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (isTv) 15.dp else 12.dp, vertical = if (isTv) 12.dp else 10.dp),
        ) {
            Row(
                modifier = Modifier.align(Alignment.TopStart),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isTv) 28.dp else 24.dp)
                        .clip(CircleShape)
                        .background(iconBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = style.icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(if (isTv) 15.dp else 13.dp),
                    )
                }
                if (selected) {
                    Text(
                        text = "Active",
                        color = if (isFocused) Color.Black.copy(alpha = 0.65f) else style.startColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                text = genre,
                color = textColor,
                fontSize = if (isTv) 15.sp else 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}

private data class GenreVisualStyle(
    val startColor: Color,
    val endColor: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

private fun genreVisualStyle(genre: String): GenreVisualStyle = when (genre.lowercase()) {
    "action", "action & adventure" -> GenreVisualStyle(Color(0xFFD9382E), Color(0xFF8C1D18), Icons.Filled.Bolt)
    "adventure" -> GenreVisualStyle(Color(0xFFE07A16), Color(0xFF8A3E0A), Icons.Filled.Public)
    "sci-fi" -> GenreVisualStyle(Color(0xFF0A66D6), Color(0xFF082E6B), Icons.Filled.RocketLaunch)
    "fantasy" -> GenreVisualStyle(Color(0xFF6B3FD9), Color(0xFF331A75), Icons.Filled.AutoAwesome)
    "thriller" -> GenreVisualStyle(Color(0xFF198599), Color(0xFF0D4452), Icons.Filled.Visibility)
    "mystery" -> GenreVisualStyle(Color(0xFF2860B8), Color(0xFF142D5C), Icons.Filled.Search)
    "comedy" -> GenreVisualStyle(Color(0xFFD4920A), Color(0xFF7A4E04), Icons.Filled.SentimentVerySatisfied)
    "drama" -> GenreVisualStyle(Color(0xFF9C35C4), Color(0xFF4F1866), Icons.Filled.TheaterComedy)
    "crime" -> GenreVisualStyle(Color(0xFF6E5B46), Color(0xFF33291E), Icons.Filled.LocalMovies)
    "horror" -> GenreVisualStyle(Color(0xFFA81523), Color(0xFF4A0A10), Icons.Filled.Visibility)
    "romance" -> GenreVisualStyle(Color(0xFFD62B5E), Color(0xFF731433), Icons.Filled.Favorite)
    "anime" -> GenreVisualStyle(Color(0xFF1C85C9), Color(0xFF0B3C61), Icons.Filled.AutoAwesome)
    "animation" -> GenreVisualStyle(Color(0xFF2B9CB8), Color(0xFF134D61), Icons.Filled.AutoAwesome)
    "family" -> GenreVisualStyle(Color(0xFF219653), Color(0xFF0F4D2A), Icons.Filled.Favorite)
    "documentary" -> GenreVisualStyle(Color(0xFF1F8A4C), Color(0xFF0D4224), Icons.Filled.Public)
    "war" -> GenreVisualStyle(Color(0xFF5D6B53), Color(0xFF2B3325), Icons.Filled.Public)
    "western" -> GenreVisualStyle(Color(0xFFAD622D), Color(0xFF572E11), Icons.Filled.Public)
    else -> GenreVisualStyle(Color(0xFF42424D), Color(0xFF1E1E26), Icons.Filled.Movie)
}

@Composable
internal fun DiscoverFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    val pillColorSpec = tween<Color>(durationMillis = 135, easing = AppleTvEaseOut)
    val bgColor = animatedFocusColor(
        targetValue = when {
            isFocused -> Color.White
            selected -> Color.White.copy(alpha = 0.20f)
            else -> Color(0xFF0E0E12).copy(alpha = 0.68f)
        },
        animate = !isTv,
        animationSpec = pillColorSpec,
        label = "filterPillBg",
    )
    val textColor = animatedFocusColor(
        targetValue = when {
            isFocused -> Color.Black
            selected -> Color.White
            else -> Color.White.copy(alpha = 0.80f)
        },
        animate = !isTv,
        animationSpec = pillColorSpec,
        label = "filterPillFg",
    )
    val borderColor = animatedFocusColor(
        targetValue = when {
            isFocused -> Color.Transparent
            selected -> Color.White.copy(alpha = 0.34f)
            else -> Color.White.copy(alpha = 0.14f)
        },
        animate = !isTv,
        animationSpec = pillColorSpec,
        label = "filterPillBorder",
    )

    Box(
        modifier = modifier
            .height(30.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 15.dp,
                focusedScale = 1.06f,
                ringWidth = 0.dp,
            )
            .tvClickable(onClick = onClick, pressedScale = if (compact) 0.93f else 0.95f)
            .background(bgColor, PillShape)
            .border(1.dp, borderColor, PillShape)
            .padding(horizontal = if (compact) 10.dp else 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = if (compact) 11.sp else 12.sp,
            fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun DesktopSkeletonBox(
    width: Dp,
    height: Dp,
    radius: Dp,
    skeletonStyle: SkeletonStyle,
) {
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(radius))
            .skeletonFill(style = skeletonStyle, cornerRadius = radius),
    )
}

/** Shared Hero height so the loading skeleton exactly matches [AppleTvHeroBanner]. */
internal fun heroBannerHeight(isTv: Boolean, screenHeightDp: Int): Dp = if (isTv) {
    // Keep ~50% height when no Continue Watching row is blended in so the full
    // Trending Today poster row sits cleanly above the bottom TV bezel.
    (screenHeightDp * 0.50f).dp.coerceIn(262.dp, 290.dp)
} else {
    // Mobile-first taller Hero (~50% of viewport, capped at 400 dp).
    (screenHeightDp * 0.50f).dp.coerceIn(230.dp, 400.dp)
}

@Composable
internal fun HeroSkeletonBanner(
    isTv: Boolean,
    startPadding: Dp,
    endPadding: Dp,
    topBarOverlay: @Composable () -> Unit,
) {
    val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    // Match AppleTvHeroBanner's no-Continue-Watching height to avoid a layout jump on load.
    val heroHeight = heroBannerHeight(isTv = isTv, screenHeightDp = screenHeightDp)
    val bgColor = StreamFlowColors.Background
    val skeletonBrush = remember(bgColor) {
        Brush.verticalGradient(
            listOf(StreamFlowColors.SurfaceVariant, StreamFlowColors.Surface, bgColor),
        )
    }
    val skeletonStyle = rememberSkeletonStyle()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .background(skeletonBrush),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = startPadding, end = endPadding, top = if (isTv) 16.dp else 12.dp),
        ) {
            topBarOverlay()
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = startPadding, end = endPadding, bottom = if (isTv) 38.dp else 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(if (isTv) 310.dp else 220.dp)
                    .height(if (isTv) 36.dp else 28.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .skeletonFill(style = skeletonStyle, cornerRadius = 10.dp),
            )
            Box(
                modifier = Modifier
                    .width(if (isTv) 200.dp else 150.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .skeletonFill(style = skeletonStyle, cornerRadius = 7.dp),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(if (isTv) 104.dp else 88.dp)
                        .height(if (isTv) 42.dp else 38.dp)
                        .clip(HeroPlayShape)
                        .skeletonFill(style = skeletonStyle, cornerRadius = 21.dp),
                )
                CircularProgressIndicator(
                    color = Color.White.copy(alpha = 0.5f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun DiscoverSkeleton(isTv: Boolean, posterWidth: Dp) {
    val posterHeight = posterWidth * 1.5f
    val skeletonStyle = rememberSkeletonStyle()
    Column(
        modifier = Modifier.padding(horizontal = if (isTv) 66.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 18.dp else 14.dp),
    ) {
        // Keep initial loading ultra-light (1 crisp row below the Hero skeleton)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .width(if (isTv) 160.dp else 120.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .skeletonFill(style = skeletonStyle, cornerRadius = 8.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                repeat(if (isTv) 6 else 3) {
                    DesktopSkeletonBox(
                        width = posterWidth,
                        height = posterHeight,
                        radius = 14.dp,
                        skeletonStyle = skeletonStyle,
                    )
                }
            }
        }
    }
}

private val CwThumbScrim = Brush.verticalGradient(
    0f to Color.Transparent,
    0.48f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.78f),
)

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun ContinueWatchingRow(
    items: List<PlaybackProgress>,
    isTv: Boolean,
    focusRequesterForKey: (String) -> FocusRequester,
    artworkFor: (PlaybackProgress) -> String? = { null },
    onResume: (PlaybackProgress) -> Unit,
    onRemove: (PlaybackProgress) -> Unit,
    onItemFocused: (String) -> Unit = {},
) {
    val rowListState = rememberLazyListState()
    val rowScope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 10.dp)) {
        Text(
            text = "Continue Watching",
            style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
            modifier = Modifier.padding(horizontal = if (isTv) 66.dp else 16.dp),
        )
        val pivotSpec = LocalPlatformBringIntoViewSpec.current ?: LocalBringIntoViewSpec.current
        androidx.compose.runtime.CompositionLocalProvider(LocalBringIntoViewSpec provides pivotSpec) {
        LazyRow(
            state = rowListState,
            modifier = Modifier
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = if (isTv) 66.dp else 16.dp,
                end = if (isTv) 20.dp else 16.dp,
                top = if (isTv) 10.dp else 6.dp,
                bottom = if (isTv) 10.dp else 6.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 12.dp),
        ) {
            itemsIndexed(
                items = items,
                key = { _, it -> it.mediaKey },
                contentType = { _, _ -> "cw-card" },
            ) { idx, progress ->
                ContinueWatchingCard(
                    progress = progress,
                    artworkUrl = artworkFor(progress),
                    isTv = isTv,
                    modifier = Modifier
                        .focusRequester(focusRequesterForKey("cw-${progress.mediaKey}"))
                        .onFocusChanged { if (it.hasFocus) onItemFocused("cw-${progress.mediaKey}") }
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    if (idx > 0) {
                                        stepCarouselFocus(rowScope, rowListState, idx - 1) {
                                            focusRequesterForKey("cw-${items[it].mediaKey}")
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> idx >= items.lastIndex
                                else -> false
                            }
                        },
                    onResume = { onResume(progress) },
                    onRemove = { onRemove(progress) },
                )
            }
        }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    progress: PlaybackProgress,
    artworkUrl: String?,
    isTv: Boolean,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val cardWidth = if (isTv) 252.dp else 224.dp
    val density = LocalDensity.current
    val thumbWidthPx = with(density) { cardWidth.roundToPx() }.coerceAtLeast(448)
    val thumbHeightPx = (thumbWidthPx * 9) / 16
    val fraction = if (progress.durationMs > 0L) {
        (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0.04f, 1f)
    } else {
        0.15f
    }
    val imageRequest = remember(artworkUrl, context, thumbWidthPx, thumbHeightPx) {
        artworkUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .placeholderMemoryCacheKey(url)
                .size(thumbWidthPx, thumbHeightPx)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }
    val subtitle = remember(progress.isNextEpisode, progress.nextEpisodeLabel, progress.remainingMinutes, progress.positionMs, progress.displayHost) {
        when {
            progress.isNextEpisode -> "Up Next" + (progress.nextEpisodeLabel?.let { " • $it" } ?: "")
            progress.remainingMinutes > 0 -> "${formatMinutesSeconds(progress.positionMs)} • ${progress.remainingMinutes}m left"
            else -> progress.displayHost
        }
    }

    // Apple TV-style Continue Watching (matches reference 2.jpg / 3.jpg):
    // full-bleed 16:9 artwork with crisp thin progress bar, remove button on focus, and clean title/meta below.
    Column(
        modifier = modifier
            .width(cardWidth)
            .zIndex(if (isFocused) 1f else 0f)
            .onFocusChanged { isFocused = it.hasFocus }
            .tvClickable(onClick = onResume),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .tvFocusEffect(
                    focused = isFocused,
                    cornerRadius = 14.dp,
                    focusedScale = 1.09f,
                    ringWidth = 0.dp,
                    clipShape = PosterCardShape,
                )
                .background(if (isFocused) FocusedCwBrush else RestCwBrush),
        ) {
            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = progress.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.28f),
                    modifier = Modifier
                        .size(38.dp)
                        .align(Alignment.Center),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CwThumbScrim),
            )
            if (isFocused) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(24.dp)
                        .tvClickable(onClick = onRemove, pressedScale = 0.86f)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Remove from Continue Watching",
                        tint = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            if (!progress.isNextEpisode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                        .height(3.5.dp)
                        .clip(HeroDotShape)
                        .background(Color.White.copy(alpha = 0.28f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(3.5.dp)
                            .clip(HeroDotShape)
                            .background(Color.White),
                    )
                }
            } else {
                Text(
                    text = "UP NEXT",
                    color = Color.Black,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .clip(PosterBadgeShape)
                        .background(Color.White.copy(alpha = 0.94f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        Column(
            modifier = Modifier.padding(horizontal = 2.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = progress.title,
                color = if (isFocused) Color.White else StreamFlowColors.OnBackground.copy(alpha = 0.94f),
                fontSize = if (isTv) 14.sp else 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = if (isFocused) Color.White.copy(alpha = 0.78f) else StreamFlowColors.Muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun NativePosterCarousel(
    title: String,
    items: List<StreamContent>,
    isTv: Boolean,
    posterWidth: Dp,
    posterWidthPx: Int,
    posterHeightPx: Int,
    ranked: Boolean,
    firstItemFocusRequester: FocusRequester?,
    focusRequesterForKey: (String) -> FocusRequester,
    onSelectContent: (StreamContent) -> Unit,
    onItemFocused: (String) -> Unit = {},
) {
    val uniqueItems = remember(items) { items.distinctBy { it.id } }
    val rowListState = rememberLazyListState()
    val rowScope = rememberCoroutineScope()

    fun requesterFor(idx: Int): FocusRequester {
        if (idx == 0 && firstItemFocusRequester != null) return firstItemFocusRequester
        val cardKey = "$title-${uniqueItems[idx].id}"
        return focusRequesterForKey(cardKey)
    }

    Column(verticalArrangement = Arrangement.spacedBy(if (isTv) 7.dp else 9.dp)) {
        Text(
            text = title,
            style = if (isTv) StreamFlowType.sectionTitle else StreamFlowType.sectionTitleMobile,
            modifier = Modifier.padding(horizontal = if (isTv) 66.dp else 16.dp),
        )
        val pivotSpec = LocalPlatformBringIntoViewSpec.current ?: LocalBringIntoViewSpec.current
        androidx.compose.runtime.CompositionLocalProvider(LocalBringIntoViewSpec provides pivotSpec) {
        LazyRow(
            state = rowListState,
            modifier = Modifier
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = if (isTv) 66.dp else 16.dp,
                end = if (isTv) 20.dp else 16.dp,
                top = if (isTv) 16.dp else 6.dp,
                bottom = if (isTv) 16.dp else 6.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(if (isTv) 14.dp else 12.dp),
        ) {
            itemsIndexed(
                items = uniqueItems,
                key = { _, item -> "$title-${item.id}" },
                contentType = { _, _ -> "poster" },
            ) { idx, content ->
                val cardKey = "$title-${content.id}"
                val cardRequester = remember(cardKey, idx, firstItemFocusRequester) {
                    requesterFor(idx)
                }
                NativePosterCard(
                    content = content,
                    posterWidth = posterWidth,
                    posterWidthPx = posterWidthPx,
                    posterHeightPx = posterHeightPx,
                    rankNumber = if (ranked) idx + 1 else null,
                    modifier = Modifier
                        .focusRequester(cardRequester)
                        .onFocusChanged {
                            if (it.hasFocus) {
                                onItemFocused(cardKey)
                            }
                        }
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    if (idx > 0) {
                                        stepCarouselFocus(rowScope, rowListState, idx - 1, ::requesterFor)
                                        true
                                    } else {
                                        // At item 0 -> let DPAD_LEFT bubble up to open the Apple TV sidebar
                                        false
                                    }
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> idx >= uniqueItems.lastIndex
                                else -> false
                            }
                        },
                    onClick = { onSelectContent(content) },
                )
            }
        }
        }
    }
}

@Composable
internal fun NativePosterCard(
    content: StreamContent,
    posterWidth: Dp?,
    posterWidthPx: Int,
    posterHeightPx: Int,
    rankNumber: Int?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val posterUrl = content.posterUrl?.takeIf { it.isNotBlank() }
    val imageModel = remember(posterUrl, posterWidthPx, posterHeightPx) {
        posterUrl?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .memoryCacheKey(url)
                .diskCacheKey(url)
                .placeholderMemoryCacheKey(url)
                .size(posterWidthPx, posterHeightPx)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
    }
    val meta = remember(content.releaseYear, content.contentType) {
        listOfNotNull(
            content.releaseYear?.toString(),
            content.contentType.label,
        ).joinToString("  \u2022  ")
    }
    val ratingText = remember(content.rating) {
        content.rating?.takeIf { it > 0.0 }?.let { "★ ${String.format(java.util.Locale.US, "%.1f", it)}" }
    }

    Column(
        modifier = modifier
            .then(if (posterWidth != null) Modifier.width(posterWidth) else Modifier.fillMaxWidth())
            .zIndex(if (isFocused) 1f else 0f)
            .onFocusChanged { isFocused = it.isFocused }
            .tvClickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Apple TV-style borderless artwork card: pops boldly to 1.09x with zIndex lift (zero extra RAM/GPU).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(PosterAspectRatio)
                .tvFocusEffect(
                    focused = isFocused,
                    cornerRadius = 14.dp,
                    focusedScale = 1.09f,
                    ringWidth = 0.dp,
                    clipShape = PosterCardShape,
                )
                .background(StreamFlowColors.SurfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (imageModel != null) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = content.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    tint = StreamFlowColors.Muted.copy(alpha = 0.5f),
                    modifier = Modifier.size(34.dp),
                )
            }
            if (ratingText != null) {
                Text(
                    text = ratingText,
                    color = StreamFlowColors.FavoriteGold,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(RatingBadgeBg, PosterBadgeShape)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
            // Apple TV-style ranked poster (matches reference 3.jpg): hoisted gradient + rank numeral + title
            if (rankNumber != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(RankedPosterGradient),
                )
                Text(
                    text = "$rankNumber",
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 36.sp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 8.dp, top = 4.dp),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = content.title,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = content.genres.firstOrNull() ?: content.contentType.label,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (rankNumber == null) {
            Column(
                modifier = Modifier.padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = content.title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    color = StreamFlowColors.Muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}



