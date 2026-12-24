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
        assertFalse(ExternalPlayerLauncher.isDirectMediaUrl("blob:https://cinejoy.pk/1234-5678"))
        assertFalse(ExternalPlayerLauncher.isDirectMediaUrl("file:///sdcard/movie.mp4"))
        assertFalse(ExternalPlayerLauncher.isDirectMediaUrl(null))
    }

    @Test
    fun resolvesMimeTypeForStreamFormats() {
        assertEquals("application/x-mpegURL", ExternalPlayerLauncher.mimeTypeFor("https://cdn.test/live.m3u8"))
        assertEquals("application/dash+xml", ExternalPlayerLauncher.mimeTypeFor("https://cdn.test/manifest.mpd"))
        assertEquals("video/mp4", ExternalPlayerLauncher.mimeTypeFor("https://cdn.test/clip.mp4"))
    }
}
