package com.streamflow.app.player

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.DefaultVideoQuality
import com.streamflow.app.data.model.SubtitleStylePreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

private data class VideoOption(
    val id: String,
    val label: String,
    val detail: String? = null,
    val height: Int,
    val group: Tracks.Group? = null,
    val trackIndex: Int = -1,
)

private data class AudioOption(
    val id: String,
    val label: String,
    val detail: String?,
    val group: Tracks.Group,
    val trackIndex: Int,
)

private data class SubtitleOption(
    val id: String,
    val label: String,
    val group: Tracks.Group? = null,
    val trackIndex: Int = -1,
)

@OptIn(UnstableApi::class)
class Media3PlaybackController(
    context: Context,
    private val stream: DetectedMediaStream,
    private val preferences: BrowserPreferences,
    initialPositionMs: Long,
    savedAudioTrackLabel: String? = null,
    savedSubtitleTrackLabel: String? = null,
) : NativePlaybackController {

    private val autoQualityLabel = if (preferences.defaultVideoQuality == DefaultVideoQuality.AUTO) {
        "Auto"
    } else {
        "Auto (${preferences.defaultVideoQuality.label})"
    }

    private val exoPlayer = Media3PlayerFactory.create(
        context = context,
        stream = stream,
        preferences = preferences,
        initialPositionMs = initialPositionMs,
    )

    private val _state = MutableStateFlow(
        NativePlayerState(
            isPlaying = true,
            isBuffering = true,
            videoTracks = listOf(
                PlayerTrackItem(
                    id = VIDEO_AUTO_TRACK_ID,
                    label = autoQualityLabel,
                    selected = true,
                    type = PlayerTrackType.VIDEO,
                ),
            ),
            subtitleTracks = listOf(
                PlayerTrackItem(
                    id = SUBTITLE_OFF_TRACK_ID,
                    label = "Off",
                    selected = true,
                    type = PlayerTrackType.SUBTITLE,
                ),
            ),
            selectedVideoLabel = autoQualityLabel,
            selectedAudioLabel = "Default",
            selectedSubtitleLabel = "Off",
            playbackSpeed = 1f,
        ),
    )

    override val state: StateFlow<NativePlayerState> = _state

    private var playerView: PlayerView? = null
    private var aspectMode = NativeAspectMode.FIT
    private var selectedVideoId = VIDEO_AUTO_TRACK_ID
    private var selectedAudioId: String? = null
    private var selectedSubtitleId = SUBTITLE_OFF_TRACK_ID
    private var videoOptions = listOf(VideoOption(id = VIDEO_AUTO_TRACK_ID, label = autoQualityLabel, height = Int.MAX_VALUE))
    private var audioOptions = emptyList<AudioOption>()
    private var subtitleOptions = listOf(SubtitleOption(id = SUBTITLE_OFF_TRACK_ID, label = "Off"))
    private var compatibilityNotice: String? = null
    private var released = false
    private var pendingSavedAudioLabel: String? = savedAudioTrackLabel
    private var pendingSavedSubtitleLabel: String? = savedSubtitleTrackLabel
    private val localSubtitles = mutableListOf<LocalSubtitleConfig>()

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            _state.update { current ->
                when (playbackState) {
                    Player.STATE_BUFFERING -> current.copy(isBuffering = true)
                    Player.STATE_READY -> current.copy(
                        isBuffering = false,
                        errorMessage = null,
                        errorDecisionState = null,
                        isPlaying = exoPlayer.isPlaying,
                    )
                    else -> current.copy(isBuffering = false)
                }
            }
        }

        override fun onIsPlayingChanged(playing: Boolean) {
            _state.update { it.copy(isPlaying = playing) }
        }

        override fun onTracksChanged(tracks: Tracks) {
            rebuildTracks(tracks)
        }

        override fun onRenderedFirstFrame() {
            _state.update { it.copy(hasRenderedVideoFrame = true) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val mapped = PlayerErrorMapper.map(error)
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = mapped.userMessage,
                    errorDecisionState = mapped.decisionState,
                )
            }
        }
    }

    init {
        exoPlayer.addListener(listener)
    }

    override fun createView(context: Context): View {
        playerView?.let { return it }
        val view = PlayerView(context).apply {
            player = exoPlayer
            useController = false
            keepScreenOn = true
            subtitleView?.apply {
                setStyle(buildCaptionStyle(preferences.subtitleStylePreset))
                setApplyEmbeddedFontSizes(false)
                setFractionalTextSize(preferences.subtitleTextScale.fractionalSize)
                setBottomPaddingFraction(0.08f)
            }
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        applyAspectToView(view)
        playerView = view
        return view
    }

    override fun updateView(view: View) {
        val target = view as? PlayerView ?: return
        applyAspectToView(target)
        target.subtitleView?.apply {
            setStyle(buildCaptionStyle(preferences.subtitleStylePreset))
            setApplyEmbeddedFontSizes(false)
            setFractionalTextSize(preferences.subtitleTextScale.fractionalSize)
            setBottomPaddingFraction(0.08f)
        }
    }

    private fun applyAspectToView(view: PlayerView) {
        view.resizeMode = when (aspectMode) {
            NativeAspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            NativeAspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            NativeAspectMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        }
    }

    private fun rebuildTracks(tracks: Tracks) {
        val qualities = mutableListOf(
            VideoOption(id = VIDEO_AUTO_TRACK_ID, label = autoQualityLabel, height = Int.MAX_VALUE),
        )
        val audios = mutableListOf<AudioOption>()
        val subtitles = mutableListOf(
            SubtitleOption(id = SUBTITLE_OFF_TRACK_ID, label = "Off"),
        )
        var activeAudioId: String? = null
        var activeSubtitleId: String? = null
        val seenHeights = mutableSetOf<Int>()
        val trackInfos = mutableListOf<TrackFormatInfo>()

        tracks.groups.forEachIndexed { groupIndex, group ->
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> {
                    for (i in 0 until group.length) {
                        if (!group.isTrackSupported(i)) continue
                        val format = group.getTrackFormat(i)
                        if (format.height > 0 && seenHeights.add(format.height)) {
                            val qualityTag = when {
                                format.height >= 2160 -> "${format.height}p (4K)"
                                format.height >= 1440 -> "${format.height}p (2K)"
                                format.height >= 1080 -> "${format.height}p (Full HD)"
                                format.height >= 720 -> "${format.height}p (HD)"
                                else -> "${format.height}p (SD)"
                            }
                            val bitrateDetail = format.bitrate.takeIf { it > 0 }?.let { bps ->
                                val mbps = bps / 1_000_000.0
                                if (mbps >= 1.0) "%.1f Mbps".format(mbps) else "${bps / 1_000} kbps"
                            }
                            qualities.add(
                                VideoOption(
                                    id = "v:$groupIndex:$i",
                                    label = qualityTag,
                                    detail = listOfNotNull(bitrateDetail, format.codecs).joinToString(" • ").ifBlank { null },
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
                        val format = group.getTrackFormat(i)
                        val supported = group.isTrackSupported(i)
                        trackInfos.add(
                            TrackFormatInfo(
                                kind = TrackMediaKind.AUDIO,
                                sampleMimeType = format.sampleMimeType,
                                codecs = format.codecs,
                                isSelected = group.isTrackSelected(i),
                                isSupported = supported,
                            ),
                        )
                        if (!supported) continue
                        val lang = AudioTrackLabels.display(
                            label = format.label,
                            language = format.language,
                            index = audios.size + 1,
                        )
                        val channels = when {
                            format.channelCount >= 6 -> "5.1 Surround"
                            format.channelCount == 2 -> "Stereo"
                            format.channelCount == 1 -> "Mono"
                            else -> null
                        }
                        val id = "a:$groupIndex:$i"
                        audios.add(
                            AudioOption(
                                id = id,
                                label = lang,
                                detail = listOfNotNull(channels, format.codecs).joinToString(" • ").ifBlank { null },
                                group = group,
                                trackIndex = i,
                            ),
                        )
                        if (group.isTrackSelected(i)) activeAudioId = id
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (i in 0 until group.length) {
                        val format = group.getTrackFormat(i)
                        trackInfos.add(
                            TrackFormatInfo(
                                kind = TrackMediaKind.TEXT,
                                sampleMimeType = format.sampleMimeType,
                                codecs = format.codecs,
                                isSelected = group.isTrackSelected(i),
                                isSupported = group.isTrackSupported(i),
                            ),
                        )
                        val label = format.label
                            ?: format.language?.uppercase()
                            ?: "Captions ${subtitles.size}"
                        val id = "s:$groupIndex:$i"
                        subtitles.add(
                            SubtitleOption(
                                id = id,
                                label = label,
                                group = group,
                                trackIndex = i,
                            ),
                        )
                        if (group.isTrackSelected(i)) activeSubtitleId = id
                    }
                }
            }
        }

        compatibilityNotice = PlayerTrackCompatibility.buildCompatibilityNotice(
            tracks = trackInfos,
            ffmpegAudioAvailable = Media3PlayerFactory.isFfmpegAudioAvailable,
        )
        videoOptions = listOf(qualities.first()) + qualities.drop(1).sortedByDescending { it.height }
        audioOptions = audios
        subtitleOptions = subtitles
        if (selectedVideoId != VIDEO_AUTO_TRACK_ID && videoOptions.none { it.id == selectedVideoId }) {
            selectedVideoId = VIDEO_AUTO_TRACK_ID
        }
        selectedAudioId = activeAudioId
            ?: selectedAudioId?.takeIf { id -> audios.any { it.id == id } }
            ?: audios.firstOrNull()?.id
        val textDisabled = C.TRACK_TYPE_TEXT in exoPlayer.trackSelectionParameters.disabledTrackTypes
        selectedSubtitleId = activeSubtitleId
            ?: selectedSubtitleId.takeIf { id ->
                !textDisabled && id != SUBTITLE_OFF_TRACK_ID && subtitles.any { it.id == id }
            }
            ?: SUBTITLE_OFF_TRACK_ID

        // Apply one-shot saved per-series track preferences after the track list is discovered.
        pendingSavedAudioLabel?.let { wanted ->
            pendingSavedAudioLabel = null
            audios.firstOrNull { AudioTrackLabels.matchesPreference(wanted, it.label) }?.let { option ->
                applyAudioSelection(option)
            }
        }
        pendingSavedSubtitleLabel?.let { wanted ->
            pendingSavedSubtitleLabel = null
            if (wanted.equals("Off", ignoreCase = true)) {
                applySubtitleSelection(subtitles.first())
            } else {
                val match = subtitles.firstOrNull { it.label.equals(wanted, ignoreCase = true) }
                    ?: subtitles.drop(1).firstOrNull {
                        it.label.contains(wanted, ignoreCase = true) ||
                            wanted.contains(it.label, ignoreCase = true)
                    }
                match?.let { option -> applySubtitleSelection(option) }
            }
        }
        publishTracks()
    }

    private fun applyAudioSelection(option: AudioOption) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .addOverride(TrackSelectionOverride(option.group.mediaTrackGroup, option.trackIndex))
        exoPlayer.trackSelectionParameters = builder.build()
        selectedAudioId = option.id
    }

    private fun applySubtitleSelection(option: SubtitleOption) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (option.group == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.addOverride(TrackSelectionOverride(option.group.mediaTrackGroup, option.trackIndex))
        }
        exoPlayer.trackSelectionParameters = builder.build()
        selectedSubtitleId = option.id
    }

    private fun publishTracks() {
        val videos = videoOptions.map {
            PlayerTrackItem(
                id = it.id,
                label = it.label,
                detail = it.detail ?: if (it.id == VIDEO_AUTO_TRACK_ID) "Adaptive (adjusts to bandwidth)" else null,
                selected = it.id == selectedVideoId,
                type = PlayerTrackType.VIDEO,
                height = it.height,
            )
        }
        val audios = audioOptions.map {
            PlayerTrackItem(
                id = it.id,
                label = it.label,
                detail = it.detail,
                selected = it.id == selectedAudioId,
                type = PlayerTrackType.AUDIO,
            )
        }
        val subtitles = subtitleOptions.map {
            PlayerTrackItem(
                id = it.id,
                label = it.label,
                selected = it.id == selectedSubtitleId,
                type = PlayerTrackType.SUBTITLE,
            )
        }
        val videoLabel = videoOptions.firstOrNull { it.id == selectedVideoId }?.label ?: autoQualityLabel
        val audioLabel = audioOptions.firstOrNull { it.id == selectedAudioId }?.label ?: "Default"
        val subtitleLabel = subtitleOptions.firstOrNull { it.id == selectedSubtitleId }?.label ?: "Off"
        _state.update {
            it.copy(
                videoTracks = videos,
                audioTracks = audios,
                subtitleTracks = subtitles,
                selectedVideoLabel = videoLabel,
                selectedAudioLabel = audioLabel,
                selectedSubtitleLabel = subtitleLabel,
                compatibilityNotice = compatibilityNotice,
            )
        }
    }

    override fun play() {
        if (released) return
        exoPlayer.play()
        _state.update { it.copy(isPlaying = true) }
    }

    override fun pause() {
        if (released) return
        exoPlayer.pause()
        _state.update { it.copy(isPlaying = false) }
    }

    override fun togglePlayPause() {
        if (released) return
        if (exoPlayer.playWhenReady) pause() else play()
    }

    override fun seekTo(positionMs: Long) {
        if (released) return
        exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
    }

    override fun setSpeed(speed: Float) {
        if (released) return
        exoPlayer.playbackParameters = PlaybackParameters(speed)
        _state.update { it.copy(playbackSpeed = speed) }
    }

    override fun setAspectMode(mode: NativeAspectMode) {
        aspectMode = mode
        playerView?.let { applyAspectToView(it) }
    }

    override fun selectVideoTrack(trackId: String) {
        if (released) return
        val chosen = videoOptions.firstOrNull { it.id == trackId } ?: return
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (chosen.group != null && chosen.trackIndex >= 0) {
            builder
                .clearVideoSizeConstraints()
                .addOverride(TrackSelectionOverride(chosen.group.mediaTrackGroup, chosen.trackIndex))
        } else {
            val maxHeight = preferences.defaultVideoQuality.maxHeight
            if (maxHeight != null) {
                builder.setMaxVideoSize(Int.MAX_VALUE, maxHeight)
            } else {
                builder.clearVideoSizeConstraints()
            }
        }
        exoPlayer.trackSelectionParameters = builder.build()
        selectedVideoId = chosen.id
        publishTracks()
    }

    override fun selectAudioTrack(trackId: String) {
        if (released) return
        val chosen = audioOptions.firstOrNull { it.id == trackId } ?: return
        applyAudioSelection(chosen)
        publishTracks()
    }

    override fun selectSubtitleTrack(trackId: String) {
        if (released) return
        val chosen = subtitleOptions.firstOrNull { it.id == trackId } ?: return
        applySubtitleSelection(chosen)
        publishTracks()
    }

    override fun addLocalSubtitle(uri: android.net.Uri, mimeType: String, label: String) {
        if (released) return
        localSubtitles.removeAll { it.label == label }
        localSubtitles.add(LocalSubtitleConfig(uri.toString(), mimeType, label))
        val wasPlaying = exoPlayer.playWhenReady
        val resumePosMs = currentPositionMs()
        // Re-attach subtitle configurations and auto-select the newly loaded local track.
        pendingSavedSubtitleLabel = label
        exoPlayer.setMediaItem(
            Media3PlayerFactory.buildMediaItem(stream, localSubtitles.toList()),
            resumePosMs,
        )
        exoPlayer.prepare()
        if (wasPlaying) exoPlayer.play()
    }

    override fun retry() {
        if (released) return
        _state.update {
            it.copy(
                errorMessage = null,
                errorDecisionState = null,
                isBuffering = true,
                hasRenderedVideoFrame = false,
            )
        }
        exoPlayer.prepare()
        exoPlayer.play()
    }

    override fun currentPositionMs(): Long {
        if (released) return 0L
        return exoPlayer.currentPosition.coerceAtLeast(0L)
    }

    override fun bufferedPositionMs(): Long {
        if (released) return 0L
        return exoPlayer.bufferedPosition.coerceAtLeast(0L)
    }

    override fun durationMs(): Long {
        if (released) return 0L
        return exoPlayer.duration.coerceAtLeast(0L)
    }

    override fun release() {
        if (released) return
        released = true
        playerView?.player = null
        playerView = null
        exoPlayer.removeListener(listener)
        exoPlayer.release()
    }
}

@OptIn(UnstableApi::class)
internal fun buildCaptionStyle(preset: SubtitleStylePreset): CaptionStyleCompat {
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
