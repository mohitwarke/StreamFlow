package com.streamflow.app.integrations.scrapers

import com.streamflow.app.testutil.TestHttpServer
import java.util.Base64
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Addon111477ScraperTest {

    private val config = Base64.getUrlEncoder().withoutPadding()
        .encodeToString("https://a.111477.xyz/::sort=file-desc::limit=10".toByteArray(Charsets.UTF_8))

    private fun request() = ScrapeRequest(
        tmdbId = "693134",
        mediaType = "movie",
        season = 1,
        episode = 1,
        title = "Dune: Part Two",
        year = 2024,
    )

    private fun scraper(server: TestHttpServer) = Addon111477Scraper(
        http = ScraperHttp(),
        baseUrl = server.baseUrl,
        tmdbBriefResolver = { TmdbBrief("Dune: Part Two", "2024", "tt15239678") },
    )

    @Test
    fun placeholderSpammyIpLinkIsNeverSurfacedAsAStream() = runBlocking {
        TestHttpServer().use { server ->
            val headers = AtomicReference<Map<String, String>>()
            server.route("/config/$config/stream/movie/tt15239678.json") { exchange ->
                headers.set(exchange.headers)
                val streams = JSONArray().put(
                    JSONObject()
                        .put("title", "⛔ Spammy IP — st.111477.xyz/slowdown")
                        .put("url", "https://st.111477.xyz/slowdown"),
                )
                exchange.respond(200, JSONObject().put("streams", streams).toString())
            }
            server.start()

            val tracker = ScrapeErrorTracker()
            val results = withContext(tracker) { scraper(server).getStreams(request()) }

            assertTrue(results.isEmpty())
            assertEquals("111477 rate-limited this connection", tracker.lastDetail)
            assertNotNull(headers.get())
            assertEquals("application/json", headers.get()?.get("accept"))
            assertTrue(headers.get()?.get("user-agent").orEmpty().contains("Chrome/"))
        }
    }

    @Test
    fun realStreamsAreKeptAndPlaceholderVariantsAreSkipped() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/config/$config/stream/movie/tt15239678.json") { exchange ->
                val streams = JSONArray()
                    .put(
                        JSONObject()
                            .put("title", "Dune Part Two 2024 1080p [3.4 GB]")
                            .put("url", "https://cdn.example/movie-1080.mkv"),
                    )
                    .put(
                        JSONObject()
                            .put("title", "⛔ Spammy IP — st.111477.xyz/slowdown")
                            .put("url", "https://st.111477.xyz/slowdown"),
                    )
                    .put(
                        JSONObject()
                            .put("title", "Spammy IP status page")
                            .put("url", "https://cdn.example/not-a-stream"),
                    )
                    .put(
                        JSONObject()
                            .put("title", "Status")
                            .put("url", "https://st.111477.xyz/slowdown"),
                    )
                    .put(
                        JSONObject()
                            .put("title", "Dune Part Two 2024 720p [1.2 GB]")
                            .put("url", "https://cdn.example/movie-720.mkv"),
                    )
                exchange.respond(200, JSONObject().put("streams", streams).toString())
            }
            server.start()

            val results = scraper(server).getStreams(request())

            assertEquals(2, results.size)
            assertEquals("https://cdn.example/movie-1080.mkv", results[0].url)
            assertEquals("1080p", results[0].quality)
            assertEquals("111477 · 1080p · 3.4 GB", results[0].name)
            assertEquals("https://cdn.example/movie-720.mkv", results[1].url)
            assertEquals("720p", results[1].quality)
            assertTrue(results.none { it.url.contains("slowdown") || it.title.contains("Spammy") })
        }
    }

    @Test
    fun seriesPathUsesInjectedBaseAndPlaceholderHelperCatchesKnownShapes() = runBlocking {
        TestHttpServer().use { server ->
            val requestedPath = AtomicReference<String>()
            server.route("/config/$config/stream/series/tt15239678:2:3.json") { exchange ->
                requestedPath.set(exchange.path)
                val streams = JSONArray().put(
                    JSONObject()
                        .put("title", "Dune Part Two S02E03 1080p [2.1 GB]")
                        .put("url", "https://cdn.example/episode.mkv"),
                )
                exchange.respond(200, JSONObject().put("streams", streams).toString())
            }
            server.start()

            val results = scraper(server).getStreams(request().copy(mediaType = "tv", season = 2, episode = 3))

            assertEquals("/config/$config/stream/series/tt15239678:2:3.json", requestedPath.get())
            assertEquals(1, results.size)
            assertEquals("https://cdn.example/episode.mkv", results[0].url)
        }

        assertTrue(is111477Placeholder("https://st.111477.xyz/slowdown", "anything"))
        assertTrue(is111477Placeholder("https://cdn.example/video.mkv", "⛔ Spammy IP"))
        assertTrue(is111477Placeholder("https://cdn.example/video.mkv", "Status page /slowdown"))
        assertFalse(is111477Placeholder("https://cdn.example/video.mkv", "Dune Part Two [3.4 GB]"))
        assertFalse(is111477Placeholder("https://cdn.example/video.mkv", "Slow Down (2024) 1080p"))
    }
}
