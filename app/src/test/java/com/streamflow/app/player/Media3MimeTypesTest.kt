package com.streamflow.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Media3MimeTypesTest {

    @Test
    fun normalizesHlsAliasesToMedia3ExactConstant() {
        assertEquals("application/x-mpegURL", Media3MimeTypes.HLS)
        listOf(
            "application/vnd.apple.mpegurl",
            "application/vnd.apple.mpegURL",
            "application/x-mpegURL",
            "application/x-mpegurl",
            "application/mpegurl",
            "audio/mpegurl",
            "audio/x-mpegurl",
            "application/vnd.apple.mpegurl; charset=utf-8",
        ).forEach { declared ->
            assertEquals(
                "should map $declared",
                Media3MimeTypes.HLS,
                Media3MimeTypes.normalize(declared),
            )
            assertEquals(
                "should resolve $declared",
                Media3MimeTypes.HLS,
                Media3MimeTypes.resolveForMedia3("https://cdn.example/play", declared),
            )
        }
    }

    @Test
    fun normalizesDashAndSmoothStreamingAndPassesOtherMimesThrough() {
        assertEquals("application/dash+xml", Media3MimeTypes.normalize("application/dash+xml"))
        assertEquals("application/vnd.ms-sstr+xml", Media3MimeTypes.normalize("Application/Vnd.Ms-Sstr+Xml"))
        assertEquals("video/mp4", Media3MimeTypes.normalize("video/mp4"))
        assertEquals("video/mp4", Media3MimeTypes.resolveForMedia3("https://cdn.example/movie.mp4", "video/mp4"))
        assertNull(Media3MimeTypes.normalize("   "))
        assertNull(Media3MimeTypes.resolveForMedia3("https://cdn.example/movie.mp4", null))
    }

    @Test
    fun manifestLookingUrlForcesAdaptiveMimeEvenWithMissingOrWrongDeclaration() {
        assertEquals(
            Media3MimeTypes.HLS,
            Media3MimeTypes.resolveForMedia3("https://cdn.example/master.m3u8?token=abc", null),
        )
        assertEquals(
            Media3MimeTypes.HLS,
            Media3MimeTypes.resolveForMedia3("https://cdn.example/master.m3u8", "video/mp4"),
        )
        assertEquals(
            Media3MimeTypes.HLS,
            Media3MimeTypes.resolveForMedia3("https://cdn.example/hls-proxy?id=1", null),
        )
        assertEquals(
            Media3MimeTypes.DASH,
            Media3MimeTypes.resolveForMedia3("https://cdn.example/manifest.mpd", "application/octet-stream"),
        )
    }
}
