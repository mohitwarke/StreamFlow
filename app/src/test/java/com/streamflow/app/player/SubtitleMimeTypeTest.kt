package com.streamflow.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleMimeTypeTest {

    @Test
    fun `infers mime types from extensions and query hints`() {
        assertEquals(SubtitleMimeType.APPLICATION_SUBRIP, SubtitleMimeType.infer("https://subs.example/movie.srt"))
        assertEquals(SubtitleMimeType.TEXT_VTT, SubtitleMimeType.infer("https://subs.example/movie.vtt?token=abc"))
        assertEquals(SubtitleMimeType.TEXT_SSA, SubtitleMimeType.infer("https://subs.example/track.ass"))
        assertEquals(SubtitleMimeType.TEXT_SSA, SubtitleMimeType.infer("https://subs.example/track.ssa"))
        assertEquals(SubtitleMimeType.APPLICATION_TTML, SubtitleMimeType.infer("https://subs.example/cap.ttml"))
        assertEquals(SubtitleMimeType.APPLICATION_SUBRIP, SubtitleMimeType.infer("https://proxy.example/sub?id=42&format=srt"))
        assertEquals(SubtitleMimeType.TEXT_VTT, SubtitleMimeType.infer("https://proxy.example/sub?id=42&format=vtt"))
    }

    @Test
    fun `normalizes legacy mime aliases and defaults extensionless urls to srt`() {
        assertEquals(SubtitleMimeType.APPLICATION_SUBRIP, SubtitleMimeType.infer("https://proxy.example/sub/99", "application/srt"))
        assertEquals(SubtitleMimeType.TEXT_VTT, SubtitleMimeType.infer("https://proxy.example/sub/99", "text/x-vtt; charset=utf-8"))
        assertEquals(SubtitleMimeType.TEXT_SSA, SubtitleMimeType.infer("https://proxy.example/sub/99", "text/ass"))
        assertEquals(SubtitleMimeType.APPLICATION_SUBRIP, SubtitleMimeType.infer("https://proxy.example/sub/99", "text/plain"))
        assertEquals(SubtitleMimeType.APPLICATION_SUBRIP, SubtitleMimeType.infer("https://proxy.example/sub/99", null))
    }

    @Test
    fun `same origin family scopes headers correctly`() {
        assertTrue(SubtitleMimeType.isSameOriginFamily("https://cdn1.example.com/v.m3u8", "https://subs.example.com/en.vtt"))
        assertFalse(SubtitleMimeType.isSameOriginFamily("https://cdn.videohost.net/v.m3u8", "https://sub.wyzie.ru/en.srt"))
        assertFalse(SubtitleMimeType.isSameOriginFamily("https://cdn.videohost.net/v.m3u8", "invalid-url"))
    }
}
