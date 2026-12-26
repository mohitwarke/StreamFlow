package com.streamflow.app.player

import android.app.Activity
import android.net.Uri
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.DefaultVideoQuality
import com.streamflow.app.data.model.SubtitleStylePreset
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalDialogRow
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.components.UniversalRepeatableIconButton
import com.streamflow.app.ui.theme.StreamFlowColors
import kotlinx.coroutines.delay

private data class VideoQualityOption(
    val label: String,
    val height: Int,
    val group: Tracks.Group?,
    val trackIndex: Int,
)

private data class AudioTrackOption(
    val label: String,
    val subtitle: String?,
    val group: Tracks.Group?,
    val trackIndex: Int,
)

private data class SubtitleOption(
    val label: String,
    val group: Tracks.Group?,
    val trackIndex: Int,
)

@OptIn(UnstableApi::class)
private enum class AspectResizeOption(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FILL("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL),
}

private enum class TrackDialogType {
    QUALITY,
    AUDIO,
    SUBTITLES,
    SPEED,
}

private val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

@OptIn(UnstableApi::class)
@Composable
fun NativeVideoPlayerScreen(
    title: String,
    stream: DetectedMediaStream,
    preferences: BrowserPreferences,
    initialPositionMs: Long = 0L,
    onProgressSaved: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onOpenExternalPicker: () -> Unit,
    onFallbackToWebPlayer: (() -> Unit)? = null,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val formFactor = LocalDeviceFormFactor.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    val autoQualityLabel = if (preferences.defaultVideoQuality == DefaultVideoQuality.AUTO) {
        "Auto"
    } else {
        "Auto (${preferences.defaultVideoQuality.label})"
    }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPosMs by remember { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var controlsVisible by remember { mutableStateOf(true) }
    var seekHudText by remember {
        mutableStateOf(
            if (initialPositionMs >= 10_000L) "Resumed at ${formatMs(initialPositionMs)}" else null,
        )
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeTrackDialog by remember { mutableStateOf<TrackDialogType?>(null) }

    var qualityOptions by remember { mutableStateOf<List<VideoQualityOption>>(emptyList()) }
    var audioOptions by remember { mutableStateOf<List<AudioTrackOption>>(emptyList()) }
    var subtitleOptions by remember { mutableStateOf<List<SubtitleOption>>(emptyList()) }

    var selectedQualityLabel by remember { mutableStateOf(autoQualityLabel) }
    var selectedAudioLabel by remember { mutableStateOf("Default") }
    var selectedSubtitleLabel by remember { mutableStateOf("Off") }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var aspectIndex by remember { mutableIntStateOf(0) }
    var interactionNonce by remember { mutableLongStateOf(0L) }

    val activeAspect = AspectResizeOption.entries[aspectIndex % AspectResizeOption.entries.size]

    val surfaceFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }

    val exoPlayer = remember(stream.url) {
        val headers = mutableMapOf<String, String>()
        if (!stream.refererUrl.isNullOrBlank()) headers["Referer"] = stream.refererUrl
        if (!stream.originUrl.isNullOrBlank()) headers["Origin"] = stream.originUrl
        if (!stream.cookieHeader.isNullOrBlank()) headers["Cookie"] = stream.cookieHeader

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(stream.userAgent)
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

        // Bounded buffer tuned for 2 GB RAM Android TV devices (Hisense A71F) with fast startup
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                12_000,
                30_000,
                1_000,
                2_000,
            )
            .build()

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .setLoadControl(loadControl)
            .build()
            .apply {
                val trackParamsBuilder = trackSelectionParameters.buildUpon()
                preferences.defaultVideoQuality.maxHeight?.let { maxHeight ->
                    trackParamsBuilder.setMaxVideoSize(Int.MAX_VALUE, maxHeight)
                }
                preferences.preferredAudioLanguage.languageCode?.let { lang ->
                    trackParamsBuilder.setPreferredAudioLanguage(lang)
                }
                val subLang = preferences.preferredSubtitleLanguage.languageCode
                if (subLang == null) {
                    trackParamsBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                } else {
                    trackParamsBuilder
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setPreferredTextLanguage(subLang)
                }
                trackSelectionParameters = trackParamsBuilder.build()

                val subtitleConfigs = stream.subtitleTracks.map { sub ->
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                        .setMimeType(sub.mimeType)
                        .setLanguage(sub.language)
                        .setLabel(sub.label)
                        .build()
                }
                val mediaItem = MediaItem.Builder()
                    .setUri(stream.url)
                    .setSubtitleConfigurations(subtitleConfigs)
                    .build()

                setMediaItem(mediaItem)
                if (initialPositionMs >= 10_000L) {
                    seekTo(initialPositionMs)
                }
                playWhenReady = true
                prepare()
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

    DisposableEffect(exoPlayer, lifecycleOwner) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    errorMessage = null
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onTracksChanged(tracks: Tracks) {
                val qualities = mutableListOf(
                    VideoQualityOption(label = autoQualityLabel, height = Int.MAX_VALUE, group = null, trackIndex = -1),
                )
                val audios = mutableListOf<AudioTrackOption>()
                val subtitles = mutableListOf(
                    SubtitleOption(label = "Off", group = null, trackIndex = -1),
                )

                var activeAudio: String? = null
                var activeSubtitle: String? = null
                val seenHeights = mutableSetOf<Int>()
                tracks.groups.forEach { group ->
                    when (group.type) {
                        C.TRACK_TYPE_VIDEO -> {
                            for (i in 0 until group.length) {
                                if (!group.isTrackSupported(i)) continue
                                val format = group.getTrackFormat(i)
                                if (format.height > 0 && seenHeights.add(format.height)) {
                                    qualities.add(
                                        VideoQualityOption(
                                            label = "${format.height}p",
                                            height = format.height,
                                            group = group,
                                            trackIndex = i,
                                        ),
                                    )
                                }
                            }
                        }
                        C.TRACK_TYPE_AUDIO -> {
                            for (i in 0 until group.length) {
                                if (!group.isTrackSupported(i)) continue
                                val format = group.getTrackFormat(i)
                                val lang = format.label
                                    ?: format.language?.uppercase()
                                    ?: "Track ${audios.size + 1}"
                                val channels = when {
                                    format.channelCount >= 6 -> "5.1 Surround"
                                    format.channelCount == 2 -> "Stereo"
                                    format.channelCount == 1 -> "Mono"
                                    else -> null
                                }
                                audios.add(
                                    AudioTrackOption(
                                        label = lang,
                                        subtitle = listOfNotNull(channels, format.codecs).joinToString(" • ").ifBlank { null },
                                        group = group,
                                        trackIndex = i,
                                    ),
                                )
                                if (group.isTrackSelected(i)) {
                                    activeAudio = lang
                                }
                            }
                        }
                        C.TRACK_TYPE_TEXT -> {
                            for (i in 0 until group.length) {
                                val format = group.getTrackFormat(i)
                                val label = format.label
                                    ?: format.language?.uppercase()
                                    ?: "Captions ${subtitles.size}"
                                subtitles.add(
                                    SubtitleOption(
                                        label = label,
                                        group = group,
                                        trackIndex = i,
                                    ),
                                )
                                if (group.isTrackSelected(i)) {
                                    activeSubtitle = label
                                }
                            }
                        }
                    }
                }

                qualityOptions = listOf(qualities.first()) +
                    qualities.drop(1).sortedByDescending { it.height }
                audioOptions = audios
                subtitleOptions = subtitles
                if (activeAudio != null) selectedAudioLabel = activeAudio!!
                selectedSubtitleLabel = activeSubtitle ?: "Off"
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                errorMessage = error.localizedMessage ?: "Unable to play this stream natively."
                controlsVisible = true
            }
        }
        exoPlayer.addListener(listener)

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                onProgressSaved(
                    exoPlayer.currentPosition.coerceAtLeast(0L),
                    exoPlayer.duration.coerceAtLeast(0L),
                )
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            onProgressSaved(
                exoPlayer.currentPosition.coerceAtLeast(0L),
                exoPlayer.duration.coerceAtLeast(0L),
            )
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Periodically persist playback progress every 10s without triggering UI recomposition.
    LaunchedEffect(exoPlayer, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            delay(10_000L)
            onProgressSaved(
                exoPlayer.currentPosition.coerceAtLeast(0L),
                exoPlayer.duration.coerceAtLeast(0L),
            )
        }
    }

    // Only poll playback time while controls are visible so idle playback does 0 Compose recompositions/sec.
    LaunchedEffect(exoPlayer, controlsVisible, isScrubbing) {
        if (!controlsVisible || isScrubbing) return@LaunchedEffect
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration
            if (dur > 0) durationMs = dur
            delay(500L)
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, interactionNonce, activeTrackDialog, isScrubbing) {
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
        val dur = exoPlayer.duration.takeIf { it > 0 } ?: durationMs
        val target = (exoPlayer.currentPosition + deltaMs)
            .coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE)
        exoPlayer.seekTo(target)
        currentPosMs = target
        val arrow = if (deltaMs > 0) "⏩ +${deltaMs / 1000}s" else "⏪ ${deltaMs / 1000}s"
        val durSuffix = if (dur > 0) " / ${formatMs(dur)}" else ""
        seekHudText = "$arrow   ${formatMs(target)}$durSuffix"
        interactionNonce++
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            seekHudText = "⏸  ${formatMs(exoPlayer.currentPosition)}"
        } else {
            exoPlayer.play()
            seekHudText = "▶  ${formatMs(exoPlayer.currentPosition)}"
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
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    keepScreenOn = true
                    resizeMode = activeAspect.resizeMode
                    subtitleView?.apply {
                        setStyle(buildCaptionStyle(preferences.subtitleStylePreset))
                        setFractionalTextSize(preferences.subtitleTextScale.fractionalSize)
                    }
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = { view ->
                view.resizeMode = activeAspect.resizeMode
                view.subtitleView?.apply {
                    setStyle(buildCaptionStyle(preferences.subtitleStylePreset))
                    setFractionalTextSize(preferences.subtitleTextScale.fractionalSize)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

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
                        Text(
                            text = "Quality: $selectedQualityLabel • Audio: $selectedAudioLabel • CC: $selectedSubtitleLabel • ${formatSpeed(playbackSpeed)}",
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
                                exoPlayer.seekTo(target)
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

                    // Row 2: Scrollable player option pills (Quality, Audio, Captions, Speed, Aspect, External)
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
                            UniversalActionButton(
                                label = "Audio: $selectedAudioLabel",
                                icon = Icons.Filled.Audiotrack,
                                onClick = { activeTrackDialog = TrackDialogType.AUDIO },
                            )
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
                                    aspectIndex = (aspectIndex + 1) % AspectResizeOption.entries.size
                                    seekHudText = "Screen: ${AspectResizeOption.entries[aspectIndex].label}"
                                    interactionNonce++
                                },
                            )
                        }
                        item(key = "opt-external") {
                            UniversalActionButton(
                                label = "External",
                                icon = Icons.AutoMirrored.Filled.OpenInNew,
                                onClick = {
                                    exoPlayer.pause()
                                    onOpenExternalPicker()
                                },
                            )
                        }
                    }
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
                        text = errorMessage.orEmpty(),
                        color = StreamFlowColors.Muted,
                        fontSize = 13.sp,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            UniversalActionButton(
                                label = "Retry",
                                isPrimary = true,
                                onClick = {
                                    errorMessage = null
                                    isBuffering = true
                                    exoPlayer.prepare()
                                    exoPlayer.play()
                                },
                            )
                        }
                        if (onFallbackToWebPlayer != null) {
                            item {
                                UniversalActionButton(
                                    label = "Use Web Player",
                                    onClick = onFallbackToWebPlayer,
                                )
                            }
                        }
                        item {
                            UniversalActionButton(
                                label = "External App",
                                onClick = onOpenExternalPicker,
                            )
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

    when (activeTrackDialog) {
        TrackDialogType.QUALITY -> {
            val options = qualityOptions.ifEmpty {
                listOf(VideoQualityOption(autoQualityLabel, Int.MAX_VALUE, null, -1))
            }
            TrackPickerDialog(
                title = "Select Video Quality",
                items = options.map { it.label to null },
                selectedLabel = selectedQualityLabel,
                onSelect = { index ->
                    val chosen = options.getOrNull(index) ?: return@TrackPickerDialog
                    val builder = exoPlayer.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    if (chosen.group != null && chosen.trackIndex >= 0) {
                        builder
                            .clearVideoSizeConstraints()
                            .addOverride(
                                TrackSelectionOverride(chosen.group.mediaTrackGroup, chosen.trackIndex),
                            )
                    } else {
                        val maxHeight = preferences.defaultVideoQuality.maxHeight
                        if (maxHeight != null) {
                            builder.setMaxVideoSize(Int.MAX_VALUE, maxHeight)
                        } else {
                            builder.clearVideoSizeConstraints()
                        }
                    }
                    exoPlayer.trackSelectionParameters = builder.build()
                    selectedQualityLabel = chosen.label
                    activeTrackDialog = null
                    interactionNonce++
                },
                onDismiss = { activeTrackDialog = null },
            )
        }
        TrackDialogType.AUDIO -> {
            val options = audioOptions.ifEmpty {
                listOf(AudioTrackOption("Default Audio", "Only one audio track in this stream", null, -1))
            }
            TrackPickerDialog(
                title = "Select Audio Track",
                items = options.map { it.label to it.subtitle },
                selectedLabel = selectedAudioLabel,
                onSelect = { index ->
                    val chosen = options.getOrNull(index) ?: return@TrackPickerDialog
                    if (chosen.group != null && chosen.trackIndex >= 0) {
                        val builder = exoPlayer.trackSelectionParameters.buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                            .addOverride(
                                TrackSelectionOverride(chosen.group.mediaTrackGroup, chosen.trackIndex),
                            )
                        exoPlayer.trackSelectionParameters = builder.build()
                        selectedAudioLabel = chosen.label
                    }
                    activeTrackDialog = null
                    interactionNonce++
                },
                onDismiss = { activeTrackDialog = null },
            )
        }
        TrackDialogType.SUBTITLES -> {
            val options = subtitleOptions.ifEmpty {
                listOf(SubtitleOption("Off", null, -1))
            }
            TrackPickerDialog(
                title = "Select Captions / Subtitles",
                items = options.map { it.label to null },
                selectedLabel = selectedSubtitleLabel,
                onSelect = { index ->
                    val chosen = options.getOrNull(index) ?: return@TrackPickerDialog
                    val builder = exoPlayer.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    if (chosen.group == null) {
                        builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    } else {
                        builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        builder.addOverride(
                            TrackSelectionOverride(chosen.group.mediaTrackGroup, chosen.trackIndex),
                        )
                    }
                    exoPlayer.trackSelectionParameters = builder.build()
                    selectedSubtitleLabel = chosen.label
                    activeTrackDialog = null
                    interactionNonce++
                },
                onDismiss = { activeTrackDialog = null },
            )
        }
        TrackDialogType.SPEED -> {
            TrackPickerDialog(
                title = "Playback Speed",
                items = PLAYBACK_SPEEDS.map { formatSpeed(it) to null },
                selectedLabel = formatSpeed(playbackSpeed),
                onSelect = { index ->
                    val speed = PLAYBACK_SPEEDS.getOrNull(index) ?: 1.0f
                    playbackSpeed = speed
                    exoPlayer.playbackParameters = PlaybackParameters(speed)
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
    items: List<Pair<String, String?>>,
    selectedLabel: String,
    onSelect: (Int) -> Unit,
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
            items.forEachIndexed { index, (label, subtitle) ->
                UniversalDialogRow(
                    title = label,
                    subtitle = subtitle,
                    isSelected = label == selectedLabel,
                    onClick = { onSelect(index) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
private fun buildCaptionStyle(preset: SubtitleStylePreset): CaptionStyleCompat {
    return when (preset) {
        SubtitleStylePreset.WHITE_TRANSLUCENT -> CaptionStyleCompat(
            android.graphics.Color.WHITE,
            android.graphics.Color.argb(160, 0, 0, 0),
            android.graphics.Color.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_NONE,
            android.graphics.Color.BLACK,
            null,
        )
        SubtitleStylePreset.YELLOW_BLACK -> CaptionStyleCompat(
            android.graphics.Color.rgb(253, 224, 71),
            android.graphics.Color.argb(220, 0, 0, 0),
            android.graphics.Color.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
            android.graphics.Color.BLACK,
            null,
        )
        SubtitleStylePreset.WHITE_OUTLINE -> CaptionStyleCompat(
            android.graphics.Color.WHITE,
            android.graphics.Color.TRANSPARENT,
            android.graphics.Color.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_OUTLINE,
            android.graphics.Color.BLACK,
            null,
        )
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
