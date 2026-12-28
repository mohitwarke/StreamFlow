package com.streamflow.app.integrations.addons

import com.streamflow.app.integrations.core.ContentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddonJsonParserTest {

    @Test
    fun normalizesManifestUrlsIncludingStremioScheme() {
        assertEquals(
            "https://addon.example.com/manifest.json",
            AddonJsonParser.normalizeManifestUrl("stremio://addon.example.com"),
        )
        assertEquals(
            "https://addon.example.com/manifest.json",
            AddonJsonParser.normalizeManifestUrl("https://addon.example.com/manifest.json"),
        )
        assertNull(AddonJsonParser.normalizeManifestUrl("javascript:alert(1)"))
    }

    @Test
    fun parsesManifestCatalogAndStreamsWithHeadersAndFiltersTorrents() {
        val manifestJson = """
            {
              "id": "org.example.cinema",
              "name": "Example Cinema",
              "version": "1.0.0",
              "resources": ["catalog", {"name": "stream"}],
              "types": ["movie", "series"],
              "idPrefixes": ["tt", "tmdb:"],
              "catalogs": [
                {"type": "movie", "id": "featured", "name": "Featured Movies"}
              ]
            }
        """.trimIndent()

        val manifest = AddonJsonParser.parseManifest(
            manifestJson,
            "https://addon.example.com/manifest.json",
        )
        assertNotNull(manifest)
        assertTrue(manifest!!.supportsCatalog)
        assertTrue(manifest.supportsStream)
        assertEquals("https://addon.example.com", manifest.baseUrl)
        assertEquals(1, manifest.catalogs.size)

        val catalogJson = """
            {
              "metas": [
                {
                  "id": "tt1375666",
                  "type": "movie",
                  "name": "Inception",
                  "poster": "https://img.example.com/inception.jpg",
                  "releaseInfo": "2010",
                  "imdbRating": "8.8"
                }
              ]
            }
        """.trimIndent()
        val catalogItems = AddonJsonParser.parseCatalogResponse(catalogJson, manifest.id, manifest.name, "Featured")
        assertEquals(1, catalogItems.size)
        assertEquals("tt1375666", catalogItems[0].imdbId)
        assertEquals(2010, catalogItems[0].releaseYear)
        assertEquals(ContentType.MOVIE, catalogItems[0].contentType)

        val streamJson = """
            {
              "streams": [
                {
                  "name": "Server 1",
                  "title": "Inception 1080p HLS",
                  "url": "https://cdn.example.com/inception/master.m3u8",
                  "behaviorHints": {
                    "proxyHeaders": {
                      "request": {
                        "Referer": "https://player.example.com/",
                        "User-Agent": "CustomUA/1.0"
                      }
                    }
                  },
                  "subtitles": [
                    {"url": "https://cdn.example.com/en.vtt", "lang": "en"}
                  ]
                },
                {
                  "name": "Torrent Only",
                  "infoHash": "0123456789abcdef"
                }
              ]
            }
        """.trimIndent()
        val streams = AddonJsonParser.parseStreamResponse(streamJson, manifest.id, manifest.name)
        assertEquals(1, streams.size)
        assertEquals("1080P", streams[0].qualityLabel)
        assertEquals("HLS", streams[0].formatLabel)
        assertEquals("https://player.example.com/", streams[0].refererUrl)
        assertEquals("CustomUA/1.0", streams[0].userAgent)
        assertEquals(1, streams[0].subtitleTracks.size)
    }
}
