package com.streamflow.app.playback

import com.streamflow.app.browser.BrowserState
import com.streamflow.app.browser.MediaRequestObserver
import com.streamflow.app.browser.StreamUrlClassifier
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.embeds.EmbedProviderRegistry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackCompatibilityAndManagerTest {

    @Test
    fun classifiesDirectStreamsAndRejectsBlobUrls() {
        assertEquals(StreamFormat.HLS, StreamUrlClassifier.classify("https://cdn.example.com/master.m3u8"))
        assertEquals(StreamFormat.DASH, StreamUrlClassifier.classify("https://cdn.example.com/manifest.mpd"))
        assertEquals(StreamFormat.MP4, StreamUrlClassifier.classify("https://cdn.example.com/video.mp4"))
        assertEquals(StreamFormat.WEBM, StreamUrlClassifier.classify("https://cdn.example.com/video.webm"))
        assertEquals(StreamFormat.BLOB_OR_MSE, StreamUrlClassifier.classify("blob:https://example.com/1234"))

        assertTrue(PlaybackCompatibilityChecker.isNativePlaybackCompatible("https://cdn.example.com/master.m3u8"))
        assertFalse(PlaybackCompatibilityChecker.isNativePlaybackCompatible("blob:https://example.com/1234"))
        assertEquals(
            PlaybackDecisionState.NO_DIRECT_STREAM_EXPOSED,
            PlaybackCompatibilityChecker.decideState("blob:https://example.com/1234"),
        )
    }

    @Test
    fun mediaRequestObserverCapturesSubtitlesAndPrefersMasterPlaylist() {
        val observer = MediaRequestObserver()
        var state = BrowserState(currentUrl = "https://player.example.com/watch")

        state = observer.processRequest(
            currentState = state,
            requestUrl = "blob:https://player.example.com/abc",
            requestHeaders = emptyMap(),
            userAgent = "UA",
        )
        assertEquals(PlaybackDecisionState.NO_DIRECT_STREAM_EXPOSED, state.decisionState)
        assertNull(state.detectedMediaStream)

        state = observer.processRequest(
            currentState = state,
            requestUrl = "https://cdn.example.com/subs/en.vtt",
            requestHeaders = emptyMap(),
            userAgent = "UA",
        )
        assertEquals(1, state.detectedSubtitles.size)

        state = observer.processRequest(
            currentState = state,
            requestUrl = "https://cdn.example.com/master.m3u8",
            requestHeaders = mapOf("Referer" to "https://player.example.com/watch"),
            userAgent = "UA",
        )
        assertEquals(PlaybackDecisionState.COMPATIBLE_STREAM_DETECTED, state.decisionState)
        assertEquals("https://cdn.example.com/master.m3u8", state.detectedMediaStream?.url)
        assertEquals(1, state.detectedMediaStream?.subtitleTracks?.size)
    }

    @Test
    fun playbackManagerRoutesDirectStreamsToNativeAndEmbedsToWebView() = runTest {
        val manager = PlaybackManager()

        val directResult = manager.resolve(
            PlaybackRequest(
                title = "Tears of Steel",
                contentType = ContentType.MOVIE,
                directStreamUrl = "https://demo.unified-streaming.com/video.m3u8",
            ),
        )
        assertTrue(directResult is PlaybackResult.NativeStream)

        val vidsrc = EmbedProviderRegistry.providers.first { it.id == "vidsrc" }
        val embedResult = manager.resolve(
            PlaybackRequest(
                title = "Inception",
                contentType = ContentType.MOVIE,
                embedProvider = vidsrc,
                imdbId = "tt1375666",
            ),
        )
        assertTrue(embedResult is PlaybackResult.WebViewFallback)
        val fallback = embedResult as PlaybackResult.WebViewFallback
        assertTrue(fallback.launchRequest.isEmbedPlayer)
        assertEquals("https://vidsrc.mov/embed/movie/tt1375666", fallback.launchRequest.url)
    }
}
