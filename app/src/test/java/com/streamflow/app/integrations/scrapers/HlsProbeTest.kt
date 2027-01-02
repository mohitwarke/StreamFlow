package com.streamflow.app.integrations.scrapers

import org.junit.Assert.assertEquals
import org.junit.Test

class HlsProbeTest {

    @Test
    fun parseHlsMasterCountsSubtitleRenditions() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs",NAME="English",LANGUAGE="en",URI="en.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs",NAME="Spanish",LANGUAGE="es",URI="es.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="English",LANGUAGE="en",URI="en-audio.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=1000000,RESOLUTION=1920x1080
            v.m3u8
        """.trimIndent()

        val summary = parseHlsMaster(master)

        assertEquals(2, summary.subtitleCount)
    }

    @Test
    fun parseHlsMasterReturnsZeroSubtitleRenditionsWithoutSubtitleLines() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=1000000,RESOLUTION=1920x1080
            v.m3u8
        """.trimIndent()

        val summary = parseHlsMaster(master)

        assertEquals(0, summary.subtitleCount)
    }

    @Test
    fun resolveHlsUrlHandlesRootProtocolRelativeAndRelativeReferences() {
        assertEquals(
            "https://cdn.example.com/seg.ts",
            resolveHlsUrl("https://cdn.example.com", "seg.ts"),
        )
        assertEquals(
            "https://cdn.example.com/seg.ts",
            resolveHlsUrl("https://cdn.example.com/master.m3u8?token=abc", "seg.ts"),
        )
        assertEquals(
            "https://cdn.example.com/hls/seg.ts",
            resolveHlsUrl("https://cdn.example.com/hls/master.m3u8?token=abc", "seg.ts"),
        )
        assertEquals(
            "https://other.example.net/path/chunk.ts",
            resolveHlsUrl("https://cdn.example.com/hls/master.m3u8", "//other.example.net/path/chunk.ts"),
        )
        assertEquals(
            "https://cdn.example.com/root/chunk.ts",
            resolveHlsUrl("https://cdn.example.com/hls/master.m3u8?token=abc", "/root/chunk.ts"),
        )
        assertEquals(
            "https://cdn.example.com/hls/audio/track.m3u8",
            resolveHlsUrl("https://cdn.example.com/hls/video/master.m3u8", "../audio/track.m3u8"),
        )
    }
}
