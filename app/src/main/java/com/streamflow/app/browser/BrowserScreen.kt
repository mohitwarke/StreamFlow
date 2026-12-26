package com.streamflow.app.browser

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text as MobileText
import androidx.compose.material3.Icon as MobileIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.Coil
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.player.NativeVideoPlayerScreen
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalDialogRow
import com.streamflow.app.ui.theme.StreamFlowColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun BrowserScreen(
    request: BrowserLaunchRequest,
    preferences: BrowserPreferences,
    isFavorite: Boolean,
    canToggleFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPageVisited: (title: String, url: String) -> Unit,
    onLookupResumePosition: suspend (pageUrl: String) -> Long = { 0L },
    onSavePlaybackProgress: (
        title: String,
        pageUrl: String,
        streamUrl: String?,
        positionMs: Long,
        durationMs: Long,
    ) -> Unit = { _, _, _, _, _ -> },
    onExitBrowser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val formFactor = LocalDeviceFormFactor.current
    val fullscreenController = LocalFullscreenVideoController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    // Incrementing sessionNonce cleanly recreates the single WebView after a renderer crash.
    var sessionNonce by remember(request.url) { mutableIntStateOf(0) }
    var isToolbarVisible by remember(request.url) { mutableStateOf(false) }
    // Embed players render inside cross-origin iframes where JS spatial nav cannot reach,
    // so start TV embed sessions directly in Pointer Mode with cursor centered on Play.
    var isPointerMode by remember(request.url) {
        mutableStateOf(formFactor == DeviceFormFactor.TV && request.isEmbedPlayer)
    }
    var webViewSize by remember { mutableStateOf(IntSize.Zero) }
    var pointerX by remember { mutableFloatStateOf(0f) }
    var pointerY by remember { mutableFloatStateOf(0f) }
    var activeNativeStream by remember { mutableStateOf<DetectedMediaStream?>(null) }
    var isPreparingNativePlayer by remember { mutableStateOf(false) }
    var nativeResumePositionMs by remember { mutableLongStateOf(request.resumePositionMs) }
    var dismissedAutoLaunchPageUrl by remember(request.url) { mutableStateOf<String?>(null) }
    var externalPickerStream by remember { mutableStateOf<DetectedMediaStream?>(null) }
    var browserNotice by remember { mutableStateOf<String?>(null) }
    var lastBackAtRootMs by remember { mutableStateOf(0L) }
    var lastBackPressMs by remember { mutableLongStateOf(0L) }
    var rapidBackCount by remember { mutableIntStateOf(0) }

    val toolbarFocusRequester = remember { FocusRequester() }
    val pageSurfaceFocusRequester = remember { FocusRequester() }
    val recoveryFocusRequester = remember { FocusRequester() }

    val engine = remember(request.url, sessionNonce) {
        WebViewEngine(
            context = context,
            formFactor = formFactor,
            preferences = preferences,
            userAgentOverride = request.preferredUserAgent,
            renderMode = request.renderMode,
            fullscreenController = fullscreenController,
            onPageVisited = onPageVisited,
        )
    }

    val browserState by engine.state.collectAsState()
    val isRecoveryVisible = browserState.renderProcessCrashed || browserState.errorMessage != null
    var hasCompletedFirstLoad by remember(request.url, sessionNonce) { mutableStateOf(false) }

    LaunchedEffect(browserState.progress, browserState.isLoading) {
        if (!browserState.isLoading || browserState.progress >= 70) {
            hasCompletedFirstLoad = true
        }
    }

    LaunchedEffect(isToolbarVisible, isPointerMode, activeNativeStream, isPreparingNativePlayer) {
        if (isToolbarVisible || isPointerMode || activeNativeStream != null || isPreparingNativePlayer) {
            engine.hideSpatialFocusRing()
        }
        if (!isPreparingNativePlayer) {
            engine.setWebViewVisible(activeNativeStream == null)
        }
    }

    LaunchedEffect(isPointerMode, webViewSize) {
        if (isPointerMode) {
            if (pointerX == 0f && pointerY == 0f && webViewSize.width > 0 && webViewSize.height > 0) {
                pointerX = webViewSize.width * 0.5f
                pointerY = webViewSize.height * 0.5f
            }
        }
    }

    val openNativePlayer: () -> Unit = {
        if (!isPreparingNativePlayer && activeNativeStream == null) {
            engine.resolveActiveVideoStream { stream ->
                if (stream == null) {
                    browserNotice = "No direct HLS/DASH/MP4 stream detected yet. Press Play inside the video, or this embed uses protected/obfuscated playback (use WebView fullscreen)."
                } else {
                    val activePageUrl = browserState.currentUrl.ifBlank { request.url }
                    isPreparingNativePlayer = true
                    isToolbarVisible = false
                    isPointerMode = false
                    // Tear down web <video> + embedded player <iframe>s FIRST so Chromium releases its
                    // hardware MediaCodec and RAM before ExoPlayer starts (prevents stalls/crashes on 2 GB TVs).
                    engine.suspendWebMediaForNativePlayer {
                        scope.launch {
                            val savedMs = onLookupResumePosition(activePageUrl)
                            val sameAsLaunchUrl = activePageUrl.trimEnd('/') == request.url.trimEnd('/')
                            nativeResumePositionMs = when {
                                savedMs > 0L -> savedMs
                                sameAsLaunchUrl -> request.resumePositionMs
                                else -> 0L
                            }
                            delay(150L)
                            isPreparingNativePlayer = false
                            activeNativeStream = stream
                        }
                    }
                }
            }
        }
    }

    // Automatically hand off detected video streams to Native Media3 ExoPlayer when enabled,
    // with loop protection so pressing Back from Native Player returns cleanly to the website.
    LaunchedEffect(
        browserState.detectedMediaStream?.url,
        preferences.autoLaunchNativePlayer,
        isPointerMode,
    ) {
        val stream = browserState.detectedMediaStream ?: return@LaunchedEffect
        if (!preferences.autoLaunchNativePlayer || activeNativeStream != null || isPreparingNativePlayer || isPointerMode) {
            return@LaunchedEffect
        }
        val activePageUrl = browserState.currentUrl.ifBlank { request.url }
        if (dismissedAutoLaunchPageUrl == activePageUrl) return@LaunchedEffect

        // Short settle delay so master playlist/subtitles arrive without letting web player buffer heavily
        delay(250L)
        if (activeNativeStream == null && !isPreparingNativePlayer && !isPointerMode && dismissedAutoLaunchPageUrl != activePageUrl) {
            openNativePlayer()
        }
    }

    val openExternalPlayerPicker: () -> Unit = {
        engine.resolveActiveVideoStream { stream ->
            if (stream == null) {
                browserNotice = "Start playing a non-DRM video first, or this site uses protected playback."
            } else {
                isToolbarVisible = false
                externalPickerStream = stream
            }
        }
    }

    LaunchedEffect(browserNotice) {
        if (browserNotice != null) {
            delay(2_800L)
            browserNotice = null
        }
    }

    LaunchedEffect(engine, request.url) {
        // Free Coil's in-memory favicon cache before loading heavy web video on 2 GB RAM TVs.
        Coil.imageLoader(context).memoryCache?.clear()
        engine.loadUrl(request.url)
    }

    LaunchedEffect(isToolbarVisible, isRecoveryVisible, activeNativeStream, externalPickerStream) {
        if (activeNativeStream != null || externalPickerStream != null) return@LaunchedEffect
        when {
            isRecoveryVisible -> {
                runCatching { recoveryFocusRequester.requestFocus() }
            }
            isToolbarVisible -> {
                runCatching { toolbarFocusRequester.requestFocus() }
            }
            else -> {
                runCatching { pageSurfaceFocusRequester.requestFocus() }
            }
        }
    }

    DisposableEffect(lifecycleOwner, engine, fullscreenController) {
        fullscreenController?.setMediaKeyHandler { action ->
            engine.dispatchMediaAction(action)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> engine.onPause()
                Lifecycle.Event.ON_RESUME -> {
                    if (activeNativeStream == null) engine.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            fullscreenController?.setMediaKeyHandler(null)
            lifecycleOwner.lifecycle.removeObserver(observer)
            engine.destroy()
        }
    }

    // Predictable Back hierarchy: Close Dialog -> Exit Fullscreen -> Hide Toolbar ->
    // Embed Direct Exit / Exit Pointer -> Rapid 3-Back Escape Hatch -> Smart Site Back -> Double-Back Home
    BackHandler(enabled = activeNativeStream == null) {
        val now = System.currentTimeMillis()
        if (now - lastBackPressMs <= 1_200L) {
            rapidBackCount++
        } else {
            rapidBackCount = 1
        }
        lastBackPressMs = now

        when {
            externalPickerStream != null -> externalPickerStream = null
            browserState.isFullscreenVideo -> engine.exitFullscreen()
            isToolbarVisible -> isToolbarVisible = false
            browserState.renderProcessCrashed -> onExitBrowser()
            // On embed players, pressing Back should return straight to the movie details screen.
            request.isEmbedPlayer -> onExitBrowser()
            isPointerMode -> isPointerMode = false
            // Universal escape hatch: 3 rapid Back presses always exit even on redirect loops.
            rapidBackCount >= 3 -> onExitBrowser()
            else -> {
                engine.goBackSmart(request.url) {
                    if (now - lastBackAtRootMs <= 2_500L) {
                        onExitBrowser()
                    } else {
                        lastBackAtRootMs = now
                        browserNotice = "Press Back again to return to StreamFlow Home"
                    }
                }
            }
        }
    }

    val movePointer: (dx: Float, dy: Float) -> Unit = { dx, dy ->
        val w = webViewSize.width.coerceAtLeast(1).toFloat()
        val h = webViewSize.height.coerceAtLeast(1).toFloat()
        val nextX = (pointerX + dx).coerceIn(16f, w - 16f)
        val nextY = (pointerY + dy).coerceIn(16f, h - 16f)
        pointerX = nextX
        pointerY = nextY
        if (dy > 0 && nextY >= h - 64f) {
            engine.scrollWebViewBy(0, 140)
        } else if (dy < 0 && nextY <= 64f) {
            engine.scrollWebViewBy(0, -140)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(StreamFlowColors.Background)
            .onPreviewKeyEvent { keyEvent ->
                if (activeNativeStream != null || externalPickerStream != null) {
                    return@onPreviewKeyEvent false
                }
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val pointerStep = 36f
                when (keyEvent.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_MENU -> {
                        if (!browserState.isFullscreenVideo) {
                            isToolbarVisible = !isToolbarVisible
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        engine.dispatchMediaAction(MediaKeyAction.PLAY_PAUSE)
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        engine.dispatchMediaAction(MediaKeyAction.FAST_FORWARD)
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        engine.dispatchMediaAction(MediaKeyAction.REWIND)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (formFactor == DeviceFormFactor.TV && isPointerMode && !isToolbarVisible) {
                            movePointer(0f, -pointerStep)
                            true
                        } else if (formFactor == DeviceFormFactor.TV && !isToolbarVisible && !browserState.isFullscreenVideo && !isRecoveryVisible) {
                            engine.navigateSpatial(SpatialDirection.UP) {
                                isToolbarVisible = true
                            }
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (formFactor == DeviceFormFactor.TV && isToolbarVisible) {
                            isToolbarVisible = false
                            true
                        } else if (formFactor == DeviceFormFactor.TV && isPointerMode && !isToolbarVisible) {
                            movePointer(0f, pointerStep)
                            true
                        } else if (formFactor == DeviceFormFactor.TV && !isToolbarVisible && !browserState.isFullscreenVideo && !isRecoveryVisible) {
                            engine.navigateSpatial(SpatialDirection.DOWN)
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (formFactor == DeviceFormFactor.TV && isPointerMode && !isToolbarVisible) {
                            movePointer(-pointerStep, 0f)
                            true
                        } else if (formFactor == DeviceFormFactor.TV && !isToolbarVisible && !browserState.isFullscreenVideo && !isRecoveryVisible) {
                            engine.navigateSpatial(SpatialDirection.LEFT)
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (formFactor == DeviceFormFactor.TV && isPointerMode && !isToolbarVisible) {
                            movePointer(pointerStep, 0f)
                            true
                        } else if (formFactor == DeviceFormFactor.TV && !isToolbarVisible && !browserState.isFullscreenVideo && !isRecoveryVisible) {
                            engine.navigateSpatial(SpatialDirection.RIGHT)
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (formFactor == DeviceFormFactor.TV && isPointerMode && !isToolbarVisible) {
                            engine.dispatchNativeTap(pointerX, pointerY)
                            true
                        } else if (formFactor == DeviceFormFactor.TV && !isToolbarVisible && !browserState.isFullscreenVideo && !isRecoveryVisible) {
                            engine.activateFocusedElement()
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            },
    ) {
        if (!browserState.renderProcessCrashed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (formFactor == DeviceFormFactor.MOBILE && !browserState.isFullscreenVideo) {
                            Modifier
                                .statusBarsPadding()
                                .navigationBarsPadding()
                        } else {
                            Modifier
                        },
                    )
                    .onSizeChanged { webViewSize = it }
                    .focusRequester(pageSurfaceFocusRequester)
                    .focusable(),
            ) {
                AndroidView(
                    factory = { engine.webView },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        if (formFactor == DeviceFormFactor.TV && isPointerMode && !browserState.isFullscreenVideo && activeNativeStream == null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(pointerX, pointerY)
                drawCircle(
                    color = Color.Black.copy(alpha = 0.55f),
                    radius = 16.dp.toPx(),
                    center = center,
                )
                drawCircle(
                    color = StreamFlowColors.Primary,
                    radius = 14.dp.toPx(),
                    center = center,
                    style = Stroke(width = 3.dp.toPx()),
                )
                drawCircle(
                    color = Color.White,
                    radius = 4.dp.toPx(),
                    center = center,
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp)
                    .background(StreamFlowColors.Surface.copy(alpha = 0.90f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "Pointer Mode  •  D-pad to move  •  OK to click Cloudflare / menus  •  Back to exit",
                    color = StreamFlowColors.OnBackground,
                    fontSize = 13.sp,
                )
            }
        }

        if (!hasCompletedFirstLoad && browserState.isLoading && !isRecoveryVisible && !browserState.isFullscreenVideo) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(StreamFlowColors.Background),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = request.title,
                        color = StreamFlowColors.OnBackground,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Loading ${UrlValidator.extractDisplayHost(request.url)}…",
                        color = StreamFlowColors.Muted,
                        fontSize = 14.sp,
                    )
                    LinearProgressIndicator(
                        progress = { (browserState.progress / 100f).coerceIn(0.1f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth(0.35f)
                            .height(4.dp),
                        color = StreamFlowColors.Primary,
                        trackColor = StreamFlowColors.SurfaceVariant,
                    )
                }
            }
        }

        if (browserState.isLoading && !browserState.renderProcessCrashed && !browserState.isFullscreenVideo) {
            LinearProgressIndicator(
                progress = { (browserState.progress / 100f).coerceIn(0.05f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (formFactor == DeviceFormFactor.MOBILE) Modifier.statusBarsPadding() else Modifier)
                    .height(3.dp)
                    .align(Alignment.TopCenter),
                color = StreamFlowColors.Primary,
                trackColor = StreamFlowColors.Surface,
            )
        }

        if (formFactor == DeviceFormFactor.MOBILE && isToolbarVisible && !browserState.isFullscreenVideo) {
            MobileBrowserToolbar(
                title = browserState.pageTitle.ifBlank { request.title },
                host = UrlValidator.extractDisplayHost(browserState.currentUrl.ifBlank { request.url }),
                canGoBack = browserState.canGoBack,
                canGoForward = browserState.canGoForward,
                isFavorite = isFavorite,
                canToggleFavorite = canToggleFavorite,
                hasDetectedStream = browserState.detectedMediaStream != null,
                onBack = {
                    engine.goBack()
                    isToolbarVisible = false
                },
                onForward = {
                    engine.goForward()
                    isToolbarVisible = false
                },
                onReload = {
                    engine.reload()
                    isToolbarVisible = false
                },
                onOpenNativePlayer = openNativePlayer,
                onOpenExternalPlayer = openExternalPlayerPicker,
                onToggleFavorite = onToggleFavorite,
                onHome = onExitBrowser,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }

        if (formFactor == DeviceFormFactor.MOBILE && !isToolbarVisible && !browserState.isFullscreenVideo && !isRecoveryVisible && activeNativeStream == null) {
            val streamReady = browserState.detectedMediaStream != null
            SmallFloatingActionButton(
                onClick = { isToolbarVisible = true },
                containerColor = if (streamReady) {
                    StreamFlowColors.Primary.copy(alpha = 0.90f)
                } else {
                    StreamFlowColors.Surface.copy(alpha = 0.78f)
                },
                contentColor = if (streamReady) StreamFlowColors.OnPrimary else StreamFlowColors.OnSurface,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(12.dp),
            ) {
                MobileIcon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "Toggle browser controls",
                )
            }
        }

        if (formFactor == DeviceFormFactor.TV && isToolbarVisible && !browserState.isFullscreenVideo && activeNativeStream == null) {
            TvBrowserOverlayToolbar(
                title = browserState.pageTitle.ifBlank { request.title },
                host = UrlValidator.extractDisplayHost(browserState.currentUrl.ifBlank { request.url }),
                canGoBack = browserState.canGoBack,
                canGoForward = browserState.canGoForward,
                isFavorite = isFavorite,
                canToggleFavorite = canToggleFavorite,
                isPointerMode = isPointerMode,
                hasDetectedStream = browserState.detectedMediaStream != null,
                onBack = {
                    engine.goBack()
                    isToolbarVisible = false
                },
                onForward = {
                    engine.goForward()
                    isToolbarVisible = false
                },
                onReload = {
                    engine.reload()
                    isToolbarVisible = false
                },
                onTogglePointerMode = {
                    isPointerMode = !isPointerMode
                    isToolbarVisible = false
                },
                onOpenNativePlayer = openNativePlayer,
                onOpenExternalPlayer = openExternalPlayerPicker,
                onToggleFavorite = onToggleFavorite,
                onHome = onExitBrowser,
                initialFocusRequester = toolbarFocusRequester,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }

        if (browserState.renderProcessCrashed) {
            BrowserRecoveryOverlay(
                title = "Web Page Closed to Free Memory",
                message = "Android closed the web renderer under memory pressure. Reload to continue watching.",
                primaryLabel = "Reload Page",
                onPrimaryClick = { sessionNonce++ },
                onHomeClick = onExitBrowser,
                primaryFocusRequester = recoveryFocusRequester,
            )
        } else if (browserState.errorMessage != null) {
            BrowserRecoveryOverlay(
                title = "Could Not Load Website",
                message = browserState.errorMessage.orEmpty(),
                primaryLabel = "Retry",
                onPrimaryClick = { engine.reload() },
                onHomeClick = onExitBrowser,
                primaryFocusRequester = recoveryFocusRequester,
            )
        }

        if (isPreparingNativePlayer && activeNativeStream == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Opening StreamFlow Native Player…",
                        color = StreamFlowColors.OnBackground,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Freeing web player memory for smooth playback",
                        color = StreamFlowColors.Muted,
                        fontSize = 13.sp,
                    )
                }
            }
        }

        activeNativeStream?.let { stream ->
            val currentTitle = browserState.pageTitle.ifBlank { request.title }
            val currentPageUrl = browserState.currentUrl.ifBlank { request.url }
            NativeVideoPlayerScreen(
                title = currentTitle,
                stream = stream,
                preferences = preferences,
                initialPositionMs = nativeResumePositionMs,
                onProgressSaved = { positionMs, durationMs ->
                    onSavePlaybackProgress(
                        currentTitle,
                        currentPageUrl,
                        stream.url,
                        positionMs,
                        durationMs,
                    )
                },
                onOpenExternalPicker = { externalPickerStream = stream },
                onFallbackToWebPlayer = {
                    dismissedAutoLaunchPageUrl = currentPageUrl
                    activeNativeStream = null
                    engine.resumeFromNativePlayer(restoreEmbeddedPlayers = true)
                },
                onClose = {
                    dismissedAutoLaunchPageUrl = currentPageUrl
                    activeNativeStream = null
                    // Stop all web media permanently so the web player does not reappear
                    // when the native player is closed. The site page stays visible but
                    // with no active <video>/<iframe> content.
                    engine.stopWebMediaPermanently()
                    engine.resumeFromNativePlayer(restoreEmbeddedPlayers = false)
                },
            )
        }

        browserNotice?.let { notice ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp, start = 24.dp, end = 24.dp)
                    .background(StreamFlowColors.SurfaceVariant, RoundedCornerShape(10.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    text = notice,
                    color = StreamFlowColors.OnBackground,
                    fontSize = 14.sp,
                )
            }
        }
    }

    externalPickerStream?.let { stream ->
        val installedPlayers = remember(context) { ExternalPlayerLauncher.queryInstalledPlayers(context) }
        ExternalPlayerPickerDialog(
            players = installedPlayers,
            onSelectPlayer = { player ->
                externalPickerStream = null
                val launched = ExternalPlayerLauncher.launch(
                    context = context,
                    stream = stream,
                    title = browserState.pageTitle.ifBlank { request.title },
                    targetPlayer = player,
                )
                if (launched) {
                    engine.onPause()
                } else {
                    browserNotice = "Could not launch ${player?.label ?: "external player"}."
                }
            },
            onDismiss = { externalPickerStream = null },
        )
    }
}

@Composable
private fun MobileBrowserToolbar(
    title: String,
    host: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    isFavorite: Boolean,
    canToggleFavorite: Boolean,
    hasDetectedStream: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onOpenNativePlayer: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onToggleFavorite: () -> Unit,
    onHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(StreamFlowColors.Surface.copy(alpha = 0.96f))
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, enabled = canGoBack) {
            MobileIcon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = if (canGoBack) StreamFlowColors.OnSurface else StreamFlowColors.Muted.copy(alpha = 0.4f),
            )
        }
        IconButton(onClick = onForward, enabled = canGoForward) {
            MobileIcon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Forward",
                tint = if (canGoForward) StreamFlowColors.OnSurface else StreamFlowColors.Muted.copy(alpha = 0.4f),
            )
        }
        IconButton(onClick = onReload) {
            MobileIcon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = "Reload",
                tint = StreamFlowColors.OnSurface,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp),
        ) {
            MobileText(
                text = title,
                color = StreamFlowColors.OnBackground,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MobileText(
                text = host,
                color = StreamFlowColors.Muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onOpenNativePlayer) {
            MobileIcon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "Play in StreamFlow Native Player",
                tint = if (hasDetectedStream) StreamFlowColors.Primary else StreamFlowColors.OnSurface,
            )
        }
        IconButton(onClick = onOpenExternalPlayer) {
            MobileIcon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = "Choose External Video Player",
                tint = StreamFlowColors.OnSurface,
            )
        }
        if (canToggleFavorite) {
            IconButton(onClick = onToggleFavorite) {
                MobileIcon(
                    imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (isFavorite) "Remove Favorite" else "Add Favorite",
                    tint = if (isFavorite) StreamFlowColors.FavoriteGold else StreamFlowColors.OnSurface,
                )
            }
        }
        IconButton(onClick = onHome) {
            MobileIcon(
                imageVector = Icons.Filled.Home,
                contentDescription = "Home",
                tint = StreamFlowColors.Primary,
            )
        }
    }
}

@Composable
private fun TvBrowserOverlayToolbar(
    title: String,
    host: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    isFavorite: Boolean,
    canToggleFavorite: Boolean,
    isPointerMode: Boolean,
    hasDetectedStream: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onTogglePointerMode: () -> Unit,
    onOpenNativePlayer: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onToggleFavorite: () -> Unit,
    onHome: () -> Unit,
    initialFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(StreamFlowColors.Surface.copy(alpha = 0.96f))
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TvToolbarIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
            enabled = canGoBack,
            onClick = onBack,
        )
        TvToolbarIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = "Forward",
            enabled = canGoForward,
            onClick = onForward,
        )
        TvToolbarIconButton(
            icon = Icons.Filled.Refresh,
            contentDescription = "Reload",
            enabled = true,
            onClick = onReload,
            modifier = Modifier.focusRequester(initialFocusRequester),
        )
        TvToolbarIconButton(
            icon = Icons.Filled.TouchApp,
            contentDescription = if (isPointerMode) "Exit Pointer Mode" else "Pointer Mode (Cloudflare / Menus)",
            enabled = true,
            tintHighlighted = isPointerMode,
            onClick = onTogglePointerMode,
        )
        TvToolbarIconButton(
            icon = Icons.Filled.PlayArrow,
            contentDescription = "Play in Native ExoPlayer",
            enabled = true,
            tintHighlighted = hasDetectedStream,
            onClick = onOpenNativePlayer,
        )
        TvToolbarIconButton(
            icon = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = "Choose External Video Player",
            enabled = true,
            onClick = onOpenExternalPlayer,
        )
        if (canToggleFavorite) {
            TvToolbarIconButton(
                icon = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = if (isFavorite) "Remove Favorite" else "Add Favorite",
                enabled = true,
                tintHighlighted = isFavorite,
                onClick = onToggleFavorite,
            )
        }
        TvToolbarIconButton(
            icon = Icons.Filled.Home,
            contentDescription = "Home",
            enabled = true,
            onClick = onHome,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                color = StreamFlowColors.OnBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (hasDetectedStream) {
                    "$host  •  Stream ready! Click ▶ for Native Player or 👆 for Pointer Mode"
                } else {
                    "$host  •  👆 Pointer Mode for Cloudflare/menus  •  Down or Back to close"
                },
                color = StreamFlowColors.Muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ExternalPlayerPickerDialog(
    players: List<InstalledVideoPlayer>,
    onSelectPlayer: (InstalledVideoPlayer?) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 460.dp)
                .padding(horizontal = 16.dp)
                .background(StreamFlowColors.Surface, RoundedCornerShape(16.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Open Stream With",
                color = StreamFlowColors.OnBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Tip: Use StreamFlow's Native Player (▶) for sites that require browser cookies.",
                color = StreamFlowColors.Muted,
                fontSize = 12.sp,
            )

            players.forEachIndexed { index, player ->
                UniversalDialogRow(
                    title = player.label,
                    subtitle = player.packageName,
                    onClick = { onSelectPlayer(player) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                )
            }

            UniversalDialogRow(
                title = "Other Video App (System Chooser)",
                onClick = { onSelectPlayer(null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (players.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier),
            )
        }
    }
}

@Composable
private fun TvToolbarIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tintHighlighted: Boolean = false,
) {
    Surface(
        onClick = { if (enabled) onClick() },
        modifier = modifier.size(44.dp),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = StreamFlowColors.Background,
            focusedContainerColor = StreamFlowColors.Primary,
            contentColor = when {
                !enabled -> StreamFlowColors.Muted.copy(alpha = 0.4f)
                tintHighlighted -> StreamFlowColors.FavoriteGold
                else -> StreamFlowColors.OnSurface
            },
            focusedContentColor = StreamFlowColors.OnPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, StreamFlowColors.CardBorder),
                shape = RoundedCornerShape(10.dp),
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, StreamFlowColors.FocusBorder),
                shape = RoundedCornerShape(10.dp),
            ),
        ),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun BrowserRecoveryOverlay(
    title: String,
    message: String,
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    onHomeClick: () -> Unit,
    primaryFocusRequester: FocusRequester,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamFlowColors.Background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .background(StreamFlowColors.Surface, RoundedCornerShape(18.dp))
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                color = StreamFlowColors.OnBackground,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = message,
                color = StreamFlowColors.Muted,
                fontSize = 15.sp,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                UniversalActionButton(
                    label = primaryLabel,
                    isPrimary = true,
                    onClick = onPrimaryClick,
                    modifier = Modifier.focusRequester(primaryFocusRequester),
                )
                UniversalActionButton(
                    label = "Return Home",
                    isPrimary = false,
                    onClick = onHomeClick,
                )
            }
        }
    }
}
