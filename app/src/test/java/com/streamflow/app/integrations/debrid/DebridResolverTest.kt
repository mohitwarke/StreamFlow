package com.streamflow.app.integrations.debrid

import com.streamflow.app.integrations.scrapers.ScraperHttp
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebridResolverTest {

    @Test
    fun selectsActiveProviderByPreferenceThenRegistryOrder() {
        val keys = mapOf("torbox" to " tb-key ", "premiumize" to "pm-key")

        assertEquals("premiumize", DebridProviders.activeProviderId(keys))
        assertEquals("torbox", DebridProviders.activeProviderId(keys, preferredProviderId = "torbox"))
        assertEquals("premiumize", DebridProviders.activeProviderId(keys, preferredProviderId = "realdebrid"))
        assertEquals("premiumize", DebridProviders.activeProviderId(keys, preferredProviderId = "unknown"))

        val credential = DebridProviders.activeCredential(keys, preferredProviderId = "torbox")
        assertEquals("Torbox", credential?.provider?.displayName)
        assertEquals("tb-key", credential?.apiKey)
    }

    @Test
    fun configIgnoresBlankKeysAndReportsActiveProvider() {
        val config = DebridConfig(
            apiKeys = mapOf("realdebrid" to "  ", "torbox" to "tb-key"),
            preferredProviderId = "realdebrid",
        )

        assertTrue(config.hasAnyKey)
        assertEquals("Torbox", config.activeProviderName)
        assertEquals(DEBRID_TORBOX_ID, config.activeCredential?.provider?.id)
        assertEquals("", config.apiKeyFor("realdebrid"))
        assertEquals("tb-key", config.apiKeyFor("TORBOX"))

        assertFalse(DebridConfig.NONE.hasAnyKey)
        assertNull(DebridConfig.NONE.activeCredential)
    }

    @Test
    fun selectsSeasonEpisodeFileFromPack() {
        val files = listOf(
            DebridFile(id = "1", path = "/Show.S01E01.1080p.mkv", size = 2_000),
            DebridFile(id = "2", path = "/Show.S01E02.1080p.mkv", size = 2_100),
            DebridFile(id = "3", path = "/Show.S01E02.1080p.srt", size = 50),
        )

        val selected = selectDebridVideoFile(
            files = files,
            fileName = "Show.S01E02.1080p.mkv",
            season = 1,
            episode = 2,
        )

        assertEquals("2", selected?.id)
    }

    @Test
    fun fallsBackToFileIdxThenLargestPlayableVideo() {
        val files = listOf(
            DebridFile(id = "1", path = "/Sample.mkv", size = 1_000),
            DebridFile(id = "2", path = "/Movie.1080p.mp4", size = 4_000),
            DebridFile(id = "3", path = "/Movie.1080p.srt", size = 40),
            DebridFile(id = "4", path = "/Movie.720p.mkv", size = 2_000),
        )

        assertEquals("1", selectDebridVideoFile(files, fileIdx = 0)?.id)
        assertEquals("4", selectDebridVideoFile(files, fileIdx = 3)?.id)
        assertEquals("2", selectDebridVideoFile(files, fileIdx = 2)?.id)
        assertEquals("2", selectDebridVideoFile(files)?.id)
        assertNull(selectDebridVideoFile(files.filter { !it.isPlayableVideo() }))
    }

    @Test
    fun mapsDebridFileNamesToMedia3MimeHints() {
        assertEquals("video/mp4", videoMimeTypeForFileName("Movie.2024.1080p.mp4"))
        assertEquals("video/mp4", videoMimeTypeForFileName("MOVIE.M4V"))
        assertEquals("video/x-matroska", videoMimeTypeForFileName("Show.S01E01.1080p.mkv"))
        assertEquals("video/webm", videoMimeTypeForFileName("clip.webm"))
        assertNull(videoMimeTypeForFileName("Show.S01E01.srt"))
        assertNull(videoMimeTypeForFileName(null))
    }

    @Test
    fun emptyConfigNeverResolvesOrValidates() = runTest {
        val resolver = DebridResolver(http = ScraperHttp.shared)

        assertTrue(
            resolver.resolveTorrents(
                config = DebridConfig.NONE,
                torrents = listOf(DebridTorrent(hash = "a".repeat(40))),
            ).isEmpty(),
        )
        assertFalse(resolver.validate("unknown", "key"))
        assertFalse(resolver.validate(DEBRID_REAL_DEBRID_ID, "  "))
    }
}
