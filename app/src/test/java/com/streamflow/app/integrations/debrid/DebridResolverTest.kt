package com.streamflow.app.integrations.debrid

import com.streamflow.app.integrations.scrapers.ScraperHttp
import com.streamflow.app.testutil.TestHttpServer
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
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

    @Test
    fun premiumizeLinkIsCachedAndNegativeResultsExpire() = runBlocking {
        TestHttpServer().use { server ->
            val hits = AtomicInteger()
            var succeed = true
            server.route("/api/transfer/directdl") { exchange ->
                hits.incrementAndGet()
                if (succeed) {
                    exchange.respond(
                        200,
                        """{"status":"success","content":[{"path":"/Movie.1080p.mp4","size":4000,"link":"https://cdn.example.com/movie.mp4"}]}""",
                    )
                } else {
                    exchange.respond(200, """{"status":"error"}""")
                }
            }
            server.start()

            var now = 1_000_000L
            val resolver = DebridResolver(
                http = ScraperHttp(),
                nowMs = { now },
                cacheTtlMs = 10_000L,
                premiumizeBase = server.baseUrl,
            )
            val config = DebridConfig(apiKeys = mapOf(DEBRID_PREMIUMIZE_ID to "pm-key"))
            val torrent = DebridTorrent(hash = "a".repeat(40), fileName = "Movie.1080p.mp4")

            val first = resolver.resolveTorrents(config, listOf(torrent))
            assertEquals(1, first.size)
            assertEquals("https://cdn.example.com/movie.mp4", first.single().link.url)
            assertEquals(1, hits.get())

            val cached = resolver.resolveTorrents(config, listOf(torrent))
            assertEquals(1, cached.size)
            assertEquals("positive result served from cache", 1, hits.get())

            now += 10_001L
            assertEquals(1, resolver.resolveTorrents(config, listOf(torrent)).size)
            assertEquals(2, hits.get())

            succeed = false
            val failedTorrent = DebridTorrent(hash = "b".repeat(40), fileName = "Other.1080p.mp4")
            assertTrue(resolver.resolveTorrents(config, listOf(failedTorrent)).isEmpty())
            assertEquals(3, hits.get())

            assertTrue(resolver.resolveTorrents(config, listOf(failedTorrent)).isEmpty())
            assertEquals("negative result served from cache", 3, hits.get())

            now += 60_001L
            assertTrue(resolver.resolveTorrents(config, listOf(failedTorrent)).isEmpty())
            assertEquals("negative cache expires", 4, hits.get())
        }
    }
}
