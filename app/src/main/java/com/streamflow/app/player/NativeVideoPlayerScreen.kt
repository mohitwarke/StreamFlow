package com.streamflow.app.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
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
import com.streamflow.app.playback.StreamScoring
import com.streamflow.app.ui.components.ExternalPlayerPickerDialog
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalDialogRow
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.components.UniversalRepeatableIconButton
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.theme.StreamFlowColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private enum class TrackDialogType {
    QUALITY_AND_SOURCES,
    AUDIO,
    SUBTITLES,
    SPEED,
}

private val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

/**
 * Holds playback position/duration state outside the main player composable body so
 * 500ms timeline polling only invalidates [PlayerTimelineSection].
 */
@Stable
private class PlayerProgressState(initialPositionMs: Long) {
    var positionMs by mutableLongStateOf(initialPositionMs.coerceAtLeast(0L))
    var bufferedMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NativeVideoPlayerScreen(
    title: String,
    stream: DetectedMediaStream,
    preferences: BrowserPreferences,
    modifier: Modifier = Modifier,
    initialPositionMs: Long = 0L,
    candidates: List<ResolvedStreamCandidate> = emptyList(),
    initialCandidateIndex: Int = 0,
    onCandidateFailed: (ResolvedStreamCandidate) -> Unit = { SourceHealthProbe.markFailed(it) },
    onProgressSaved: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onFallbackToWebPlayer: (() -> Unit)? = null,
    onClose: () -> Unit,
    seriesKey: String? = null,
    onTrackPreferenceChanged: (audioLabel: String?, subtitleLabel: String?) -> Unit = { _, _ -> },
    isSearchingMoreSources: Boolean = false,
    liveSourceNotice: String? = null,
) {
    val context = LocalContext.current
    val formFactor = LocalDeviceFormFactor.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    // Key on stream.url (NOT candidates) so newly discovered background sources never reset active playback.
    var activeCandidateIndex by remember(stream.url) {
        mutableIntStateOf(initialCandidateIndex.coerceIn(0, (candidates.size - 1).coerceAtLeast(0)))
    }
    val failedCandidateUrls = remember(stream.url) { mutableStateListOf<String>() }
    var resumePositionOverrideMs by remember(stream.url) {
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
    val progress = remember(activeStream.url) { PlayerProgressState(resumePositionOverrideMs) }
    var controlsLocked by remember { mutableStateOf(false) }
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
    val currentOnTrackPreferenceChanged by rememberUpdatedState(onTrackPreferenceChanged)
    val uiScope = rememberCoroutineScope()

    val localSubtitleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        uiScope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching { importLocalSubtitleFile(context, uri) }.getOrNull()
            }
            if (imported != null) {
                controller?.addLocalSubtitle(imported.uri, imported.mimeType, imported.label)
                seekHudText = "Loaded subtitle: ${imported.label}"
            } else {
                seekHudText = "Could not load that subtitle file"
            }
            interactionNonce++
        }
    }

    val surfaceFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val isTv = formFactor == DeviceFormFactor.TV
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    var brightnessLevel by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it in 0f..1f } ?: 0.55f,
        )
    }
    var volumeDragFraction by remember { mutableFloatStateOf(0f) }

    DisposableEffect(activeStream.url, lifecycleOwner) {
        val created: NativePlaybackController = Media3PlaybackController(
            context = context,
            stream = activeStream,
            preferences = preferences,
            initialPositionMs = resumePositionOverrideMs.coerceAtLeast(0L),
            savedAudioTrackLabel = preferences.savedAudioTrackFor(seriesKey),
            savedSubtitleTrackLabel = preferences.savedSubtitleTrackFor(seriesKey),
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
            SourceHealthProbe.markHealthy(current)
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
            progress.positionMs = active.currentPositionMs()
            progress.bufferedMs = active.bufferedPositionMs()
            val dur = active.durationMs()
            if (dur > 0) progress.durationMs = dur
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
        val dur = active.durationMs().takeIf { it > 0 } ?: progress.durationMs
        val target = (active.currentPositionMs() + deltaMs)
            .coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE)
        active.seekTo(target)
        progress.positionMs = target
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
            controlsLocked -> controlsLocked = false
            controlsVisible && errorMessage == null -> controlsVisible = false
            else -> onClose()
        }
    }

    fun switchToCandidate(nextIdx: Int) {
        if (nextIdx !in candidates.indices || nextIdx == activeCandidateIndex) return
        resumePositionOverrideMs = progress.positionMs.coerceAtLeast(0L)
        failedCandidateUrls.remove(candidates[nextIdx].url)
        seekHudText = "Switching to ${candidates[nextIdx].sourceName}…"
        activeCandidateIndex = nextIdx
        interactionNonce++
    }

    fun switchToNextAvailableCandidate() {
        if (candidates.size <= 1) return
        val nextIdx = (1 until candidates.size)
            .map { (activeCandidateIndex + it) % candidates.size }
            .firstOrNull { candidates[it].url !in failedCandidateUrls }
            ?: ((activeCandidateIndex + 1) % candidates.size)
        switchToCandidate(nextIdx)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(surfaceFocusRequester)
            .focusable()
            .pointerInput(controlsLocked) {
                detectTapGestures(
                    onTap = {
                        controlsVisible = !controlsVisible
                        interactionNonce++
                    },
                    onDoubleTap = { offset ->
                        if (controlsLocked) {
                            controlsVisible = true
                            return@detectTapGestures
                        }
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        when {
                            offset.x < width * 0.4f -> seekBy(-10_000L)
                            offset.x > width * 0.6f -> seekBy(10_000L)
                            else -> togglePlayPause()
                        }
                    },
                )
            }
            .pointerInput(controlsLocked, isTv) {
                if (isTv || controlsLocked) return@pointerInput
                var isBrightnessSide = true
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        isBrightnessSide = offset.x < size.width / 2f
                        if (!isBrightnessSide && audioManager != null) {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            volumeDragFraction = curVol.toFloat() / maxVol.toFloat()
                        }
                    },
                    onVerticalDrag = { _, dragAmount ->
                        val delta = -dragAmount / (size.height.toFloat().coerceAtLeast(1f) * 0.72f)
                        if (isBrightnessSide) {
                            val win = activity?.window ?: return@detectVerticalDragGestures
                            brightnessLevel = (brightnessLevel + delta).coerceIn(0.05f, 1f)
                            val attrs = win.attributes
                            attrs.screenBrightness = brightnessLevel
                            win.attributes = attrs
                            seekHudText = "Brightness ${(brightnessLevel * 100f).toInt()}%"
                        } else if (audioManager != null) {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            volumeDragFraction = (volumeDragFraction + delta).coerceIn(0f, 1f)
                            val targetVol = (volumeDragFraction * maxVol).toInt().coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                            seekHudText = "Volume ${(volumeDragFraction * 100f).toInt()}%"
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
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), androidx.compose.foundation.shape.CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(34.dp),
                )
            }
        }

        seekHudText?.let { hud ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF16161B).copy(alpha = 0.90f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 22.dp, vertical = 12.dp),
            ) {
                Text(
                    text = hud,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && errorMessage == null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (controlsLocked && formFactor != DeviceFormFactor.TV) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .padding(16.dp),
                ) {
                    UniversalActionButton(
                        label = "Unlock Controls",
                        icon = Icons.Filled.LockOpen,
                        isPrimary = true,
                        onClick = {
                            controlsLocked = false
                            interactionNonce++
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Top cinema gradient bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.86f),
                                        Color.Black.copy(alpha = 0.45f),
                                        Color.Transparent,
                                    ),
                                ),
                            )
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                            )
                            .padding(
                                horizontal = if (formFactor == DeviceFormFactor.TV) 36.dp else 20.dp,
                                vertical = if (formFactor == DeviceFormFactor.TV) 22.dp else 16.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        UniversalIconButton(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            onClick = onClose,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = title,
                                color = Color.White,
                                fontSize = if (formFactor == DeviceFormFactor.TV) 20.sp else 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                activeCandidate?.let {
                                    PlayerHudBadge(text = it.sourceName, accent = true)
                                }
                                PlayerHudBadge(text = selectedQualityLabel)
                                if (playbackState.audioTracks.size > 1) {
                                    PlayerHudBadge(
                                        text = "$selectedAudioLabel (${playbackState.audioTracks.size} Audio)",
                                        accent = true,
                                    )
                                } else {
                                    PlayerHudBadge(text = selectedAudioLabel)
                                }
                                if (selectedSubtitleLabel != "Off") {
                                    PlayerHudBadge(text = "CC: $selectedSubtitleLabel")
                                }
                                if (playbackSpeed != 1.0f) {
                                    PlayerHudBadge(text = formatSpeed(playbackSpeed))
                                }
                                if (isSearchingMoreSources) {
                                    PlayerHudBadge(text = "Finding better sources…")
                                }
                            }
                            if (!liveSourceNotice.isNullOrBlank()) {
                                Text(
                                    text = liveSourceNotice,
                                    color = Color(0xFF30D158),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (formFactor != DeviceFormFactor.TV) {
                            UniversalIconButton(
                                icon = Icons.Filled.Lock,
                                contentDescription = "Lock controls",
                                onClick = {
                                    controlsLocked = true
                                    interactionNonce++
                                },
                            )
                        }
                    }

                    // Bottom cinema scrubber + glass transport controls
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.56f),
                                        Color.Black.copy(alpha = 0.90f),
                                    ),
                                ),
                            )
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                            )
                            .padding(
                                horizontal = if (formFactor == DeviceFormFactor.TV) 36.dp else 20.dp,
                                vertical = if (formFactor == DeviceFormFactor.TV) 22.dp else 14.dp,
                            ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PlayerTimelineSection(
                            progress = progress,
                            isScrubbing = isScrubbing,
                            scrubFraction = scrubFraction,
                            isTv = formFactor == DeviceFormFactor.TV,
                            onScrub = { fraction ->
                                if (progress.durationMs > 0L) {
                                    isScrubbing = true
                                    scrubFraction = fraction
                                    interactionNonce++
                                }
                            },
                            onScrubFinished = { target ->
                                if (target != null) {
                                    controller?.seekTo(target)
                                    progress.positionMs = target
                                }
                                isScrubbing = false
                                interactionNonce++
                            },
                        )

                        // Row 1: Primary transport controls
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
                                size = if (isTv) 56.dp else 52.dp,
                                iconSize = if (isTv) 28.dp else 26.dp,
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

                        // Row 2: Player option pills (concise Apple TV glass bar — fits all 7 on 1080p TV)
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            item(key = "opt-quality-sources") {
                                val badge = if (candidates.size > 1) "$selectedQualityLabel • ${candidates.size}" else selectedQualityLabel
                                UniversalActionButton(
                                    label = badge,
                                    icon = Icons.Filled.HighQuality,
                                    onClick = { activeTrackDialog = TrackDialogType.QUALITY_AND_SOURCES },
                                )
                            }
                            item(key = "opt-audio") {
                                val multiTag = if (playbackState.audioTracks.size > 1) {
                                    " (${playbackState.audioTracks.size})"
                                } else {
                                    ""
                                }
                                UniversalActionButton(
                                    label = "$selectedAudioLabel$multiTag",
                                    icon = Icons.Filled.Audiotrack,
                                    onClick = { activeTrackDialog = TrackDialogType.AUDIO },
                                )
                            }
                            item(key = "opt-cc") {
                                val availableSubCount = (playbackState.subtitleTracks.size - 1).coerceAtLeast(0)
                                val subBadge = if (availableSubCount > 0) " ($availableSubCount)" else ""
                                UniversalActionButton(
                                    label = "CC: $selectedSubtitleLabel$subBadge",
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
                            if (candidates.size > 1) {
                                item(key = "opt-next-source") {
                                    UniversalActionButton(
                                        label = "Next",
                                        icon = Icons.Filled.SkipNext,
                                        onClick = { switchToNextAvailableCandidate() },
                                    )
                                }
                            }
                            item(key = "opt-external") {
                                UniversalActionButton(
                                    label = "External",
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    onClick = { openExternalPicker() },
                                )
                            }
                        }
                        if (isTv) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = "OK Play/Pause  •  ◄► Seek 10s  •  ▲▼ Controls  •  Back Hide",
                                    color = Color.White.copy(alpha = 0.44f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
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
                        .widthIn(min = 340.dp, max = 680.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF18181E).copy(alpha = 0.97f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Native Player Could Not Open Stream",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        when {
                            unsupportedFormat && preferredExternalPlayer != null -> {
                                UniversalActionButton(
                                    label = "Open in ${preferredExternalLabel ?: "VLC"}",
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    isPrimary = true,
                                    onClick = { launchExternal(preferredExternalPlayer) },
                                )
                                UniversalActionButton(
                                    label = "Retry",
                                    onClick = { controller?.retry() },
                                )
                            }
                            unsupportedFormat -> {
                                UniversalActionButton(
                                    label = "Choose External App",
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    isPrimary = true,
                                    onClick = { openExternalPicker() },
                                )
                                UniversalActionButton(
                                    label = "Retry",
                                    onClick = { controller?.retry() },
                                )
                            }
                            else -> {
                                UniversalActionButton(
                                    label = "Retry",
                                    isPrimary = true,
                                    onClick = { controller?.retry() },
                                )
                            }
                        }
                        if (candidates.size > 1) {
                            UniversalActionButton(
                                label = "Switch Source (${candidates.size})",
                                onClick = { activeTrackDialog = TrackDialogType.QUALITY_AND_SOURCES },
                            )
                        }
                        if (onFallbackToWebPlayer != null) {
                            UniversalActionButton(
                                label = "Use Web Player",
                                onClick = onFallbackToWebPlayer,
                            )
                        }
                        if (unsupportedFormat && preferredExternalPlayer != null) {
                            UniversalActionButton(
                                label = "Other App",
                                onClick = { openExternalPicker() },
                            )
                        } else if (!unsupportedFormat) {
                            UniversalActionButton(
                                label = "External App",
                                onClick = { openExternalPicker() },
                            )
                        }
                        UniversalActionButton(
                            label = "Back to Site",
                            onClick = onClose,
                        )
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
        TrackDialogType.QUALITY_AND_SOURCES -> {
            val qualityOptions = playbackState.videoTracks.ifEmpty {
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
            QualityAndSourcesSplitDialog(
                qualityItems = qualityOptions,
                candidates = candidates,
                activeCandidateIndex = activeCandidateIndex,
                failedUrls = failedCandidateUrls.toSet(),
                onSelectQuality = { chosen ->
                    controller?.selectVideoTrack(chosen.id)
                    activeTrackDialog = null
                    interactionNonce++
                },
                onSelectCandidate = { nextIdx ->
                    switchToCandidate(nextIdx)
                    activeTrackDialog = null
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
                    detail = "Browse servers inside Quality (${candidates.count { it.hasMultiAudio }} Multi-Audio)",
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
                        activeTrackDialog = TrackDialogType.QUALITY_AND_SOURCES
                    } else {
                        if (chosen.id.isNotEmpty()) {
                            controller?.selectAudioTrack(chosen.id)
                            currentOnTrackPreferenceChanged(chosen.label, null)
                        }
                        activeTrackDialog = null
                        interactionNonce++
                    }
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
            val availableSubCount = (options.size - 1).coerceAtLeast(0)
            TrackPickerDialog(
                title = if (availableSubCount > 0) {
                    "Captions / Subtitles ($availableSubCount available)"
                } else {
                    "Captions / Subtitles"
                },
                items = options,
                onSelect = { chosen ->
                    controller?.selectSubtitleTrack(chosen.id)
                    currentOnTrackPreferenceChanged(null, chosen.label)
                    activeTrackDialog = null
                    interactionNonce++
                },
                onPickLocalFile = {
                    activeTrackDialog = null
                    runCatching { localSubtitleLauncher.launch(arrayOf("*/*")) }
                        .onFailure { seekHudText = "No file picker available on this device" }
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

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun QualityAndSourcesSplitDialog(
    qualityItems: List<PlayerTrackItem>,
    candidates: List<ResolvedStreamCandidate>,
    activeCandidateIndex: Int,
    failedUrls: Set<String>,
    onSelectQuality: (PlayerTrackItem) -> Unit,
    onSelectCandidate: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }
    val hasSources = candidates.isNotEmpty()
    val panelShape = RoundedCornerShape(22.dp)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = if (hasSources) 540.dp else 300.dp, max = if (hasSources) 880.dp else 440.dp)
                .heightIn(max = 560.dp)
                .padding(horizontal = 16.dp)
                .clip(panelShape)
                .background(Color(0xFF18181E).copy(alpha = 0.97f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), panelShape)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (hasSources) "Quality & Sources" else "Select Video Quality",
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Left column: Video Quality tracks
                Column(
                    modifier = Modifier
                        .weight(if (hasSources) 0.44f else 1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "VIDEO QUALITY",
                        color = StreamFlowColors.Muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    )
                    qualityItems.forEachIndexed { index, item ->
                        UniversalDialogRow(
                            title = item.label,
                            subtitle = item.detail,
                            isSelected = item.selected,
                            onClick = { onSelectQuality(item) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                        )
                    }
                }

                if (hasSources) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(Color.White.copy(alpha = 0.10f)),
                    )

                    // Right column: Resolved Stream Sources with full capabilities
                    Column(
                        modifier = Modifier
                            .weight(0.56f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "SOURCES (${candidates.size})",
                            color = StreamFlowColors.Muted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                        )
                        candidates.forEachIndexed { idx, candidate ->
                            PlayerSourceOptionRow(
                                candidate = candidate,
                                isSelected = idx == activeCandidateIndex,
                                isFailed = candidate.url in failedUrls,
                                onClick = { onSelectCandidate(idx) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerSourceOptionRow(
    candidate: ResolvedStreamCandidate,
    isSelected: Boolean,
    isFailed: Boolean,
    onClick: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val bgColor = when {
        isFocused -> Color.White
        isSelected -> Color.White.copy(alpha = 0.16f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    val titleColor = if (isFocused) Color.Black else Color.White
    val subColor = if (isFocused) Color.Black.copy(alpha = 0.65f) else StreamFlowColors.Muted

    val tags = remember(candidate) { StreamScoring.capabilityTags(candidate) }
    val isVerified = SourceHealthProbe.isKnownHealthy(candidate)
    val detailParts = listOfNotNull(
        candidate.language,
        candidate.size,
        when {
            isSelected -> "Playing"
            isFailed -> "Failed earlier"
            isVerified -> "Verified"
            else -> null
        },
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 14.dp,
                focusedScale = 1.02f,
                ringWidth = 0.dp,
            )
            .clip(shape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (isSelected && !isFocused) Color.White.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.08f),
                shape = shape,
            )
            .tvClickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = candidate.sourceName,
                color = titleColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isSelected) {
                Text(
                    text = "ACTIVE",
                    color = if (isFocused) Color.Black else Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        if (detailParts.isNotEmpty()) {
            Text(
                text = detailParts.joinToString(" • "),
                color = subColor,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tags.take(6).forEach { tag ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (isFocused) Color.Black.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.12f),
                            )
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = tag,
                            color = if (isFocused) Color.Black else Color.White.copy(alpha = 0.88f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerHudBadge(
    text: String,
    accent: Boolean = false,
) {
    Box(
        modifier = Modifier
            .background(
                if (accent) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.10f),
                RoundedCornerShape(50),
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = if (accent) Color.White else Color.White.copy(alpha = 0.82f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun TrackPickerDialog(
    title: String,
    items: List<PlayerTrackItem>,
    onSelect: (PlayerTrackItem) -> Unit,
    onDismiss: () -> Unit,
    onPickLocalFile: (() -> Unit)? = null,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { firstFocus.requestFocus() }
    }

    val panelShape = RoundedCornerShape(22.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 300.dp, max = 440.dp)
                .padding(horizontal = 16.dp)
                .clip(panelShape)
                .background(Color(0xFF18181E).copy(alpha = 0.97f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), panelShape)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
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
            if (onPickLocalFile != null) {
                UniversalDialogRow(
                    title = "Load Subtitle File\u2026",
                    subtitle = "Pick a local .srt, .vtt or .ssa file from this device",
                    isSelected = false,
                    onClick = onPickLocalFile,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private data class LocalSubtitleChoice(
    val uri: Uri,
    val mimeType: String,
    val label: String,
)

private fun importLocalSubtitleFile(context: Context, uri: Uri): LocalSubtitleChoice? {
    val displayName = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "subtitles.srt"

    val bytes = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            while (out.size() < MAX_LOCAL_SUBTITLE_BYTES) {
                val read = input.read(buffer, 0, minOf(buffer.size, MAX_LOCAL_SUBTITLE_BYTES - out.size()))
                if (read <= 0) break
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }.getOrNull()
    if (bytes == null || bytes.isEmpty()) return null

    val extension = displayName.substringAfterLast('.', "srt").lowercase()
    val head = String(bytes, 0, minOf(bytes.size, 64), Charsets.UTF_8).trimStart().lowercase()
    val mimeType = when {
        head.startsWith("webvtt") -> SubtitleMimeType.TEXT_VTT
        else -> SubtitleMimeType.infer(displayName)
    }
    val safeExtension = extension.takeIf { it.matches(Regex("[a-z0-9]{1,5}")) } ?: "srt"
    val dir = File(context.cacheDir, "local_subtitles").apply { mkdirs() }
    val target = File(dir, "local_subtitle.$safeExtension")
    target.writeBytes(bytes)
    return LocalSubtitleChoice(
        uri = Uri.fromFile(target),
        mimeType = mimeType,
        label = displayName,
    )
}

private const val MAX_LOCAL_SUBTITLE_BYTES = 5 * 1024 * 1024

@Composable
private fun PlayerTimelineSection(
    progress: PlayerProgressState,
    isScrubbing: Boolean,
    scrubFraction: Float,
    isTv: Boolean,
    onScrub: (Float) -> Unit,
    onScrubFinished: (Long?) -> Unit,
) {
    val timeline = computePlayerTimeline(
        positionMs = progress.positionMs,
        bufferedMs = progress.bufferedMs,
        durationMs = progress.durationMs,
        isScrubbing = isScrubbing,
        scrubFraction = scrubFraction,
    )
    val durationMs = progress.durationMs
    val endClockText = remember(durationMs > 0L, timeline.remainingMs / 60_000L) {
        if (durationMs > 0L) {
            SimpleDateFormat("h:mm a", Locale.getDefault())
                .format(Date(System.currentTimeMillis() + timeline.remainingMs))
        } else {
            null
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatMs(timeline.displayedMs),
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = if (endClockText != null) {
                "-${formatMs(timeline.remainingMs)}  •  Ends $endClockText  •  ${formatMs(durationMs)}"
            } else {
                "LIVE"
            },
            color = Color.White.copy(alpha = 0.72f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }

    // Buffered track layer + Apple TV white scrubber (clean full track when duration is live/unknown)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.16f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(timeline.bufferedFraction)
                    .fillMaxHeight()
                    .background(Color.White.copy(alpha = 0.34f)),
            )
        }
        if (durationMs > 0L) {
            Slider(
                value = timeline.sliderFraction,
                onValueChange = { fraction -> onScrub(fraction) },
                onValueChangeFinished = {
                    val currentDuration = progress.durationMs
                    onScrubFinished(
                        if (currentDuration > 0L) (scrubFraction * currentDuration).toLong() else null,
                    )
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusProperties { canFocus = !isTv },
            )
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
