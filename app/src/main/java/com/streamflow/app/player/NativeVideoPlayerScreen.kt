package com.streamflow.app.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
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
import com.streamflow.app.ui.components.AppleTvEaseOut
import com.streamflow.app.ui.components.ExternalPlayerPickerDialog
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalDialogRow
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.components.UniversalRepeatableIconButton
import com.streamflow.app.ui.components.animatedFocusColor
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.theme.StreamFlowColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private enum class TrackDialogType {
    QUALITY_AND_SOURCES,
    AUDIO,
    SUBTITLES,
    ONLINE_SUBTITLES,
    SPEED,
}

private val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

private val PlayerTopScrim = Brush.verticalGradient(
    listOf(
        Color.Black.copy(alpha = 0.86f),
        Color.Black.copy(alpha = 0.45f),
        Color.Transparent,
    ),
)
private val PlayerBottomScrim = Brush.verticalGradient(
    listOf(
        Color.Transparent,
        Color.Black.copy(alpha = 0.56f),
        Color.Black.copy(alpha = 0.92f),
    ),
)
private val PlayerHudShape = RoundedCornerShape(18.dp)
private val PlayerTimelineTrackShape = RoundedCornerShape(2.dp)
private val PlayerSpinnerBorderColor = Color.White.copy(alpha = 0.14f)
private val PlayerHudBorderColor = Color.White.copy(alpha = 0.16f)
private const val SEEK_ACCUMULATION_WINDOW_MS = 1_300L

internal sealed class PlayerHudEvent {
    data class Seek(
        val deltaSeconds: Int,
        val targetMs: Long,
        val durationMs: Long,
    ) : PlayerHudEvent()

    data class PlayPause(
        val isPlaying: Boolean,
        val positionMs: Long,
    ) : PlayerHudEvent()

    data class Message(val text: String) : PlayerHudEvent()
}

internal fun accumulateSeekDeltaSeconds(
    previousDeltaSeconds: Int,
    newDeltaSeconds: Int,
    elapsedSinceLastSeekMs: Long,
): Int {
    if (elapsedSinceLastSeekMs in 0L..SEEK_ACCUMULATION_WINDOW_MS &&
        previousDeltaSeconds != 0 &&
        (previousDeltaSeconds > 0) == (newDeltaSeconds > 0)
    ) {
        return previousDeltaSeconds + newDeltaSeconds
    }
    return newDeltaSeconds
}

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
    onNextEpisode: (() -> Unit)? = null,
    onLoadOnlineSubtitles: (suspend (streamTitleHint: String?) -> List<com.streamflow.app.integrations.subtitles.OnlineSubtitle>)? = null,
) {
    val context = LocalContext.current
    val formFactor = LocalDeviceFormFactor.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    // Key on stream.url (NOT candidates) so newly discovered background sources never reset active playback.
    // Track the active URL (not just index) so background re-sorting never switches playback to another stream.
    var activeStreamUrl by remember(stream.url) {
        mutableStateOf(candidates.getOrNull(initialCandidateIndex)?.url ?: stream.url)
    }
    val activeCandidateIndex = candidates.indexOfFirst { it.url == activeStreamUrl }.let { idx ->
        if (idx >= 0) idx else initialCandidateIndex.coerceIn(0, (candidates.size - 1).coerceAtLeast(0))
    }
    val failedCandidateUrls = remember(stream.url) { mutableStateListOf<String>() }
    var resumePositionOverrideMs by remember(stream.url) {
        mutableLongStateOf(initialPositionMs.coerceAtLeast(0L))
    }

    val activeCandidate = candidates.firstOrNull { it.url == activeStreamUrl }
        ?: candidates.getOrNull(activeCandidateIndex)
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
    var hudEvent by remember {
        mutableStateOf<PlayerHudEvent?>(
            if (initialPositionMs >= RESUME_POSITION_THRESHOLD_MS) {
                PlayerHudEvent.Message("Resumed at ${formatMs(initialPositionMs)}")
            } else {
                null
            },
        )
    }
    var lastSeekDeltaSeconds by remember { mutableIntStateOf(0) }
    var lastSeekTimestampMs by remember { mutableLongStateOf(0L) }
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
                hudEvent = PlayerHudEvent.Message("Loaded subtitle: ${imported.label}")
            } else {
                hudEvent = PlayerHudEvent.Message("Could not load that subtitle file")
            }
            interactionNonce++
        }
    }

    val surfaceFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val errorPrimaryFocusRequester = remember { FocusRequester() }
    val isTv = formFactor == DeviceFormFactor.TV
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    var brightnessLevel by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it in 0f..1f }
                ?: runCatching {
                    android.provider.Settings.System.getInt(
                        context.contentResolver,
                        android.provider.Settings.System.SCREEN_BRIGHTNESS,
                    ) / 255f
                }.getOrNull()?.coerceIn(0.05f, 1f)
                ?: 0.55f,
        )
    }
    var volumeDragFraction by remember { mutableFloatStateOf(0f) }
    val gestureState = remember { VerticalGestureOverlayState() }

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
            if (controller === created) controller = null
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
            hudEvent = PlayerHudEvent.Message(externalLaunchError!!)
        }
    }

    val playbackState = controller?.state?.collectAsStateWithLifecycle()?.value ?: NativePlayerState()
    val isPlaying = playbackState.isPlaying
    val isBuffering = playbackState.isBuffering
    val errorMessage = playbackState.errorMessage
    val errorDecisionState = playbackState.errorDecisionState
    val compatibilityNotice = playbackState.compatibilityNotice
    val selectedQualityLabel = playbackState.selectedVideoLabel
    val selectedAudioLabel = playbackState.selectedAudioLabel
    val selectedSubtitleLabel = playbackState.selectedSubtitleLabel
    val playbackSpeed = playbackState.playbackSpeed

    // Sessions started from the in-app browser (websites + embeds) can always return to the web
    // player, so native failures fall back automatically instead of waiting for a dialog tap.
    val hasWebFallback = onFallbackToWebPlayer != null
    val latestOnFallbackToWebPlayer by rememberUpdatedState(onFallbackToWebPlayer)
    var autoFallbackTriggered by remember(activeStream.url) { mutableStateOf(false) }
    // While a browser session can auto-fallback, keep the blocking error dialog hidden (we are
    // either failing over to a backup candidate or handing control back to the web player).
    val showErrorDialog = errorMessage != null && !hasWebFallback

    // Mark active candidate healthy once playback actually starts, or auto-failover if a server errors out.
    // Keyed on candidates.size as well so newly discovered live backup sources trigger failover even if
    // the initial error arrived before live resolution finished (including resumed bare URLs).
    LaunchedEffect(activeStream.url, isPlaying, isBuffering, errorMessage, candidates.size, hasWebFallback, autoFallbackTriggered) {
        val current = activeCandidate
        if (errorMessage == null && !isBuffering && isPlaying) {
            if (current != null) SourceHealthProbe.markHealthy(current)
        } else if (errorMessage != null) {
            val failedUrl = activeStream.url
            if (failedUrl !in failedCandidateUrls) {
                failedCandidateUrls.add(failedUrl)
                if (current != null) onCandidateFailed(current)
            }
            val nextIdx = candidates.indices.firstOrNull { idx ->
                val candidate = candidates[idx]
                candidate.url != failedUrl &&
                    candidate.url !in failedCandidateUrls &&
                    !SourceHealthProbe.isRecentlyFailed(candidate)
            } ?: candidates.indices.firstOrNull { idx ->
                val candidate = candidates[idx]
                candidate.url != failedUrl && candidate.url !in failedCandidateUrls
            }
            if (nextIdx != null) {
                val next = candidates[nextIdx]
                val currentPos = progress.positionMs
                if (currentPos > 0L) resumePositionOverrideMs = currentPos
                hudEvent = PlayerHudEvent.Message("Switching server: ${next.displaySourceName} (${nextIdx + 1}/${candidates.size})…")
                activeStreamUrl = next.url
            } else if (
                PlayerFallbackPolicy.shouldFallbackOnError(
                    autoFallbackAvailable = latestOnFallbackToWebPlayer != null,
                    alreadyTriggered = autoFallbackTriggered,
                    errorMessage = errorMessage,
                    hasRemainingCandidates = false,
                )
            ) {
                // Small grace so a late-arriving backup candidate can still take over (this effect
                // is cancelled and restarted when candidates.size changes).
                delay(PlayerFallbackPolicy.ERROR_GRACE_MS)
                if (!autoFallbackTriggered) {
                    autoFallbackTriggered = true
                    latestOnFallbackToWebPlayer?.invoke()
                }
            }
        }
    }

    // Audio playing (position advancing) with no rendered video frame is the "sound but black
    // screen" embed failure mode. Give it a short grace period, then hand back to the web player.
    LaunchedEffect(controller, activeStream.url, hasWebFallback) {
        if (!hasWebFallback) return@LaunchedEffect
        var elapsedMs = 0L
        while (true) {
            delay(PlayerFallbackPolicy.WATCHDOG_TICK_MS)
            val active = controller ?: continue
            val state = active.state.value
            val result = PlayerFallbackPolicy.advanceNoVideoWatchdog(
                autoFallbackAvailable = latestOnFallbackToWebPlayer != null,
                alreadyTriggered = autoFallbackTriggered,
                errorMessage = state.errorMessage,
                isBuffering = state.isBuffering,
                isPlaying = state.isPlaying,
                hasRenderedVideoFrame = state.hasRenderedVideoFrame,
                positionMs = active.currentPositionMs(),
                hasAudioTrack = state.audioTracks.isNotEmpty(),
                elapsedMs = elapsedMs,
            )
            elapsedMs = result.accumulatedMs
            if (result.shouldFallback) {
                autoFallbackTriggered = true
                latestOnFallbackToWebPlayer?.invoke()
                return@LaunchedEffect
            }
        }
    }

    // Immersive fullscreen + keep screen awake while native player is active.
    // Phones use BEHAVIOR_DEFAULT so swiping up the real navigation bar updates
    // WindowInsets.navigationBars dynamically (controls slide up and back down with it).
    DisposableEffect(activity, isTv) {
        val window = activity?.window
        val initialBrightness = window?.attributes?.screenBrightness
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.systemBarsBehavior = if (isTv) {
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            }
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (window != null) {
                if (initialBrightness != null) {
                    val attrs = window.attributes
                    attrs.screenBrightness = initialBrightness
                    window.attributes = attrs
                }
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Re-hide mobile system bars (BOTH status/notification bar AND navigation bar) reliably
    // after swipe reveals, control auto-hide, orientation changes, and window refocus.
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    val isMobileStatusBarVisible = !isTv && WindowInsets.statusBars.getTop(density) > 0
    val isMobileNavBarVisible = !isTv && WindowInsets.navigationBars.getBottom(density) > 0
    val areMobileSystemBarsVisible = isMobileStatusBarVisible || isMobileNavBarVisible

    LaunchedEffect(activity, isTv, configuration.orientation, isWindowFocused) {
        if (isTv || !isWindowFocused) return@LaunchedEffect
        val window = activity?.window ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        delay(250L)
        if (!controlsVisible) {
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    LaunchedEffect(activity, isTv, controlsVisible, areMobileSystemBarsVisible) {
        if (isTv || !areMobileSystemBarsVisible || controlsVisible) return@LaunchedEffect
        val window = activity?.window ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        delay(2_500L)
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        // Retry once after OEM gesture animation settles so the top status bar never gets stuck.
        delay(350L)
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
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
            if (!isTv) {
                activity?.window?.let { window ->
                    WindowCompat.getInsetsController(window, window.decorView)
                        .hide(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    LaunchedEffect(hudEvent) {
        if (hudEvent != null) {
            delay(1_400L)
            hudEvent = null
            lastSeekDeltaSeconds = 0
        }
    }

    LaunchedEffect(controlsVisible, activeTrackDialog, showErrorDialog, showExternalPicker) {
        if (activeTrackDialog != null || showExternalPicker) return@LaunchedEffect
        if (showErrorDialog) {
            // Focus the error popup's primary action so D-pad navigation never gets trapped behind it.
            repeat(5) {
                if (runCatching { errorPrimaryFocusRequester.requestFocus() }.isSuccess) return@LaunchedEffect
                delay(32L)
            }
        } else if (controlsVisible) {
            runCatching { playPauseFocusRequester.requestFocus() }
        } else {
            runCatching { surfaceFocusRequester.requestFocus() }
        }
    }

    fun seekBy(deltaMs: Long) {
        val active = controller ?: return
        val dur = active.durationMs().takeIf { it > 0 } ?: progress.durationMs
        val target = (active.currentPositionMs() + deltaMs)
            .coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE)
        active.seekTo(target)
        progress.positionMs = target
        val now = SystemClock.elapsedRealtime()
        val deltaSec = (deltaMs / 1000L).toInt()
        val accumulated = accumulateSeekDeltaSeconds(
            previousDeltaSeconds = lastSeekDeltaSeconds,
            newDeltaSeconds = deltaSec,
            elapsedSinceLastSeekMs = now - lastSeekTimestampMs,
        )
        lastSeekDeltaSeconds = accumulated
        lastSeekTimestampMs = now
        hudEvent = PlayerHudEvent.Seek(
            deltaSeconds = accumulated,
            targetMs = target,
            durationMs = dur,
        )
        interactionNonce++
    }

    fun togglePlayPause() {
        val active = controller ?: return
        if (playbackState.isPlaying) {
            active.pause()
            hudEvent = PlayerHudEvent.PlayPause(
                isPlaying = false,
                positionMs = active.currentPositionMs(),
            )
        } else {
            active.play()
            hudEvent = PlayerHudEvent.PlayPause(
                isPlaying = true,
                positionMs = active.currentPositionMs(),
            )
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
        hudEvent = PlayerHudEvent.Message("Switching to ${candidates[nextIdx].displaySourceName}…")
        activeStreamUrl = candidates[nextIdx].url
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

    fun switchToBestAvailableCandidate() {
        if (candidates.size <= 1) return
        val bestIdx = candidates.indices
            .filter { idx ->
                val c = candidates[idx]
                c.url != activeStream.url &&
                    c.url !in failedCandidateUrls &&
                    !SourceHealthProbe.isRecentlyFailed(c)
            }
            .maxByOrNull { candidates[it].priorityScore }
        if (bestIdx != null) {
            switchToCandidate(bestIdx)
        } else {
            switchToNextAvailableCandidate()
        }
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
                var activeSide = VerticalGestureSide.NONE
                var lastAppliedVolume = -1
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        activeSide = resolveVerticalGestureSide(
                            touchX = offset.x,
                            widthPx = size.width.toFloat(),
                            touchY = offset.y,
                            heightPx = size.height.toFloat(),
                        )
                        if (activeSide == VerticalGestureSide.NONE) return@detectVerticalDragGestures
                        gestureState.isDragging = true
                        if (activeSide == VerticalGestureSide.BRIGHTNESS) {
                            val winBright = activity?.window?.attributes?.screenBrightness?.takeIf { it in 0f..1f }
                                ?: runCatching {
                                    android.provider.Settings.System.getInt(
                                        context.contentResolver,
                                        android.provider.Settings.System.SCREEN_BRIGHTNESS,
                                    ) / 255f
                                }.getOrNull()?.coerceIn(0.05f, 1f)
                            if (winBright != null) {
                                brightnessLevel = winBright
                            }
                            gestureState.isBrightness = true
                            gestureState.fraction = brightnessLevel
                        } else if (audioManager != null) {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            volumeDragFraction = curVol.toFloat() / maxVol.toFloat()
                            lastAppliedVolume = curVol
                            gestureState.isBrightness = false
                            gestureState.fraction = volumeDragFraction
                        }
                        gestureState.visible = true
                        gestureState.hideNonce++
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (activeSide == VerticalGestureSide.NONE) return@detectVerticalDragGestures
                        change.consume()
                        val delta = -dragAmount / (size.height.toFloat().coerceAtLeast(1f) * 0.65f)
                        if (activeSide == VerticalGestureSide.BRIGHTNESS) {
                            val win = activity?.window ?: return@detectVerticalDragGestures
                            brightnessLevel = (brightnessLevel + delta).coerceIn(0.05f, 1f)
                            val attrs = win.attributes
                            attrs.screenBrightness = brightnessLevel
                            win.attributes = attrs
                            gestureState.isBrightness = true
                            gestureState.fraction = brightnessLevel
                            gestureState.visible = true
                        } else if (audioManager != null) {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            volumeDragFraction = (volumeDragFraction + delta).coerceIn(0f, 1f)
                            val targetVol = kotlin.math.round(volumeDragFraction * maxVol).toInt().coerceIn(0, maxVol)
                            if (targetVol != lastAppliedVolume) {
                                lastAppliedVolume = targetVol
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                            }
                            gestureState.isBrightness = false
                            gestureState.fraction = volumeDragFraction
                            gestureState.visible = true
                        }
                    },
                    onDragEnd = {
                        activeSide = VerticalGestureSide.NONE
                        gestureState.isDragging = false
                        gestureState.hideNonce++
                    },
                    onDragCancel = {
                        activeSide = VerticalGestureSide.NONE
                        gestureState.isDragging = false
                        gestureState.hideNonce++
                    },
                )
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown ||
                    activeTrackDialog != null ||
                    showExternalPicker ||
                    showErrorDialog
                ) {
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
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f))
                    .border(1.dp, PlayerSpinnerBorderColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(34.dp),
                )
            }
        }

        hudEvent?.let { event ->
            PlayerHudPill(
                event = event,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (!isTv) {
            LaunchedEffect(gestureState.hideNonce, gestureState.isDragging) {
                if (gestureState.isDragging || !gestureState.visible) return@LaunchedEffect
                delay(650L)
                gestureState.visible = false
            }
            VerticalGestureGauge(
                state = gestureState,
                modifier = Modifier
                    .align(if (gestureState.isBrightness) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 24.dp),
            )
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
                        .windowInsetsPadding(
                            WindowInsets.navigationBars.union(WindowInsets.displayCutout),
                        )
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
                    // Top cinema bar: Back + Title/Badges on left; secondary actions (Aspect, External, Lock) on right
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PlayerTopScrim)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                            )
                            .padding(
                                horizontal = if (isTv) 36.dp else 18.dp,
                                vertical = if (isTv) 18.dp else 14.dp,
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
                                fontSize = if (isTv) 20.sp else 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                activeCandidate?.let {
                                    PlayerHudBadge(text = it.displaySourceName, accent = true)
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isTv) {
                                UniversalActionButton(
                                    label = activeAspect.label,
                                    icon = Icons.Filled.AspectRatio,
                                    onClick = {
                                        aspectIndex = (aspectIndex + 1) % NativeAspectMode.entries.size
                                        val mode = NativeAspectMode.entries[aspectIndex]
                                        controller?.setAspectMode(mode)
                                        hudEvent = PlayerHudEvent.Message("Screen: ${mode.label}")
                                        interactionNonce++
                                    },
                                )
                                UniversalActionButton(
                                    label = "External",
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    onClick = { openExternalPicker() },
                                )
                            } else {
                                UniversalIconButton(
                                    icon = Icons.Filled.AspectRatio,
                                    contentDescription = "Screen ratio: ${activeAspect.label}",
                                    onClick = {
                                        aspectIndex = (aspectIndex + 1) % NativeAspectMode.entries.size
                                        val mode = NativeAspectMode.entries[aspectIndex]
                                        controller?.setAspectMode(mode)
                                        hudEvent = PlayerHudEvent.Message("Screen: ${mode.label}")
                                        interactionNonce++
                                    },
                                )
                                UniversalIconButton(
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Open in external player",
                                    onClick = { openExternalPicker() },
                                )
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
                    }

                    // Compact 2-zone bottom bar: (1) timeline + timestamps, (2) unified transport & track pills
                    val optionPills = remember(
                        selectedQualityLabel,
                        candidates,
                        selectedAudioLabel,
                        playbackState.audioTracks.size,
                        selectedSubtitleLabel,
                        playbackState.subtitleTracks.size,
                        playbackSpeed,
                        liveSourceNotice,
                        onNextEpisode,
                    ) {
                        buildList {
                            val qualityBadge = if (candidates.size > 1) {
                                "$selectedQualityLabel • ${candidates.size}"
                            } else {
                                selectedQualityLabel
                            }
                            add(
                                PlayerOptionPill(
                                    key = "opt-quality-sources",
                                    label = qualityBadge,
                                    icon = Icons.Filled.HighQuality,
                                    onClick = { activeTrackDialog = TrackDialogType.QUALITY_AND_SOURCES },
                                ),
                            )
                            val audioBadge = if (playbackState.audioTracks.size > 1) {
                                "$selectedAudioLabel (${playbackState.audioTracks.size})"
                            } else {
                                selectedAudioLabel
                            }
                            add(
                                PlayerOptionPill(
                                    key = "opt-audio",
                                    label = audioBadge,
                                    icon = Icons.Filled.Audiotrack,
                                    onClick = { activeTrackDialog = TrackDialogType.AUDIO },
                                ),
                            )
                            val availableSubCount = (playbackState.subtitleTracks.size - 1).coerceAtLeast(0)
                            val subBadge = if (availableSubCount > 0) " ($availableSubCount)" else ""
                            add(
                                PlayerOptionPill(
                                    key = "opt-cc",
                                    label = "CC: $selectedSubtitleLabel$subBadge",
                                    icon = Icons.Filled.ClosedCaption,
                                    onClick = { activeTrackDialog = TrackDialogType.SUBTITLES },
                                ),
                            )
                            add(
                                PlayerOptionPill(
                                    key = "opt-speed",
                                    label = formatSpeed(playbackSpeed),
                                    icon = Icons.Filled.Speed,
                                    onClick = { activeTrackDialog = TrackDialogType.SPEED },
                                ),
                            )
                            if (candidates.size > 1) {
                                val hasBetter = !liveSourceNotice.isNullOrBlank()
                                add(
                                    PlayerOptionPill(
                                        key = "opt-next-source",
                                        label = if (hasBetter) "Better Server" else "Server",
                                        icon = Icons.Filled.SwapHoriz,
                                        highlight = hasBetter,
                                        onClick = {
                                            if (hasBetter) {
                                                switchToBestAvailableCandidate()
                                            } else {
                                                switchToNextAvailableCandidate()
                                            }
                                        },
                                    ),
                                )
                            }
                            if (onNextEpisode != null) {
                                add(
                                    PlayerOptionPill(
                                        key = "opt-next-ep",
                                        label = "Next Ep",
                                        icon = Icons.Filled.SkipNext,
                                        onClick = { onNextEpisode() },
                                    ),
                                )
                            }
                        }
                    }

                    // Follow the mobile 3-button / gesture nav bar dynamically: slides UP when
                    // the user reveals it and slides smoothly BACK DOWN when it hides.
                    val navBarBottomDp = if (isTv) {
                        0.dp
                    } else {
                        val insets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                        with(androidx.compose.ui.platform.LocalDensity.current) {
                            insets.getBottom(this).toDp()
                        }
                    }
                    val animatedBottomInset by androidx.compose.animation.core.animateDpAsState(
                        targetValue = navBarBottomDp,
                        animationSpec = tween(durationMillis = 180, easing = AppleTvEaseOut),
                        label = "playerNavBarBottomInset",
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(PlayerBottomScrim)
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                            )
                            .padding(bottom = animatedBottomInset)
                            .padding(
                                horizontal = if (isTv) 36.dp else 18.dp,
                                vertical = if (isTv) 16.dp else 12.dp,
                            ),
                        verticalArrangement = Arrangement.spacedBy(if (isTv) 10.dp else 8.dp),
                    ) {
                        PlayerTimelineSection(
                            progress = progress,
                            isScrubbing = isScrubbing,
                            scrubFraction = scrubFraction,
                            isTv = isTv,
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

                        if (isTv) {
                            // Single unified TV bottom row: compact transport on left, track pills on right
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    UniversalRepeatableIconButton(
                                        icon = Icons.Filled.Replay10,
                                        contentDescription = "Rewind 10s (hold to seek)",
                                        onStep = { seekBy(-10_000L) },
                                    )
                                    PlayerPrimaryButton(
                                        isPlaying = isPlaying,
                                        isTv = true,
                                        onClick = { togglePlayPause() },
                                        modifier = Modifier.focusRequester(playPauseFocusRequester),
                                    )
                                    UniversalRepeatableIconButton(
                                        icon = Icons.Filled.Forward10,
                                        contentDescription = "Forward 10s (hold to seek)",
                                        onStep = { seekBy(10_000L) },
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    optionPills.forEach { option ->
                                        key(option.key) {
                                            PlayerCompactPillButton(
                                                label = option.label,
                                                icon = option.icon,
                                                highlight = option.highlight,
                                                onClick = option.onClick,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            // Mobile compact layout: centered ±10s + Play/Pause, wrapped FlowRow keeps
                            // EVERY button visible on one screen with no horizontal scrolling.
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                UniversalRepeatableIconButton(
                                    icon = Icons.Filled.Replay10,
                                    contentDescription = "Rewind 10s (hold to seek)",
                                    onStep = { seekBy(-10_000L) },
                                )
                                PlayerPrimaryButton(
                                    isPlaying = isPlaying,
                                    isTv = false,
                                    onClick = { togglePlayPause() },
                                    modifier = Modifier.focusRequester(playPauseFocusRequester),
                                )
                                UniversalRepeatableIconButton(
                                    icon = Icons.Filled.Forward10,
                                    contentDescription = "Forward 10s (hold to seek)",
                                    onStep = { seekBy(10_000L) },
                                )
                            }
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                optionPills.forEach { option ->
                                    key(option.key) {
                                        PlayerCompactPillButton(
                                            label = option.label,
                                            icon = option.icon,
                                            highlight = option.highlight,
                                            onClick = option.onClick,
                                        )
                                    }
                                }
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

        if (showErrorDialog) {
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
                                    modifier = Modifier.focusRequester(errorPrimaryFocusRequester),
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
                                    modifier = Modifier.focusRequester(errorPrimaryFocusRequester),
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
                                    modifier = Modifier.focusRequester(errorPrimaryFocusRequester),
                                )
                            }
                        }
                        if (candidates.size > 1) {
                            UniversalActionButton(
                                label = "Switch Source (${candidates.size})",
                                onClick = { activeTrackDialog = TrackDialogType.QUALITY_AND_SOURCES },
                            )
                        }
                        // Browser sessions now auto-fallback to the web player before the error
                        // dialog can appear, so this dialog is only reachable for direct playback.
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
            val canBrowseServers = candidates.size > 1
            TrackPickerDialog(
                title = if (baseOptions.size > 1) {
                    "Audio Tracks (${baseOptions.size} available)"
                } else {
                    "Audio Tracks"
                },
                items = baseOptions,
                footerActionLabel = if (canBrowseServers) "Try another server" else null,
                footerActionSubtitle = if (canBrowseServers) {
                    "Other servers may have additional audio languages"
                } else {
                    null
                },
                onFooterAction = if (canBrowseServers) {
                    { activeTrackDialog = TrackDialogType.QUALITY_AND_SOURCES }
                } else {
                    null
                },
                onSelect = { chosen ->
                    if (chosen.id.isNotEmpty()) {
                        controller?.selectAudioTrack(chosen.id)
                        currentOnTrackPreferenceChanged(chosen.label, null)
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
            val availableSubCount = (options.size - 1).coerceAtLeast(0)
            val hasActiveSubtitle = options.drop(1).any { it.selected }
            val subtitleOffsetMs = playbackState.subtitleOffsetMs
            val defaultOffHint = if (
                preferences.preferredSubtitleLanguage.languageCode == null &&
                availableSubCount > 0 &&
                !hasActiveSubtitle
            ) {
                "Default subtitles are Off in Settings — pick a track below or set a default language."
            } else {
                null
            }
            TrackPickerDialog(
                title = if (availableSubCount > 0) {
                    "Captions / Subtitles ($availableSubCount available)"
                } else {
                    "Captions / Subtitles"
                },
                hintText = defaultOffHint,
                items = options,
                onSelect = { chosen ->
                    controller?.selectSubtitleTrack(chosen.id)
                    currentOnTrackPreferenceChanged(null, chosen.label)
                    activeTrackDialog = null
                    interactionNonce++
                },
                subtitleOffsetMs = if (hasActiveSubtitle) subtitleOffsetMs else null,
                onAdjustSubtitleOffset = if (hasActiveSubtitle) {
                    { deltaMs ->
                        controller?.adjustSubtitleOffset(deltaMs)
                        interactionNonce++
                    }
                } else {
                    null
                },
                onResetSubtitleOffset = if (hasActiveSubtitle) {
                    {
                        controller?.resetSubtitleOffset()
                        interactionNonce++
                    }
                } else {
                    null
                },
                footerActionLabel = if (onLoadOnlineSubtitles != null) "Load from OpenSubtitles\u2026" else null,
                footerActionSubtitle = if (onLoadOnlineSubtitles != null) {
                    "Ranked by FPS & release match to reduce drift"
                } else {
                    null
                },
                onFooterAction = if (onLoadOnlineSubtitles != null) {
                    { activeTrackDialog = TrackDialogType.ONLINE_SUBTITLES }
                } else {
                    null
                },
                onPickLocalFile = {
                    activeTrackDialog = null
                    runCatching { localSubtitleLauncher.launch(arrayOf("*/*")) }
                        .onFailure { hudEvent = PlayerHudEvent.Message("No file picker available on this device") }
                },
                onDismiss = { activeTrackDialog = null },
            )
        }
        TrackDialogType.ONLINE_SUBTITLES -> {
            val streamHint = remember(activeCandidate, title) {
                activeCandidate?.let {
                    listOfNotNull(it.title, it.qualityLabel, it.formatLabel).joinToString(" ")
                } ?: title
            }
            OnlineSubtitlePickerDialog(
                onLoad = { onLoadOnlineSubtitles?.invoke(streamHint) ?: emptyList() },
                onSelect = { sub ->
                    controller?.addExternalSubtitle(
                        url = sub.url,
                        mimeType = sub.mimeType,
                        label = sub.displayLabel,
                        language = sub.languageCode,
                    )
                    currentOnTrackPreferenceChanged(null, sub.displayLabel)
                    hudEvent = PlayerHudEvent.Message("Loaded subtitle: ${sub.languageLabel}")
                    activeTrackDialog = null
                    interactionNonce++
                },
                onDismiss = { activeTrackDialog = TrackDialogType.SUBTITLES },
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
            .tvClickable(onClick = onClick, pressedScale = 0.985f)
            .clip(shape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (isSelected && !isFocused) Color.White.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.08f),
                shape = shape,
            )
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = candidate.displaySourceName,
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

private data class PlayerOptionPill(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val highlight: Boolean = false,
    val onClick: () -> Unit,
)

private val PlayerPillShape = RoundedCornerShape(50)

/** Compact single-screen player pill so all controls stay visible without sideways scrolling. */
@Composable
private fun PlayerCompactPillButton(
    label: String,
    icon: ImageVector,
    highlight: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    var isFocused by remember { mutableStateOf(false) }
    val colorSpec = tween<Color>(durationMillis = 120, easing = AppleTvEaseOut)
    val bgColor = animatedFocusColor(
        targetValue = when {
            isFocused -> Color.White
            highlight -> Color(0xFF30D158).copy(alpha = 0.24f)
            else -> Color(0xFF0E0E12).copy(alpha = 0.72f)
        },
        animate = !isTv,
        animationSpec = colorSpec,
        label = "playerPillBg",
    )
    val fgColor = animatedFocusColor(
        targetValue = when {
            isFocused -> Color.Black
            highlight -> Color(0xFF66F08A)
            else -> Color.White.copy(alpha = 0.94f)
        },
        animate = !isTv,
        animationSpec = colorSpec,
        label = "playerPillFg",
    )
    val borderColor = animatedFocusColor(
        targetValue = when {
            isFocused -> Color.Transparent
            highlight -> Color(0xFF30D158).copy(alpha = 0.65f)
            else -> Color.White.copy(alpha = 0.14f)
        },
        animate = !isTv,
        animationSpec = colorSpec,
        label = "playerPillBorder",
    )
    Row(
        modifier = modifier
            .heightIn(min = 38.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 19.dp,
                focusedScale = 1.06f,
                ringWidth = 0.dp,
            )
            .tvClickable(onClick = onClick, pressedScale = 0.94f)
            .background(bgColor, PlayerPillShape)
            .border(1.dp, borderColor, PlayerPillShape)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fgColor,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            color = fgColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Primary playback control: solid white while paused or focused, frosted glass while playing.
 * Slightly larger than secondary seek controls so Play/Pause is the clear focal action.
 */
@Composable
private fun PlayerPrimaryButton(
    isPlaying: Boolean,
    isTv: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val solid = isFocused || !isPlaying
    val colorSpec = tween<Color>(durationMillis = 120, easing = AppleTvEaseOut)
    val containerColor = animatedFocusColor(
        targetValue = if (solid) Color.White else Color.Black.copy(alpha = 0.72f),
        animate = !isTv,
        animationSpec = colorSpec,
        label = "playerPrimaryBg",
    )
    val contentColor = animatedFocusColor(
        targetValue = if (solid) Color.Black else Color.White,
        animate = !isTv,
        animationSpec = colorSpec,
        label = "playerPrimaryFg",
    )
    val borderColor = animatedFocusColor(
        targetValue = if (solid) Color.Transparent else Color.White.copy(alpha = 0.30f),
        animate = !isTv,
        animationSpec = colorSpec,
        label = "playerPrimaryBorder",
    )
    val buttonSize = if (isTv) 58.dp else 52.dp
    val iconSize = if (isTv) 30.dp else 26.dp
    Box(
        modifier = modifier
            .size(buttonSize)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = buttonSize / 2,
                focusedScale = 1.08f,
                ringWidth = 0.dp,
            )
            .tvClickable(onClick = onClick, pressedScale = 0.92f)
            .background(containerColor, CircleShape)
            .border(1.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (isPlaying) "Pause" else "Play",
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun PlayerHudPill(
    event: PlayerHudEvent,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(PlayerHudShape)
            .background(Color(0xFF141418).copy(alpha = 0.90f))
            .border(1.dp, PlayerHudBorderColor, PlayerHudShape)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (event) {
            is PlayerHudEvent.Seek -> {
                val isForward = event.deltaSeconds >= 0
                val icon = when {
                    event.deltaSeconds == 10 -> Icons.Filled.Forward10
                    event.deltaSeconds == -10 -> Icons.Filled.Replay10
                    isForward -> Icons.Filled.FastForward
                    else -> Icons.Filled.FastRewind
                }
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
                val deltaLabel = if (isForward) "+${event.deltaSeconds}s" else "${event.deltaSeconds}s"
                Text(
                    text = deltaLabel,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                val durSuffix = if (event.durationMs > 0L) " / ${formatMs(event.durationMs)}" else ""
                Text(
                    text = "${formatMs(event.targetMs)}$durSuffix",
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
            is PlayerHudEvent.PlayPause -> {
                Icon(
                    imageVector = if (event.isPlaying) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = formatMs(event.positionMs),
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            is PlayerHudEvent.Message -> {
                Text(
                    text = event.text,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
    hintText: String? = null,
    subtitleOffsetMs: Long? = null,
    onAdjustSubtitleOffset: ((Long) -> Unit)? = null,
    onResetSubtitleOffset: (() -> Unit)? = null,
    onPickLocalFile: (() -> Unit)? = null,
    footerActionLabel: String? = null,
    footerActionSubtitle: String? = null,
    onFooterAction: (() -> Unit)? = null,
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
            if (!hintText.isNullOrBlank()) {
                Text(
                    text = hintText,
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 12.sp,
                )
            }
            if (subtitleOffsetMs != null && onAdjustSubtitleOffset != null) {
                val formattedOffset = formatSubtitleOffset(subtitleOffsetMs)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Subtitle Sync",
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = formattedOffset,
                            color = if (subtitleOffsetMs == 0L) Color.White.copy(alpha = 0.62f) else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SubtitleSyncButton(
                            label = "-0.5s",
                            onClick = { onAdjustSubtitleOffset(-500L) },
                            modifier = Modifier.weight(1f),
                        )
                        SubtitleSyncButton(
                            label = "Reset",
                            onClick = { onResetSubtitleOffset?.invoke() },
                            enabled = subtitleOffsetMs != 0L,
                            modifier = Modifier.weight(1f),
                        )
                        SubtitleSyncButton(
                            label = "+0.5s",
                            onClick = { onAdjustSubtitleOffset(500L) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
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
            if (onFooterAction != null && footerActionLabel != null) {
                UniversalDialogRow(
                    title = footerActionLabel,
                    subtitle = footerActionSubtitle,
                    isSelected = false,
                    onClick = onFooterAction,
                    modifier = Modifier.fillMaxWidth(),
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

@Composable
private fun OnlineSubtitlePickerDialog(
    onLoad: suspend () -> List<com.streamflow.app.integrations.subtitles.OnlineSubtitle>,
    onSelect: (com.streamflow.app.integrations.subtitles.OnlineSubtitle) -> Unit,
    onDismiss: () -> Unit,
) {
    var reloadNonce by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var subtitles by remember {
        mutableStateOf<List<com.streamflow.app.integrations.subtitles.OnlineSubtitle>>(emptyList())
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val retryFocus = remember { FocusRequester() }
    val firstSubFocus = remember { FocusRequester() }

    LaunchedEffect(reloadNonce) {
        isLoading = true
        errorMessage = null
        try {
            subtitles = onLoad()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            errorMessage = "Could not reach OpenSubtitles right now."
            subtitles = emptyList()
        } finally {
            isLoading = false
        }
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
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "OpenSubtitles",
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            when {
                isLoading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Searching subtitles\u2026",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 13.sp,
                        )
                    }
                }
                subtitles.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = errorMessage ?: "No online subtitles found for this title.",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 13.sp,
                        )
                        UniversalDialogRow(
                            title = "Retry",
                            subtitle = "Search OpenSubtitles again",
                            isSelected = false,
                            onClick = { reloadNonce++ },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(retryFocus),
                        )
                        LaunchedEffect(Unit) {
                            runCatching { retryFocus.requestFocus() }
                        }
                    }
                }
                else -> {
                    val availableLanguages = remember(subtitles) {
                        listOf("All") + subtitles.map { it.languageLabel }.distinct()
                    }
                    var selectedLang by remember(subtitles) { mutableStateOf("All") }
                    val filteredSubs = remember(subtitles, selectedLang) {
                        if (selectedLang == "All") subtitles else subtitles.filter { it.languageLabel == selectedLang }
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (availableLanguages.size > 2) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                availableLanguages.forEach { lang ->
                                    val active = lang == selectedLang
                                    var chipFocused by remember { mutableStateOf(false) }
                                    Box(
                                        modifier = Modifier
                                            .onFocusChanged { chipFocused = it.isFocused }
                                            .tvFocusEffect(
                                                focused = chipFocused,
                                                cornerRadius = 50.dp,
                                                focusedScale = 1.05f,
                                                ringWidth = 1.5.dp,
                                            )
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                when {
                                                    active -> Color.White
                                                    chipFocused -> Color.White.copy(alpha = 0.24f)
                                                    else -> Color.White.copy(alpha = 0.12f)
                                                },
                                            )
                                            .tvClickable(onClick = { selectedLang = lang })
                                            .padding(horizontal = 11.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            text = lang,
                                            color = if (active) Color.Black else Color.White.copy(alpha = 0.9f),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 300.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            filteredSubs.forEachIndexed { idx, sub ->
                                UniversalDialogRow(
                                    title = sub.languageLabel,
                                    subtitle = sub.detailLine ?: sub.releaseLabel ?: sub.fileName,
                                    isSelected = false,
                                    onClick = { onSelect(sub) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (idx == 0) Modifier.focusRequester(firstSubFocus) else Modifier),
                                )
                            }
                        }
                        LaunchedEffect(subtitles) {
                            runCatching { firstSubFocus.requestFocus() }
                        }
                    }
                }
            }
        }
    }
}

private fun formatSubtitleOffset(offsetMs: Long): String {
    if (offsetMs == 0L) return "0.0s"
    val seconds = offsetMs / 1000.0
    val sign = if (offsetMs > 0L) "+" else ""
    return "$sign${"%.1f".format(java.util.Locale.US, seconds)}s"
}

@Composable
private fun SubtitleSyncButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .tvFocusEffect(
                focused = focused && enabled,
                cornerRadius = 10.dp,
                focusedScale = 1.04f,
                ringWidth = 1.5.dp,
            )
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    !enabled -> Color.White.copy(alpha = 0.05f)
                    focused -> Color.White
                    else -> Color.White.copy(alpha = 0.14f)
                },
            )
            .then(if (enabled) Modifier.tvClickable(onClick = onClick) else Modifier)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = when {
                !enabled -> Color.White.copy(alpha = 0.35f)
                focused -> Color.Black
                else -> Color.White
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Stable
private class VerticalGestureOverlayState {
    var visible by mutableStateOf(false)
    var isDragging by mutableStateOf(false)
    var isBrightness by mutableStateOf(true)
    var fraction by mutableFloatStateOf(0f)
    var hideNonce by mutableIntStateOf(0)
}

@Composable
private fun VerticalGestureGauge(
    state: VerticalGestureOverlayState,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = state.visible,
        enter = fadeIn(tween(110)),
        exit = fadeOut(tween(180)),
        modifier = modifier,
    ) {
        val percent = kotlin.math.round(state.fraction.coerceIn(0f, 1f) * 100f).toInt()
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black.copy(alpha = 0.76f))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (state.isBrightness) Icons.Filled.Brightness6 else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = if (state.isBrightness) "Brightness" else "Volume",
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(104.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(state.fraction.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(50))
                        .background(Color.White),
                )
            }
            Text(
                text = "$percent%",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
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
    // Keep live drag position local so gliding at 60/120 Hz only redraws this bar (zero parent lag).
    var localDragging by remember { mutableStateOf(false) }
    var localFraction by remember { mutableFloatStateOf(0f) }
    val effectiveScrubbing = localDragging || isScrubbing
    val effectiveFraction = if (localDragging) localFraction else scrubFraction
    val timeline = computePlayerTimeline(
        positionMs = progress.positionMs,
        bufferedMs = progress.bufferedMs,
        durationMs = progress.durationMs,
        isScrubbing = effectiveScrubbing,
        scrubFraction = effectiveFraction,
    )
    val durationMs = progress.durationMs
    val displayPositionMs = if (effectiveScrubbing && durationMs > 0L) {
        (effectiveFraction * durationMs).toLong().coerceIn(0L, durationMs)
    } else {
        progress.positionMs.coerceAtLeast(0L)
    }
    val remainingText = if (durationMs > 0L) {
        "-${formatMs((durationMs - displayPositionMs).coerceAtLeast(0L))}"
    } else {
        "LIVE"
    }

    // Compact single timeline row: elapsed · smooth Canvas scrubber · remaining
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = formatMs(displayPositionMs),
            color = Color.White.copy(alpha = 0.88f),
            fontSize = if (isTv) 12.sp else 11.sp,
            fontWeight = FontWeight.SemiBold,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
        PlayerScrubBar(
            valueFraction = timeline.sliderFraction,
            bufferedFraction = timeline.bufferedFraction,
            isDragging = effectiveScrubbing,
            enabled = durationMs > 0L && !isTv,
            isTv = isTv,
            onDragStart = { fraction ->
                localDragging = true
                localFraction = fraction
                onScrub(fraction)
            },
            onDrag = { fraction ->
                localFraction = fraction
            },
            onDragEnd = { fraction ->
                localDragging = false
                localFraction = fraction
                val currentDuration = progress.durationMs
                onScrubFinished(
                    if (currentDuration > 0L) (fraction * currentDuration).toLong().coerceIn(0L, currentDuration) else null,
                )
            },
            onDragCancel = {
                localDragging = false
                onScrubFinished(null)
            },
            modifier = Modifier
                .weight(1f)
                .focusProperties { canFocus = false },
        )
        Text(
            text = remainingText,
            color = Color.White.copy(alpha = 0.68f),
            fontSize = if (isTv) 12.sp else 11.sp,
            fontWeight = FontWeight.Medium,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
        )
    }
}

/**
 * Custom Canvas timeline scrubber with a generous 44.dp touch target on mobile so users can
 * tap-to-seek or glide smoothly without fighting Material3 Slider padding or root gestures.
 */
@Composable
private fun PlayerScrubBar(
    valueFraction: Float,
    bufferedFraction: Float,
    isDragging: Boolean,
    enabled: Boolean,
    isTv: Boolean,
    onDragStart: (Float) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onDragCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDrag by rememberUpdatedState(onDrag)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnDragCancel by rememberUpdatedState(onDragCancel)

    val touchModifier = if (enabled) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                var lastFraction = computeScrubFraction(down.position.x, size.width.toFloat())
                latestOnDragStart(lastFraction)
                var released = false
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        change.consume()
                        lastFraction = computeScrubFraction(change.position.x, size.width.toFloat())
                        released = true
                        break
                    }
                    change.consume()
                    val nextFraction = computeScrubFraction(change.position.x, size.width.toFloat())
                    if (nextFraction != lastFraction) {
                        lastFraction = nextFraction
                        latestOnDrag(nextFraction)
                    }
                }
                if (released) {
                    latestOnDragEnd(lastFraction)
                } else {
                    latestOnDragCancel()
                }
            }
        }
    } else {
        Modifier
    }

    val trackHeightDp = if (isDragging) 6.dp else if (isTv) 4.dp else 4.5.dp
    val thumbRadiusDp = if (isDragging) 9.5.dp else if (isTv) 6.dp else 7.dp
    Box(
        modifier = modifier
            .height(if (isTv) 26.dp else 44.dp)
            .then(touchModifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(),
        ) {
            val trackHeight = trackHeightDp.toPx()
            val trackRadius = trackHeight / 2f
            val centerY = size.height / 2f
            val trackTop = centerY - trackHeight / 2f
            val width = size.width
            val safeValue = valueFraction.coerceIn(0f, 1f)
            val safeBuffered = bufferedFraction.coerceIn(safeValue, 1f)

            // Inactive background track
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(0f, trackTop),
                size = Size(width, trackHeight),
                cornerRadius = CornerRadius(trackRadius, trackRadius),
            )
            // Buffered segment
            if (safeBuffered > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.40f),
                    topLeft = Offset(0f, trackTop),
                    size = Size(width * safeBuffered, trackHeight),
                    cornerRadius = CornerRadius(trackRadius, trackRadius),
                )
            }
            // Active played segment
            if (safeValue > 0f) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(0f, trackTop),
                    size = Size(width * safeValue, trackHeight),
                    cornerRadius = CornerRadius(trackRadius, trackRadius),
                )
            }
            // Thumb
            val thumbRadius = thumbRadiusDp.toPx()
            val thumbX = (width * safeValue).coerceIn(thumbRadius, (width - thumbRadius).coerceAtLeast(thumbRadius))
            if (isDragging) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.28f),
                    radius = thumbRadius * 1.55f,
                    center = Offset(thumbX, centerY),
                )
            }
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = Offset(thumbX, centerY),
            )
        }
    }
}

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
