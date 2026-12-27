package com.streamflow.app.integrations.playback

import com.streamflow.app.playback.PlaybackRequest
import com.streamflow.app.playback.PlaybackResult

interface NativePlaybackProvider {
    val providerId: String
    val displayName: String
    fun supports(request: PlaybackRequest): Boolean
    suspend fun resolve(request: PlaybackRequest): PlaybackResult
}
