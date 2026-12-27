package com.streamflow.app.integrations.playback

import com.streamflow.app.playback.PlaybackRequest
import com.streamflow.app.playback.PlaybackResult

class PlaybackProviderRegistry(
    private val providers: List<NativePlaybackProvider> = listOf(
        DirectUrlPlaybackProvider(),
        WebViewPlaybackProvider(),
    ),
) {
    fun findSupportingProvider(request: PlaybackRequest): NativePlaybackProvider? {
        return providers.firstOrNull { it.supports(request) }
    }

    suspend fun resolveFirst(request: PlaybackRequest): PlaybackResult? {
        for (provider in providers) {
            if (!provider.supports(request)) continue
            val result = provider.resolve(request)
            if (result !is PlaybackResult.Unavailable) return result
        }
        return null
    }
}
