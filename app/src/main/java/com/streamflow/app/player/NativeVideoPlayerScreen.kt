package com.streamflow.app.player

import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.tv.TvActionButton
import kotlinx.coroutines.delay

private data class VideoQualityOption(
    val label: String,
    val height: Int,
    val group: Tracks.Group?,
    val trackIndex: Int,
)

private data class SubtitleOption(
    val label: String,
    val group: Tracks.Group?,
    val trackIndex: Int,
)

private enum class TrackDialogType {
    QUALITY,
    SUBTITLES,
}

@OptIn(UnstableApi::class)
@Composable
fun NativeVideoPlayerScreen(
    title: String,
    stream: DetectedMediaStream,
    onOpenExternalPicker: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }
    var seekHudText by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeTrackDialog by remember { mutableStateOf<TrackDialogType?>(null) }
    var qualityOptions by remember { mutableStateOf<List<VideoQualityOption>>(emptyList()) }
    var subtitleOptions by remember { mutableStateOf<List<SubtitleOption>>(emptyList()) }
    var selectedQualityLabel by remember { mutableStateOf("Auto") }
    var selectedSubtitleLabel by remember { mutableStateOf("Off") }
    var interactionNonce by remember { mutableLongStateOf(0L) }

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

        // Bounded buffer tuned for 2 GB RAM Android TV devices (Hisense A71F)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000,
                35_000,
                2_000,
                4_000,
            )
            .build()

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .setLoadControl(loadControl)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(stream.url))
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(exoPlayer, lifecycleOwner) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    errorMessage = null
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onTracksChanged(tracks: Tracks) {
                val qualities = mutableListOf(
                    VideoQualityOption(label = "Auto", height = Int.MAX_VALUE, group = null, trackIndex = -1),
                )
                val subtitles = mutableListOf(
                    SubtitleOption(label = "Off", group = null, trackIndex = -1),
                )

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
                            }
                        }
                    }
                }

                qualityOptions = listOf(qualities.first()) +
                    qualities.drop(1).sortedByDescending { it.height }
                subtitleOptions = subtitles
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
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration
            if (dur > 0) durationMs = dur
            delay(500L)
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, interactionNonce, activeTrackDialog) {
        if (controlsVisible && isPlaying && activeTrackDialog == null && errorMessage == null) {
            delay(4_000L)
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
        val target = (exoPlayer.currentPosition + deltaMs)
            .coerceIn(0L, if (durationMs > 0L) durationMs else Long.MAX_VALUE)
        exoPlayer.seekTo(target)
        currentPosMs = target
        val arrow = if (deltaMs > 0) "⏩ +${deltaMs / 1000}s" else "⏪ ${deltaMs / 1000}s"
        val durSuffix = if (durationMs > 0) " / ${formatMs(durationMs)}" else ""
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
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                controlsVisible = !controlsVisible
                interactionNonce++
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
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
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
                    .background(Color.Black.copy(alpha = 0.82f), RoundedCornerShape(14.dp))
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
            // Top title bar
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                PlayerControlButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Return to website",
                    onClick = onClose,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = StreamFlowColors.OnBackground,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Native Hardware Player • Quality: $selectedQualityLabel • CC: $selectedSubtitleLabel",
                        color = StreamFlowColors.Muted,
                        fontSize = 12.sp,
                    )
                }
            }

            // Bottom scrubber + controls
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.82f))
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(text = formatMs(currentPosMs), color = StreamFlowColors.OnBackground, fontSize = 13.sp)
                    Text(
                        text = if (durationMs > 0L) formatMs(durationMs) else "LIVE",
                        color = StreamFlowColors.Muted,
                        fontSize = 13.sp,
                    )
                }

                val fraction = if (durationMs > 0L) (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp),
                    color = StreamFlowColors.Primary,
                    trackColor = StreamFlowColors.SurfaceVariant,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlayerControlButton(
                            icon = Icons.Filled.Replay10,
                            contentDescription = "Rewind 10s",
                            onClick = { seekBy(-10_000L) },
                        )
                        PlayerControlButton(
                            icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            onClick = { togglePlayPause() },
                            modifier = Modifier.focusRequester(playPauseFocusRequester),
                        )
                        PlayerControlButton(
                            icon = Icons.Filled.Forward10,
                            contentDescription = "Forward 10s",
                            onClick = { seekBy(10_000L) },
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PlayerControlButton(
                            icon = Icons.Filled.HighQuality,
                            contentDescription = "Video Quality",
                            label = selectedQualityLabel,
                            onClick = { activeTrackDialog = TrackDialogType.QUALITY },
                        )
                        PlayerControlButton(
                            icon = Icons.Filled.ClosedCaption,
                            contentDescription = "Captions",
                            label = selectedSubtitleLabel,
                            onClick = { activeTrackDialog = TrackDialogType.SUBTITLES },
                        )
                        PlayerControlButton(
                            icon = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "External Player",
                            onClick = {
                                exoPlayer.pause()
                                onOpenExternalPicker()
                            },
                        )
                    }
                }
            }
        }

        if (errorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .background(StreamFlowColors.Surface, RoundedCornerShape(16.dp))
                        .padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Native Player Could Not Open Stream",
                        color = StreamFlowColors.OnBackground,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = errorMessage.orEmpty(),
                        color = StreamFlowColors.Muted,
                        fontSize = 14.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvActionButton(
                            label = "Retry",
                            isPrimary = true,
                            onClick = {
                                errorMessage = null
                                isBuffering = true
                                exoPlayer.prepare()
                                exoPlayer.play()
                            },
                        )
                        TvActionButton(
                            label = "External App",
                            isPrimary = false,
                            onClick = onOpenExternalPicker,
                        )
                        TvActionButton(
                            label = "Back to Site",
                            isPrimary = false,
                            onClick = onClose,
                        )
                    }
                }
            }
        }
    }

    when (activeTrackDialog) {
        TrackDialogType.QUALITY -> {
            TrackPickerDialog(
                title = "Select Video Quality",
                items = qualityOptions.map { it.label },
                selectedLabel = selectedQualityLabel,
                onSelect = { index ->
                    val chosen = qualityOptions.getOrNull(index) ?: return@TrackPickerDialog
                    val builder = exoPlayer.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    if (chosen.group != null && chosen.trackIndex >= 0) {
                        builder.addOverride(
                            TrackSelectionOverride(chosen.group.mediaTrackGroup, chosen.trackIndex),
                        )
                    }
                    exoPlayer.trackSelectionParameters = builder.build()
                    selectedQualityLabel = chosen.label
                    activeTrackDialog = null
                    interactionNonce++
                },
                onDismiss = { activeTrackDialog = null },
            )
        }
        TrackDialogType.SUBTITLES -> {
            TrackPickerDialog(
                title = "Select Captions / Subtitles",
                items = subtitleOptions.map { it.label },
                selectedLabel = selectedSubtitleLabel,
                onSelect = { index ->
                    val chosen = subtitleOptions.getOrNull(index) ?: return@TrackPickerDialog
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
        null -> Unit
    }
}

@Composable
private fun PlayerControlButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = StreamFlowColors.Surface,
            focusedContainerColor = StreamFlowColors.Primary,
            contentColor = StreamFlowColors.OnSurface,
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
        Row(
            modifier = Modifier.padding(horizontal = if (label != null) 14.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(22.dp),
            )
            if (label != null) {
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TrackPickerDialog(
    title: String,
    items: List<String>,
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
                .widthIn(min = 340.dp, max = 440.dp)
                .background(StreamFlowColors.Surface, RoundedCornerShape(16.dp))
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                color = StreamFlowColors.OnBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            items.forEachIndexed { index, label ->
                val isSelected = label == selectedLabel
                Surface(
                    onClick = { onSelect(index) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
                    shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(10.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (isSelected) StreamFlowColors.SurfaceVariant else StreamFlowColors.Background,
                        focusedContainerColor = StreamFlowColors.Primary,
                        contentColor = if (isSelected) StreamFlowColors.Primary else StreamFlowColors.OnSurface,
                        focusedContentColor = StreamFlowColors.OnPrimary,
                    ),
                    border = ClickableSurfaceDefaults.border(
                        focusedBorder = Border(
                            border = BorderStroke(2.dp, StreamFlowColors.FocusBorder),
                            shape = RoundedCornerShape(10.dp),
                        ),
                    ),
                ) {
                    Text(
                        text = if (isSelected) "✓  $label" else label,
                        fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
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
