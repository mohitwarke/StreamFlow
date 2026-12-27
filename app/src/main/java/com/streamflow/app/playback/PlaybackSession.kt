package com.streamflow.app.playback

import com.streamflow.app.browser.DetectedMediaStream

data class PlaybackSession(
    val decisionState: PlaybackDecisionState = PlaybackDecisionState.NO_VIDEO_STARTED,
    val activeStream: DetectedMediaStream? = null,
    val lastError: String? = null,
)
