package com.streamflow.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalPlayerLauncherTest {

    @Test
    fun detectsDirectHttpMediaStreamsOnly() {
        assertTrue(ExternalPlayerLauncher.isDirectMediaUrl("https://cdn.example.com/hls/master.m3u8?token=abc"))
        assertTrue(ExternalPlayerLauncher.isDirectMediaUrl("https://cdn.example.com/video/movie.mp4"))
        assertTrue(ExternalPlayerLauncher.isDirectMediaUrl("https://cdn.example.com/dash/stream.mpd"))

        assertFalse(ExternalPlayerLauncher.isDirectMediaUrl("https://cinejoy.pk/movies/123"))
        assertFalse(ExternalPlayerLauncher.isDirectMediaUrl("https://cdn.example.com/hls/seg-42.mp4"))
        assertFalse(ExternalPlayerLauncher.isDirectMediaUrl("https://cdn.example.com/dash/init.mp4"))
        assertFalse(ExternalPlayerLauncher.isDirectMediaUrl("blob:https://cinejoy.pk/1234-5678"))
        assertFalse(ExternalPlayerLauncher.isDirectMediaUrl("file:///sdcard/movie.mp4"))
        assertFalse(ExternalPlayerLauncher.isDirectMediaUrl(null))

        assertTrue(ExternalPlayerLauncher.isMasterPlaylist("https://cdn.example.com/hls/master.m3u8"))
        assertFalse(ExternalPlayerLauncher.isMasterPlaylist("https://cdn.example.com/video/movie.mp4"))

        // Master playlist must outrank single-resolution variant sub-playlists
        assertTrue(
            ExternalPlayerLauncher.streamPriorityScore("https://cdn.example.com/hls/master.m3u8") >
                ExternalPlayerLauncher.streamPriorityScore("https://cdn.example.com/hls/720p/index.m3u8"),
        )
        assertFalse(ExternalPlayerLauncher.isDirectMediaUrl("https://cdn.example.com/hls/audio_en.m3u8"))

        // Proxied HLS endpoints (e.g. flixer.gd / multi-server embeds) must be detected
        val proxied = "https://proxy.example.com/m3u8-proxy?url=https%3A%2F%2Fserver2.cdn%2Fmaster.m3u8"
        assertTrue(ExternalPlayerLauncher.isDirectMediaUrl(proxied))
        assertTrue(ExternalPlayerLauncher.isDirectMediaUrl("https://cdn.example.com/hls/master"))
        assertTrue(ExternalPlayerLauncher.isDirectMediaUrl("https://cdn.example.com/stream?type=application/x-mpegurl"))
        assertTrue(ExternalPlayerLauncher.isDirectMediaUrl("https://cdn.example.com/api/playlist?id=42"))
        assertTrue(ExternalPlayerLauncher.isDirectMediaUrl("https://cdn.example.com/v/99?ext=m3u8"))

        // Multi-server switching must replace Server 1's stream with Server 2's stream,
        // while still protecting Server 1's master.m3u8 from Server 1's own 720p sub-playlist
        val server1Master = "https://server1.cdn/hls/master.m3u8"
        val server1Variant = "https://server1.cdn/hls/720p/index.m3u8"
        val server2Master = "https://server2.cdn/hls/master.m3u8"
        assertFalse(ExternalPlayerLauncher.shouldReplaceDetectedStream(server1Master, server1Variant))
        assertTrue(ExternalPlayerLauncher.shouldReplaceDetectedStream(server1Master, server2Master))
        assertTrue(ExternalPlayerLauncher.shouldReplaceDetectedStream(server1Master, proxied))
    }

    @Test
    fun detectsExternalSubtitleTracksAndIgnoresThumbnailSprites() {
        val enVtt = ExternalPlayerLauncher.detectSubtitleTrack("https://cdn.example.com/subs/english.vtt?token=1")
        assertEquals("English", enVtt?.label)
        assertEquals("en", enVtt?.language)
        assertEquals("text/vtt", enVtt?.mimeType)

        val hiSrt = ExternalPlayerLauncher.detectSubtitleTrack("https://cdn.example.com/tracks/hi.srt")
        assertEquals("Hindi", hiSrt?.label)
        assertEquals("hi", hiSrt?.language)
        assertEquals("application/x-subrip", hiSrt?.mimeType)

        assertEquals(null, ExternalPlayerLauncher.detectSubtitleTrack("https://cdn.example.com/thumbs/thumbnails.vtt"))
        assertEquals(null, ExternalPlayerLauncher.detectSubtitleTrack("https://cdn.example.com/hls/master.m3u8"))
    }

    @Test
    fun resolvesMimeTypeForStreamFormats() {
        assertEquals("application/x-mpegURL", ExternalPlayerLauncher.mimeTypeFor("https://cdn.test/live.m3u8"))
        assertEquals("application/dash+xml", ExternalPlayerLauncher.mimeTypeFor("https://cdn.test/manifest.mpd"))
        assertEquals("video/mp4", ExternalPlayerLauncher.mimeTypeFor("https://cdn.test/clip.mp4"))
    }

    @Test
    fun selectsVlcAsPreferredExternalPlayerOnlyWhenInstalled() {
        val mx = InstalledVideoPlayer("MX Player", "com.mxtech.videoplayer.ad", "com.mxtech.videoplayer.ad.Activity")
        val vlc = InstalledVideoPlayer("VLC", ExternalPlayerLauncher.VLC_PACKAGE, "org.videolan.vlc.gui.video.VideoPlayerActivity")

        assertEquals(vlc, ExternalPlayerLauncher.selectPreferredPlayer(listOf(mx, vlc)))
        assertEquals(null, ExternalPlayerLauncher.selectPreferredPlayer(listOf(mx)))
        assertEquals(null, ExternalPlayerLauncher.selectPreferredPlayer(emptyList()))
    }
}
