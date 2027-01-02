package com.streamflow.app.integrations.scrapers

import com.streamflow.app.playback.SourceHealthProbe
import com.streamflow.app.testutil.TestHttpServer
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScraperHttpReliabilityTest {

    @Test
    fun transientProbeIsNotNegativelyCachedOrMarkedFailed() = runBlocking {
        TestHttpServer().use { server ->
            val mode = AtomicInteger(503)
            val hits = AtomicInteger()
            server.route("/video.mp4") { exchange ->
                hits.incrementAndGet()
                when (mode.get()) {
                    503 -> exchange.respond(503, "busy", "text/plain")
                    404 -> exchange.respond(404, "gone", "text/plain")
                    else -> exchange.respond(200, "video-bytes", "video/mp4")
                }
            }
            server.start()
            val http = ScraperHttp()
            val url = server.url("/video.mp4")

            assertEquals(ScraperHttp.VideoProbeOutcome.TRANSIENT, http.probeVideoStatus(url, timeoutMs = 2_000))
            assertFalse(SourceHealthProbe.isRecentlyFailed(url))

            assertEquals(ScraperHttp.VideoProbeOutcome.TRANSIENT, http.probeVideoStatus(url, timeoutMs = 2_000))
            assertEquals("transient probes must not be cached", 2, hits.get())

            mode.set(200)
            assertEquals(ScraperHttp.VideoProbeOutcome.ALIVE, http.probeVideoStatus(url, timeoutMs = 2_000))
            assertTrue(SourceHealthProbe.isKnownHealthy(url))
            val hitsAfterAlive = hits.get()
            assertEquals(ScraperHttp.VideoProbeOutcome.ALIVE, http.probeVideoStatus(url, timeoutMs = 2_000))
            assertEquals("healthy probes reuse the health cache", hitsAfterAlive, hits.get())
        }
    }

    @Test
    fun permanentProbeFailureIsCachedAndMarkedFailed() = runBlocking {
        TestHttpServer().use { server ->
            val hits = AtomicInteger()
            server.route("/missing.mp4") { exchange ->
                hits.incrementAndGet()
                exchange.respond(404, "gone", "text/plain")
            }
            server.start()
            val http = ScraperHttp()
            val url = server.url("/missing.mp4")

            assertEquals(ScraperHttp.VideoProbeOutcome.DEAD, http.probeVideoStatus(url, timeoutMs = 2_000))
            assertTrue(SourceHealthProbe.isRecentlyFailed(url))

            assertEquals(ScraperHttp.VideoProbeOutcome.DEAD, http.probeVideoStatus(url, timeoutMs = 2_000))
            assertEquals("definitive 404 is cached", 1, hits.get())
        }
    }

    @Test
    fun extensionlessOctetStreamHlsPlaylistIsProbedAlive() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/playlist") { exchange ->
                exchange.respond(
                    200,
                    "#EXTM3U\n#EXT-X-VERSION:3\n#EXTINF:10,\nsegment.ts\n#EXT-X-ENDLIST\n",
                    "application/octet-stream",
                )
            }
            server.start()
            val http = ScraperHttp()
            val url = server.url("/playlist")

            assertEquals(ScraperHttp.VideoProbeOutcome.ALIVE, http.probeVideoStatus(url, timeoutMs = 2_000))
            assertTrue(SourceHealthProbe.isKnownHealthy(url))
        }
    }

    @Test
    fun invalidTmdbIdsAreRejectedBeforeAnyNetworkRequest() = runBlocking {
        val previousProvider = ScraperHttp.tmdbApiKeyProvider
        ScraperHttp.tmdbApiKeyProvider = { "test-key" }
        try {
            val http = ScraperHttp()
            assertNull(http.tmdbDetails("movie", ""))
            assertNull(http.tmdbDetails("movie", "tt12345"))
            assertNull(http.tmdbDetails("tv", "abc"))
            assertEquals("", http.tmdbBrief("movie", "").title)
            assertFalse(http.isAnimeTmdb("", isMovie = true))
            assertFalse(http.isAnimeTmdbOrNull("not-numeric", isMovie = false) ?: true)
        } finally {
            ScraperHttp.tmdbApiKeyProvider = previousProvider
        }
    }

    @Test
    fun siteDomainsSingleFlightsLoadAndFiltersDeadHosts() = runBlocking {
        SiteDomains.resetForTests()
        try {
            TestHttpServer().use { server ->
                val hits = AtomicInteger()
                server.route("/urls.json") { exchange ->
                    hits.incrementAndGet()
                    Thread.sleep(120L)
                    exchange.respond(200, """{"demo":"https://primary.example/"}""")
                }
                server.start()

                val domains = SiteDomains(ScraperHttp(), server.url("/urls.json"))
                val results = (1..4).map {
                    async {
                        domains.candidates(
                            "demo",
                            "https://fallback1.example/",
                            "https://fallback2.example/",
                        )
                    }
                }.awaitAll()

                assertEquals("concurrent loads should share one fetch", 1, hits.get())
                val expected = listOf(
                    "https://primary.example",
                    "https://fallback1.example",
                    "https://fallback2.example",
                )
                results.forEach { assertEquals(expected, it) }

                domains.markDead("https://primary.example")
                assertEquals(
                    listOf("https://fallback1.example", "https://fallback2.example"),
                    domains.candidates(
                        "demo",
                        "https://fallback1.example/",
                        "https://fallback2.example/",
                    ),
                )
            }
        } finally {
            ScraperHttp.deadHosts.remove("primary.example")
            SiteDomains.resetForTests()
        }
    }
}
