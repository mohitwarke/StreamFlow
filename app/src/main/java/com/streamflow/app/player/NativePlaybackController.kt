package com.streamflow.app.player

import android.content.Context
import android.view.View
import com.streamflow.app.playback.PlaybackDecisionState
import kotlinx.coroutines.flow.StateFlow

enum class NativeAspectMode(val label: String) {
    FIT("Fit"),
    ZOOM("Zoom"),
    STRETCH("Stretch"),
}

enum class PlayerTrackType {
    VIDEO,
    AUDIO,
    SUBTITLE,
}

data class PlayerTrackItem(
    val id: String,
    val label: String,
    val detail: String? = null,
    val selected: Boolean = false,
    val type: PlayerTrackType,
    val height: Int? = null,
)

data class NativePlayerState(
    val isPlaying: Boolean = true,
    val isBuffering: Boolean = true,
    /** True once ExoPlayer has rendered at least one video frame for the active source. */
    val hasRenderedVideoFrame: Boolean = false,
    val errorMessage: String? = null,
    val errorDecisionState: PlaybackDecisionState? = null,
    val compatibilityNotice: String? = null,
    val videoTracks: List<PlayerTrackItem> = emptyList(),
    val audioTracks: List<PlayerTrackItem> = emptyList(),
    val subtitleTracks: List<PlayerTrackItem> = emptyList(),
    val selectedVideoLabel: String = "Auto",
    val selectedAudioLabel: String = "Default",
    val selectedSubtitleLabel: String = "Off",
    val subtitleOffsetMs: Long = 0L,
    val playbackSpeed: Float = 1f,
)

interface NativePlaybackController {
    val state: StateFlow<NativePlayerState>

    fun createView(context: Context): View
    fun updateView(view: View)
    fun play()
    fun pause()
    fun togglePlayPause()
    fun seekTo(positionMs: Long)
    fun setSpeed(speed: Float)
    fun setAspectMode(mode: NativeAspectMode)
    fun selectVideoTrack(trackId: String)
    fun selectAudioTrack(trackId: String)
    fun selectSubtitleTrack(trackId: String)
    fun addLocalSubtitle(uri: android.net.Uri, mimeType: String, label: String) {}
    fun addExternalSubtitle(url: String, mimeType: String, label: String, language: String? = null) {}
    fun adjustSubtitleOffset(deltaMs: Long) {}
    fun resetSubtitleOffset() {}
    fun retry()
    fun currentPositionMs(): Long
    fun bufferedPositionMs(): Long
    fun durationMs(): Long
    fun release()
}

internal const val VIDEO_AUTO_TRACK_ID = "auto"
internal const val SUBTITLE_OFF_TRACK_ID = "off"
internal const val RESUME_POSITION_THRESHOLD_MS = 10_000L
