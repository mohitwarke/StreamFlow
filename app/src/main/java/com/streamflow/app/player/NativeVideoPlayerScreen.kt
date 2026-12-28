package com.streamflow.app.player

import android.app.Activity
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.browser.ExternalPlayerLauncher
import com.streamflow.app.browser.InstalledVideoPlayer
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.playback.PlaybackDecisionState
import com.streamflow.app.playback.SourceHealthProbe
import com.streamflow.app.ui.components.ExternalPlayerPickerDialog
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalDialogRow
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.components.UniversalRepeatableIconButton
import com.streamflow.app.ui.theme.StreamFlowColors
import kotlinx.coroutines.delay
import kotlin.math.abs

private enum class TrackDialogType {
    QUALITY,
    AUDIO,
    SOURCES,
    SUBTITLES,
    SPEED,
}

private val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@Composable
fun NativeVideoPlayerScreen(
    title: String,
    stream: DetectedMediaStream,
    preferences: BrowserPreferences,
    modifier: Modifier = Modifier,
    initialPositionMs: Long = 0L,
    candidates: List<ResolvedStreamCandidate> = emptyList(),
    initialCandidateIndex: Int = 0,
    onCandidateFailed: (ResolvedStreamCandidate) -> Unit = { SourceHealthProbe.markFailed(it.url) },
    onProgressSaved: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onFallbackToWebPlayer: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val formFactor = LocalDeviceFormFactor.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    var activeCandidateIndex by remember(stream.url, candidates) {
        mutableIntStateOf(initialCandidateIndex.coerceIn(0, (candidates.size - 1).coerceAtLeast(0)))
    }
    val failedCandidateUrls = remember(stream.url, candidates) { mutableStateListOf<String>() }
    var resumePositionOverrideMs by remember(stream.url, candidates) {
        mutableLongStateOf(initialPositionMs.coerceAtLeast(0L))
    }

    val activeCandidate = candidates.getOrNull(activeCandidateIndex)
    val activeStream = remember(activeCandidate, stream) {
        if (activeCandidate == null) {
            stream
        } else {
            DetectedMediaStream(
                url = activeCandidate.url,
                refererUrl = activeCandidate.refererUrl,
                originUrl = activeCandidate.originUrl,
                cookieHeader = activeCandidate.cookieHeader,
                userAgent = activeCandidate.userAgent ?: stream.userAgent,
                extraHeaders = activeCandidate.extraHeaders,
                subtitleTracks = activeCandidate.subtitleTracks,
                mimeType = activeCandidate.mimeType,
            )
        }
    }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var controlsVisible by remember { mutableStateOf(true) }
    var seekHudText by remember {
        mutableStateOf(
            if (initialPositionMs >= RESUME_POSITION_THRESHOLD_MS) {
                "Resumed at ${formatMs(initialPositionMs)}"
            } else {
                null
            },
        )
    }
    var activeTrackDialog by remember { mutableStateOf<TrackDialogType?>(null) }
    var aspectIndex by remember { mutableIntStateOf(0) }
    var interactionNonce by remember { mutableLongStateOf(0L) }

    val activeAspect = NativeAspectMode.entries[aspectIndex % NativeAspectMode.entries.size]

    var controller by remember(activeStream.url) { mutableStateOf<NativePlaybackController?>(null) }
    var currentPosMs by remember(activeStream.url) { mutableLongStateOf(resumePositionOverrideMs.coerceAtLeast(0L)) }
    var durationMs by remember(activeStream.url) { mutableLongStateOf(0L) }
    var showExternalPicker by remember(activeStream.url) { mutableStateOf(false) }
    var externalLaunchError by remember(activeStream.url) { mutableStateOf<String?>(null) }

    val installedExternalPlayers = remember(context) {
        ExternalPlayerLauncher.queryInstalledPlayers(context)
    }
    val preferredExternalPlayer = remember(installedExternalPlayers) {
        ExternalPlayerLauncher.selectPreferredPlayer(installedExternalPlayers)
    }

    val currentOnProgressSaved by rememberUpdatedState(onProgressSaved)
    val currentAspectMode by rememberUpdatedState(activeAspect)

    val surfaceFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }

    DisposableEffect(activeStream.url, lifecycleOwner) {
        val created: NativePlaybackController = Media3PlaybackController(
            context = context,
            stream = activeStream,
            preferences = preferences,
            initialPositionMs = resumePositionOverrideMs.coerceAtLeast(0L),
        )
        created.setAspectMode(currentAspectMode)
        controller = created
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                currentOnProgressSaved(created.currentPositionMs(), created.durationMs())
                created.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            val pos = created.currentPositionMs()
            val dur = created.durationMs()
            if (pos > 0L) resumePositionOverrideMs = pos
            currentOnProgressSaved(pos, dur)
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            created.release()
        }
    }

    fun openExternalPicker() {
        controller?.pause()
        externalLaunchError = null
        showExternalPicker = true
    }

    fun launchExternal(player: InstalledVideoPlayer?) {
        controller?.pause()
        showExternalPicker = false
        var launched = ExternalPlayerLauncher.launch(context, activeStream, title, player)
        if (!launched && player != null) {
            launched = ExternalPlayerLauncher.launch(context, activeStream, title, null)
        }
        if (launched) {
            externalLaunchError = null
        } else {
            externalLaunchError = "Could not launch an external player."
            seekHudText = externalLaunchError
        }
    }

    val playbackState = controller?.state?.collectAsState()?.value ?: NativePlayerState()
    val isPlaying = playbackState.isPlaying
    val isBuffering = playbackState.isBuffering
    val errorMessage = playbackState.errorMessage
    val errorDecisionState = playbackState.errorDecisionState
    val compatibilityNotice = playbackState.compatibilityNotice
    val selectedQualityLabel = playbackState.selectedVideoLabel
    val selectedAudioLabel = playbackState.selectedAudioLabel
    val selectedSubtitleLabel = playbackState.selectedSubtitleLabel
    val playbackSpeed = playbackState.playbackSpeed

    // Mark active candidate healthy once playback actually starts, or auto-failover if a server errors out.
    LaunchedEffect(activeStream.url, isPlaying, isBuffering, errorMessage) {
        val current = activeCandidate ?: return@LaunchedEffect
        if (errorMessage == null && !isBuffering && isPlaying) {
            SourceHealthProbe.markHealthy(current.url)
        } else if (errorMessage != null) {
            if (current.url !in failedCandidateUrls) {
                failedCandidateUrls.add(current.url)
                onCandidateFailed(current)
            }
            val nextIdx = candidates.indices.firstOrNull { idx ->
                idx != activeCandidateIndex && candidates[idx].url !in failedCandidateUrls
            }
            if (nextIdx != null) {
                val next = candidates[nextIdx]
                seekHudText = "Switching server: ${next.sourceName} (${nextIdx + 1}/${candidates.size})…"
                activeCandidateIndex = nextIdx
            }
        }
    }

    // Immersive fullscreen + keep screen awake while native player is active
    DisposableEffect(activity) {
        val window = activity?.window
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Periodically persist playback progress every 10s without triggering UI recomposition.
    LaunchedEffect(controller, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            delay(10_000L)
            val active = controller ?: return@LaunchedEffect
            currentOnProgressSaved(active.currentPositionMs(), active.durationMs())
        }
    }

    // Only poll playback time while controls are visible so idle playback does 0 Compose recompositions/sec.
    LaunchedEffect(controller, controlsVisible, isScrubbing) {
        if (!controlsVisible || isScrubbing) return@LaunchedEffect
        while (true) {
            val active = controller ?: return@LaunchedEffect
            currentPosMs = active.currentPositionMs()
            val dur = active.durationMs()
            if (dur > 0) durationMs = dur
            delay(500L)
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, interactionNonce, activeTrackDialog, isScrubbing, errorMessage) {
        if (controlsVisible && isPlaying && !isScrubbing && activeTrackDialog == null && errorMessage == null) {
            delay(4_500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(seekHudText) {
        if (seekHudText != null) {
            delay(1_400L)
            seekHudText = null
        }
    }

    LaunchedEffect(controlsVisible, activeTrackDialog) {
        if (activeTrackDialog == null) {
            if (controlsVisible) {
                runCatching { playPauseFocusRequester.requestFocus() }
            } else {
                runCatching { surfaceFocusRequester.requestFocus() }
            }
        }
    }

    fun seekBy(deltaMs: Long) {
        val active = controller ?: return
        val dur = active.durationMs().takeIf { it > 0 } ?: durationMs
        val target = (active.currentPositionMs() + deltaMs)
            .coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE)
        active.seekTo(target)
        currentPosMs = target
        val arrow = if (deltaMs > 0) "⏩ +${deltaMs / 1000}s" else "⏪ ${deltaMs / 1000}s"
        val durSuffix = if (dur > 0) " / ${formatMs(dur)}" else ""
        seekHudText = "$arrow   ${formatMs(target)}$durSuffix"
        interactionNonce++
    }

    fun togglePlayPause() {
        val active = controller ?: return
        if (playbackState.isPlaying) {
            active.pause()
            seekHudText = "⏸  ${formatMs(active.currentPositionMs())}"
        } else {
            active.play()
            seekHudText = "▶  ${formatMs(active.currentPositionMs())}"
        }
        interactionNonce++
    }

    BackHandler {
        when {
            activeTrackDialog != null -> activeTrackDialog = null
            controlsVisible && errorMessage == null -> controlsVisible = false
            else -> onClose()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(surfaceFocusRequester)
            .focusable()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        controlsVisible = !controlsVisible
                        interactionNonce++
                    },
                    onDoubleTap = { offset ->
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        when {
                            offset.x < width * 0.4f -> seekBy(-10_000L)
                            offset.x > width * 0.6f -> seekBy(10_000L)
                            else -> togglePlayPause()
                        }
                    },
                )
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || activeTrackDialog != null) {
                    return@onPreviewKeyEvent false
                }
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        togglePlayPause()
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        seekBy(10_000L)
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        seekBy(-10_000L)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!controlsVisible) {
                            seekBy(10_000L)
                            true
                        } else {
                            interactionNonce++
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!controlsVisible) {
                            seekBy(-10_000L)
                            true
                        } else {
                            interactionNonce++
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (!controlsVisible) {
                            togglePlayPause()
                            true
                        } else {
                            interactionNonce++
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU -> {
                        if (!controlsVisible) {
                            controlsVisible = true
                            interactionNonce++
                            true
                        } else {
                            interactionNonce++
                            false
                        }
                    }
                    else -> false
                }
            },
    ) {
        val activeController = controller
        if (activeController != null) {
            key(activeController) {
                AndroidView(
                    factory = { ctx -> activeController.createView(ctx) },
                    update = { view -> activeController.updateView(view) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        if (isBuffering && errorMessage == null) {
            CircularProgressIndicator(
                color = StreamFlowColors.Primary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(48.dp),
            )
        }

        seekHudText?.let { hud ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.84f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 22.dp, vertical = 12.dp),
            ) {
                Text(
                    text = hud,
                    color = StreamFlowColors.OnBackground,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        if (controlsVisible && errorMessage == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top title bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    UniversalIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Return to website",
                        onClick = onClose,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = StreamFlowColors.OnBackground,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val serverPart = activeCandidate?.let { "${it.sourceName} • " }.orEmpty()
                        val audioCountSuffix = if (playbackState.audioTracks.size > 1) {
                            " (${playbackState.audioTracks.size})"
                        } else {
                            ""
                        }
                        Text(
                            text = "${serverPart}Quality: $selectedQualityLabel • Audio: $selectedAudioLabel$audioCountSuffix • CC: $selectedSubtitleLabel • ${formatSpeed(playbackSpeed)}",
                            color = StreamFlowColors.Muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Bottom scrubber + transport + scrollable settings chips (never overflows on phone or TV)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.84f))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val displayedMs = if (isScrubbing && durationMs > 0L) {
                        (scrubFraction * durationMs).toLong()
                    } else {
                        currentPosMs
                    }
                    val sliderFraction = if (isScrubbing) {
                        scrubFraction
                    } else if (durationMs > 0L) {
                        (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(text = formatMs(displayedMs), color = StreamFlowColors.OnBackground, fontSize = 12.sp)
                        Text(
                            text = if (durationMs > 0L) formatMs(durationMs) else "LIVE",
                            color = StreamFlowColors.Muted,
                            fontSize = 12.sp,
                        )
                    }

                    Slider(
                        value = sliderFraction,
                        onValueChange = { fraction ->
                            if (durationMs > 0L) {
                                isScrubbing = true
                                scrubFraction = fraction
                                interactionNonce++
                            }
                        },
                        onValueChangeFinished = {
                            if (durationMs > 0L) {
                                val target = (scrubFraction * durationMs).toLong()
                                controller?.seekTo(target)
                                currentPosMs = target
                            }
                            isScrubbing = false
                            interactionNonce++
                        },
                        enabled = durationMs > 0L,
                        colors = SliderDefaults.colors(
                            thumbColor = StreamFlowColors.Primary,
                            activeTrackColor = StreamFlowColors.Primary,
                            inactiveTrackColor = StreamFlowColors.SurfaceVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusProperties { canFocus = formFactor != DeviceFormFactor.TV },
                    )

                    // Row 1: Primary transport controls (hold -30s / -10s / +10s / +30s to seek continuously)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UniversalRepeatableIconButton(
                            icon = Icons.Filled.Replay30,
                            contentDescription = "Rewind 30s (hold to seek)",
                            onStep = { seekBy(-30_000L) },
                        )
                        UniversalRepeatableIconButton(
                            icon = Icons.Filled.Replay10,
                            contentDescription = "Rewind 10s (hold to seek)",
                            onStep = { seekBy(-10_000L) },
                        )
                        UniversalIconButton(
                            icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            isPrimary = true,
                            onClick = { togglePlayPause() },
                            modifier = Modifier.focusRequester(playPauseFocusRequester),
                        )
                        UniversalRepeatableIconButton(
                            icon = Icons.Filled.Forward10,
                            contentDescription = "Forward 10s (hold to seek)",
                            onStep = { seekBy(10_000L) },
                        )
                        UniversalRepeatableIconButton(
                            icon = Icons.Filled.Forward30,
                            contentDescription = "Forward 30s (hold to seek)",
                            onStep = { seekBy(30_000L) },
                        )
                    }

                    // Row 2: Scrollable player option pills (Quality, Audio, Sources, CC, Speed, Aspect, External)
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "opt-quality") {
                            UniversalActionButton(
                                label = "Quality: $selectedQualityLabel",
                                icon = Icons.Filled.HighQuality,
                                onClick = { activeTrackDialog = TrackDialogType.QUALITY },
                            )
                        }
                        item(key = "opt-audio") {
                            val multiTag = if (playbackState.audioTracks.size > 1) {
                                " (${playbackState.audioTracks.size})"
                            } else {
                                ""
                            }
                            UniversalActionButton(
                                label = "Audio: $selectedAudioLabel$multiTag",
                                icon = Icons.Filled.Audiotrack,
                                onClick = { activeTrackDialog = TrackDialogType.AUDIO },
                            )
                        }
                        if (candidates.isNotEmpty()) {
                            item(key = "opt-sources") {
                                UniversalActionButton(
                                    label = activeCandidate?.let {
                                        "Source: ${it.sourceName} (${candidates.size})"
                                    } ?: "Sources (${candidates.size})",
                                    icon = Icons.Filled.Tune,
                                    onClick = { activeTrackDialog = TrackDialogType.SOURCES },
                                )
                            }
                        }
                        item(key = "opt-cc") {
                            UniversalActionButton(
                                label = "CC: $selectedSubtitleLabel",
                                icon = Icons.Filled.ClosedCaption,
                                onClick = { activeTrackDialog = TrackDialogType.SUBTITLES },
                            )
                        }
                        item(key = "opt-speed") {
                            UniversalActionButton(
                                label = formatSpeed(playbackSpeed),
                                icon = Icons.Filled.Speed,
                                onClick = { activeTrackDialog = TrackDialogType.SPEED },
                            )
                        }
                        item(key = "opt-aspect") {
                            UniversalActionButton(
                                label = activeAspect.label,
                                icon = Icons.Filled.AspectRatio,
                                onClick = {
                                    aspectIndex = (aspectIndex + 1) % NativeAspectMode.entries.size
                                    val mode = NativeAspectMode.entries[aspectIndex]
                                    controller?.setAspectMode(mode)
                                    seekHudText = "Screen: ${mode.label}"
                                    interactionNonce++
                                },
                            )
                        }
                        item(key = "opt-external") {
                            UniversalActionButton(
                                label = "External",
                                icon = Icons.AutoMirrored.Filled.OpenInNew,
                                onClick = { openExternalPicker() },
                            )
                        }
                    }
                }
            }
        }

        val unsupportedFormat = errorDecisionState == PlaybackDecisionState.UNSUPPORTED_FORMAT
        val preferredExternalLabel = preferredExternalPlayer?.label

        if (compatibilityNotice != null && errorMessage == null) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    )
                    .padding(
                        top = if (controlsVisible) 80.dp else 12.dp,
                        start = 16.dp,
                        end = 16.dp,
                    )
                    .widthIn(max = 560.dp)
                    .background(StreamFlowColors.Surface.copy(alpha = 0.94f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = compatibilityNotice,
                    color = StreamFlowColors.OnBackground,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (preferredExternalLabel != null) {
                    UniversalActionButton(
                        label = "Open in $preferredExternalLabel",
                        icon = Icons.AutoMirrored.Filled.OpenInNew,
                        isPrimary = true,
                        onClick = { launchExternal(preferredExternalPlayer) },
                    )
                } else {
                    UniversalActionButton(
                        label = "Choose External App",
                        icon = Icons.AutoMirrored.Filled.OpenInNew,
                        isPrimary = true,
                        onClick = { openExternalPicker() },
                    )
                }
            }
        }

        if (errorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .safeDrawingPadding()
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .background(StreamFlowColors.Surface, RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Native Player Could Not Open Stream",
                        color = StreamFlowColors.OnBackground,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = errorMessage,
                        color = StreamFlowColors.Muted,
                        fontSize = 13.sp,
                    )
                    if (externalLaunchError != null) {
                        Text(
                            text = externalLaunchError.orEmpty(),
                            color = StreamFlowColors.FavoriteGold,
                            fontSize = 12.sp,
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        when {
                            unsupportedFormat && preferredExternalPlayer != null -> {
                                item {
                                    UniversalActionButton(
                                        label = "Open in ${preferredExternalLabel ?: "VLC"}",
                                        icon = Icons.AutoMirrored.Filled.OpenInNew,
                                        isPrimary = true,
                                        onClick = { launchExternal(preferredExternalPlayer) },
                                    )
                                }
                                item {
                                    UniversalActionButton(
                                        label = "Retry",
                                        onClick = { controller?.retry() },
                                    )
                                }
                            }
                            unsupportedFormat -> {
                                item {
                                    UniversalActionButton(
                                        label = "Choose External App",
                                        icon = Icons.AutoMirrored.Filled.OpenInNew,
                                        isPrimary = true,
                                        onClick = { openExternalPicker() },
                                    )
                                }
                                item {
                                    UniversalActionButton(
                                        label = "Retry",
                                        onClick = { controller?.retry() },
                                    )
                                }
                            }
                            else -> {
                                item {
                                    UniversalActionButton(
                                        label = "Retry",
                                        isPrimary = true,
                                        onClick = { controller?.retry() },
                                    )
                                }
                            }
                        }
                        if (candidates.size > 1) {
                            item {
                                UniversalActionButton(
                                    label = "Switch Source (${candidates.size})",
                                    onClick = { activeTrackDialog = TrackDialogType.SOURCES },
                                )
                            }
                        }
                        if (onFallbackToWebPlayer != null) {
                            item {
                                UniversalActionButton(
                                    label = "Use Web Player",
                                    onClick = onFallbackToWebPlayer,
                                )
                            }
                        }
                        if (unsupportedFormat && preferredExternalPlayer != null) {
                            item {
                                UniversalActionButton(
                                    label = "Other App",
                                    onClick = { openExternalPicker() },
                                )
                            }
                        } else if (!unsupportedFormat) {
                            item {
                                UniversalActionButton(
                                    label = "External App",
                                    onClick = { openExternalPicker() },
                                )
                            }
                        }
                        item {
                            UniversalActionButton(
                                label = "Back to Site",
                                onClick = onClose,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showExternalPicker) {
        ExternalPlayerPickerDialog(
            players = installedExternalPlayers,
            onSelectPlayer = { player -> launchExternal(player) },
            onDismiss = { showExternalPicker = false },
        )
    }

    when (activeTrackDialog) {
        TrackDialogType.QUALITY -> {
            val baseOptions = playbackState.videoTracks.ifEmpty {
                listOf(
                    PlayerTrackItem(
                        id = VIDEO_AUTO_TRACK_ID,
                        label = "Auto",
                        detail = "Adaptive (adjusts to bandwidth)",
                        selected = true,
                        type = PlayerTrackType.VIDEO,
                    ),
                )
            }
            val options = if (baseOptions.size <= 1 && candidates.size > 1) {
                baseOptions + PlayerTrackItem(
                    id = SWITCH_SOURCE_TRACK_ID,
                    label = "Switch Server for Other Qualities",
                    detail = "Browse ${candidates.size} resolved servers (4K / 1080p / 720p)",
                    selected = false,
                    type = PlayerTrackType.VIDEO,
                )
            } else {
                baseOptions
            }
            TrackPickerDialog(
                title = "Select Video Quality",
                items = options,
                onSelect = { chosen ->
                    if (chosen.id == SWITCH_SOURCE_TRACK_ID) {
                        activeTrackDialog = TrackDialogType.SOURCES
                    } else {
                        controller?.selectVideoTrack(chosen.id)
                        activeTrackDialog = null
                        interactionNonce++
                    }
                },
                onDismiss = { activeTrackDialog = null },
            )
        }
        TrackDialogType.AUDIO -> {
            val baseOptions = playbackState.audioTracks.ifEmpty {
                listOf(
                    PlayerTrackItem(
                        id = "",
                        label = "Default Audio",
                        detail = "Only one audio track in this stream",
                        selected = true,
                        type = PlayerTrackType.AUDIO,
                    ),
                )
            }
            val options = if (baseOptions.size <= 1 && candidates.size > 1) {
                baseOptions + PlayerTrackItem(
                    id = SWITCH_SOURCE_TRACK_ID,
                    label = "Switch Server for Multi-Audio",
                    detail = "Check other servers (${candidates.count { it.hasMultiAudio }} marked Multi-Audio)",
                    selected = false,
                    type = PlayerTrackType.AUDIO,
                )
            } else {
                baseOptions
            }
            TrackPickerDialog(
                title = if (baseOptions.size > 1) {
                    "Audio Tracks (${baseOptions.size} available)"
                } else {
                    "Select Audio Track"
                },
                items = options,
                onSelect = { chosen ->
                    if (chosen.id == SWITCH_SOURCE_TRACK_ID) {
                        activeTrackDialog = TrackDialogType.SOURCES
                    } else {
                        if (chosen.id.isNotEmpty()) controller?.selectAudioTrack(chosen.id)
                        activeTrackDialog = null
                        interactionNonce++
                    }
                },
                onDismiss = { activeTrackDialog = null },
            )
        }
        TrackDialogType.SOURCES -> {
            val options = candidates.mapIndexed { idx, candidate ->
                val isFailed = candidate.url in failedCandidateUrls
                val tags = buildList {
                    if (candidate.hasMultiAudio) add("Multi-Audio")
                    candidate.qualityLabel?.takeIf { it.isNotBlank() }?.let(::add)
                    candidate.formatLabel?.takeIf { it.isNotBlank() }?.let(::add)
                }.joinToString(" • ")
                val detail = listOfNotNull(
                    candidate.language,
                    candidate.size,
                    if (isFailed) "Failed earlier" else null,
                ).joinToString(" • ").ifBlank { candidate.subtitle }
                PlayerTrackItem(
                    id = idx.toString(),
                    label = if (tags.isNotEmpty()) "${candidate.sourceName} — $tags" else candidate.sourceName,
                    detail = detail,
                    selected = idx == activeCandidateIndex,
                    type = PlayerTrackType.VIDEO,
                )
            }
            TrackPickerDialog(
                title = "Switch Stream Source (${candidates.size})",
                items = options,
                onSelect = { chosen ->
                    val nextIdx = chosen.id.toIntOrNull()
                    if (nextIdx != null && nextIdx in candidates.indices && nextIdx != activeCandidateIndex) {
                        resumePositionOverrideMs = currentPosMs.coerceAtLeast(0L)
                        failedCandidateUrls.remove(candidates[nextIdx].url)
                        seekHudText = "Switching to ${candidates[nextIdx].sourceName}…"
                        activeCandidateIndex = nextIdx
                    }
                    activeTrackDialog = null
                    interactionNonce++
                },
                onDismiss = { activeTrackDialog = null },
            )
        }
        TrackDialogType.SUBTITLES -> {
            val options = playbackState.subtitleTracks.ifEmpty {
                listOf(
                    PlayerTrackItem(
                        id = SUBTITLE_OFF_TRACK_ID,
                        label = "Off",
                        selected = true,
                        type = PlayerTrackType.SUBTITLE,
                    ),
                )
            }
            TrackPickerDialog(
                title = "Select Captions / Subtitles",
                items = options,
                onSelect = { chosen ->
                    controller?.selectSubtitleTrack(chosen.id)
                    activeTrackDialog = null
                    interactionNonce++
                },
                onDismiss = { activeTrackDialog = null },
            )
        }
        TrackDialogType.SPEED -> {
            val options = PLAYBACK_SPEEDS.map { speed ->
                PlayerTrackItem(
                    id = speed.toString(),
                    label = formatSpeed(speed),
                    selected = abs(speed - playbackSpeed) < 0.001f,
                    type = PlayerTrackType.VIDEO,
                )
            }
            TrackPickerDialog(
                title = "Playback Speed",
                items = options,
                onSelect = { chosen ->
                    val speed = chosen.id.toFloatOrNull() ?: 1.0f
                    controller?.setSpeed(speed)
                    activeTrackDialog = null
                    interactionNonce++
                },
                onDismiss = { activeTrackDialog = null },
            )
        }
        null -> Unit
    }
}

@Composable
private fun TrackPickerDialog(
    title: String,
    items: List<PlayerTrackItem>,
    onSelect: (PlayerTrackItem) -> Unit,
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
                .widthIn(min = 300.dp, max = 440.dp)
                .padding(horizontal = 16.dp)
                .background(StreamFlowColors.Surface, RoundedCornerShape(16.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                color = StreamFlowColors.OnBackground,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
            items.forEachIndexed { index, item ->
                UniversalDialogRow(
                    title = item.label,
                    subtitle = item.detail,
                    isSelected = item.selected,
                    onClick = { onSelect(item) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                )
            }
        }
    }
}

private const val SWITCH_SOURCE_TRACK_ID = "__switch_source__"

private fun formatSpeed(speed: Float): String {
    return if (speed == 1.0f) "1.0x" else "${speed}x"
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        "%d:%02d:%02d".format(h, m, s)
    } else {
        "%d:%02d".format(m, s)
    }
}
