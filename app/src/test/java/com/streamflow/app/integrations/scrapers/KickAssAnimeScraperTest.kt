package com.streamflow.app.integrations.scrapers

import com.streamflow.app.testutil.TestHttpServer
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KickAssAnimeScraperTest {

    private val masterWithAudio = """
        #EXTM3U
        #EXT-X-INDEPENDENT-SEGMENTS
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="stereo",NAME="Japanese",DEFAULT=YES,LANGUAGE="jpn",CHANNELS="2",URI="ja.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="stereo",NAME="English",LANGUAGE="eng",CHANNELS="2",URI="en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=949698,RESOLUTION=640x360,AUDIO="stereo"
        low.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=1839675,RESOLUTION=960x540,AUDIO="stereo"
        mid.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=3379462,RESOLUTION=1280x720,AUDIO="stereo"
        hd.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=6271035,RESOLUTION=1920x1080,AUDIO="stereo"
        high.m3u8
    """.trimIndent()

    @Test
    fun resolvesSeasonTwoEpisodeAndReadsAudioTracksFromMaster() = withoutTmdbKey {
        TestHttpServer().use { server ->
            val searchBodies = Collections.synchronizedList(ArrayList<String>())
            val searchHeaders = AtomicReference<Map<String, String>>()
            val episodesTarget = AtomicReference<String>()
            val masterHeaders = AtomicReference<Map<String, String>>()
            val playerHeaders = AtomicReference<Map<String, String>>()

            server.route("/api/fsearch") { exchange ->
                searchBodies += exchange.requestBody
                searchHeaders.compareAndSet(null, exchange.headers)
                val results = JSONArray()
                    .put(
                        JSONObject()
                            .put("slug", "jujutsu-kaisen-650f")
                            .put("title", "Jujutsu Kaisen")
                            .put("title_en", "Jujutsu Kaisen")
                            .put("type", "tv")
                            .put("year", 2020),
                    )
                    .put(
                        JSONObject()
                            .put("slug", "jujutsu-kaisen-s2")
                            .put("title", "Jujutsu Kaisen Season 2")
                            .put("title_en", "Jujutsu Kaisen Season 2")
                            .put("type", "tv")
                            .put("year", 2023),
                    )
                exchange.respond(200, JSONObject().put("result", results).toString())
            }
            server.route("/api/show/jujutsu-kaisen-s2") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("slug", "jujutsu-kaisen-s2")
                        .put("title", "Jujutsu Kaisen Season 2")
                        .put("title_en", "Jujutsu Kaisen Season 2")
                        .put("type", "tv")
                        .put("locales", JSONArray().put("ja-JP").put("en-US"))
                        .toString(),
                )
            }
            server.route("/api/show/jujutsu-kaisen-s2/episodes") { exchange ->
                episodesTarget.set(exchange.rawTarget)
                val episodes = JSONArray().put(
                    JSONObject()
                        .put("slug", "baa454")
                        .put("episode_number", 1)
                        .put("title", "Ryomen Sukuna"),
                )
                exchange.respond(200, JSONObject().put("result", episodes).toString())
            }
            server.route("/api/show/jujutsu-kaisen-s2/episode/ep-1-baa454") { exchange ->
                val servers = JSONArray()
                    .put(
                        JSONObject()
                            .put("name", "VidStreaming")
                            .put("src", server.url("/cat-player/player?id=abc123&source=vidstream&ln=ja-JP")),
                    )
                    .put(
                        JSONObject()
                            .put("name", "BirdStream")
                            .put("src", server.url("/cat-player/player?id=dash123&type=dash")),
                    )
                exchange.respond(200, JSONObject().put("servers", servers).toString())
            }
            server.route("/cat-player/player") { exchange ->
                playerHeaders.compareAndSet(null, exchange.headers)
                val manifest = server.url("/playlist/abc123/master.m3u8")
                val html = """<html><script>window.__DATA__ = {"sources":[{"file":"$manifest"}]}</script></html>"""
                exchange.respond(200, html, "text/html")
            }
            server.route("/playlist/abc123/master.m3u8") { exchange ->
                masterHeaders.set(exchange.headers)
                exchange.respond(200, masterWithAudio, "application/x-mpegURL")
            }
            server.start()

            val scraper = KickAssAnimeScraper(
                http = ScraperHttp(),
                baseUrl = server.baseUrl,
                hlsBaseUrl = server.url("/manifest"),
            )
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "1396",
                    mediaType = "tv",
                    season = 2,
                    episode = 1,
                    title = "Jujutsu Kaisen",
                    year = 2020,
                ),
            )

            assertEquals(1, results.size)
            val result = results.single()
            assertEquals(server.url("/playlist/abc123/master.m3u8"), result.url)
            assertEquals("Jujutsu Kaisen Season 2 S02E01", result.title)
            assertEquals("KickAssAnime · VidStreaming · 1080p", result.name)
            assertEquals("1080p", result.quality)
            assertEquals("Japanese, English", result.language)
            assertEquals("KickAssAnime", result.provider)
            assertEquals("hls", result.type)
            assertEquals("https://krussdomi.com/", result.headers?.get("Referer"))
            assertEquals("https://krussdomi.com", result.headers?.get("Origin"))
            assertTrue(result.headers?.get("User-Agent").orEmpty().isNotBlank())

            assertEquals("https://krussdomi.com/", playerHeaders.get()?.get("referer"))
            assertEquals("https://krussdomi.com", playerHeaders.get()?.get("origin"))
            assertEquals("https://krussdomi.com/", masterHeaders.get()?.get("referer"))
            assertEquals("https://krussdomi.com", masterHeaders.get()?.get("origin"))
            assertEquals("/api/show/jujutsu-kaisen-s2/episodes?ep=1&lang=ja-JP", episodesTarget.get())

            assertEquals(3, searchBodies.size)
            val queries = searchBodies.map { body ->
                JSONObject(body).getString("query")
            }
            assertTrue(queries.contains("Jujutsu Kaisen"))
            assertTrue(queries.any { it.contains("Season 2") })
            assertTrue(searchBodies.all { JSONObject(it).getInt("page") == 1 })
            assertTrue(searchHeaders.get()?.get("content-type").orEmpty().startsWith("application/json"))
            assertEquals(server.baseUrl, searchHeaders.get()?.get("origin"))
        }
    }

    @Test
    fun resolvesAnimeMovieFromShowWatchUri() = withoutTmdbKey {
        TestHttpServer().use { server ->
            val episodeListCalls = AtomicInteger()
            val searchBodies = Collections.synchronizedList(ArrayList<String>())
            server.route("/api/fsearch") { exchange ->
                searchBodies += exchange.requestBody
                val results = JSONArray().put(
                    JSONObject()
                        .put("slug", "your-name-467f")
                        .put("title", "Kimi no Na wa.")
                        .put("title_en", "Your Name.")
                        .put("type", "movie")
                        .put("year", 2016),
                )
                exchange.respond(200, JSONObject().put("result", results).toString())
            }
            server.route("/api/show/your-name-467f") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("slug", "your-name-467f")
                        .put("title", "Kimi no Na wa.")
                        .put("title_en", "Your Name.")
                        .put("type", "movie")
                        .put("watch_uri", "/your-name-467f/ep-1-417fc3")
                        .put("locales", JSONArray().put("ja-JP").put("en-US"))
                        .toString(),
                )
            }
            server.route("/api/show/your-name-467f/episodes") { exchange ->
                episodeListCalls.incrementAndGet()
                exchange.respond(500, "should not be called", "text/plain")
            }
            server.route("/api/show/your-name-467f/episode/ep-1-417fc3") { exchange ->
                val servers = JSONArray().put(
                    JSONObject()
                        .put("name", "MovieServer")
                        .put("src", server.url("/cat-player/player?id=movieid&ln=en-US")),
                )
                exchange.respond(200, JSONObject().put("servers", servers).toString())
            }
            server.route("/cat-player/player") { exchange ->
                val manifest = server.url("/manifest/movieid/master.m3u8")
                exchange.respond(
                    200,
                    """<html><script>var source = "$manifest";</script></html>""",
                    "text/html",
                )
            }
            server.route("/manifest/movieid/master.m3u8") { exchange ->
                exchange.respond(
                    200,
                    "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=4000000,RESOLUTION=1920x1080\nhigh.m3u8\n",
                    "application/x-mpegURL",
                )
            }
            server.start()

            val scraper = KickAssAnimeScraper(
                http = ScraperHttp(),
                baseUrl = server.baseUrl,
                hlsBaseUrl = server.url("/manifest"),
            )
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "372058",
                    mediaType = "movie",
                    season = 1,
                    episode = 1,
                    title = "Your Name",
                    year = 2016,
                ),
            )

            assertEquals(1, results.size)
            assertEquals(0, episodeListCalls.get())
            val result = results.single()
            assertEquals(server.url("/manifest/movieid/master.m3u8"), result.url)
            assertEquals("Your Name.", result.title)
            assertEquals("KickAssAnime · MovieServer · 1080p", result.name)
            assertEquals("English", result.language)
            assertEquals(1, searchBodies.size)
            assertEquals("Your Name", JSONObject(searchBodies.single()).getString("query"))
        }
    }

    @Test
    fun retriesEpisodesPageWhenTargetIsOnlyInPageRange() = withoutTmdbKey {
        TestHttpServer().use { server ->
            val episodesCalls = AtomicInteger()
            server.route("/api/fsearch") { exchange ->
                val results = JSONArray().put(
                    JSONObject()
                        .put("slug", "one-piece-test")
                        .put("title", "One Piece")
                        .put("title_en", "One Piece")
                        .put("type", "tv")
                        .put("year", 1999),
                )
                exchange.respond(200, JSONObject().put("result", results).toString())
            }
            server.route("/api/show/one-piece-test") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("slug", "one-piece-test")
                        .put("title", "One Piece")
                        .put("title_en", "One Piece")
                        .put("type", "tv")
                        .put("locales", JSONArray().put("ja-JP"))
                        .toString(),
                )
            }
            server.route("/api/show/one-piece-test/episodes") { exchange ->
                val call = episodesCalls.incrementAndGet()
                val pages = JSONArray()
                    .put(
                        JSONObject()
                            .put("number", 1)
                            .put("from", "01")
                            .put("to", "24")
                            .put("eps", JSONArray().put(1).put(2)),
                    )
                    .put(
                        JSONObject()
                            .put("number", 2)
                            .put("from", "25")
                            .put("to", "26")
                            .put("eps", JSONArray().put(25).put(26)),
                    )
                val body = JSONObject().put("pages", pages)
                if (call >= 2) {
                    body.put(
                        "result",
                        JSONArray().put(
                            JSONObject().put("slug", "ep25abc").put("episode_number", 25),
                        ),
                    )
                } else {
                    body.put(
                        "result",
                        JSONArray().put(
                            JSONObject().put("slug", "ep1abc").put("episode_number", 1),
                        ),
                    )
                }
                exchange.respond(200, body.toString())
            }
            server.route("/api/show/one-piece-test/episode/ep-25-ep25abc") { exchange ->
                val servers = JSONArray().put(
                    JSONObject()
                        .put("name", "VidStreaming")
                        .put("src", server.url("/cat-player/player?id=onepiece&ln=ja-JP")),
                )
                exchange.respond(200, JSONObject().put("servers", servers).toString())
            }
            server.route("/cat-player/player") { exchange ->
                val manifest = server.url("/manifest/onepiece/master.m3u8")
                exchange.respond(200, """<html><script src="$manifest"></script></html>""", "text/html")
            }
            server.route("/manifest/onepiece/master.m3u8") { exchange ->
                exchange.respond(
                    200,
                    "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1280x720\nv.m3u8\n",
                    "application/x-mpegURL",
                )
            }
            server.start()

            val scraper = KickAssAnimeScraper(
                http = ScraperHttp(),
                baseUrl = server.baseUrl,
                hlsBaseUrl = server.url("/manifest"),
            )
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "37854",
                    mediaType = "tv",
                    season = 1,
                    episode = 25,
                    title = "One Piece",
                    year = 1999,
                ),
            )

            assertEquals(2, episodesCalls.get())
            assertEquals(1, results.size)
            assertEquals("One Piece S01E25", results.single().title)
            assertEquals("720p", results.single().quality)
            assertEquals("Japanese", results.single().language)
            assertEquals(server.url("/manifest/onepiece/master.m3u8"), results.single().url)
        }
    }

    @Test
    fun fallsBackToLegacyManifestWhenPlayerPageHasNoManifest() = withoutTmdbKey {
        TestHttpServer().use { server ->
            server.route("/api/fsearch") { exchange ->
                val results = JSONArray().put(
                    JSONObject()
                        .put("slug", "legacy-show")
                        .put("title", "Legacy Show")
                        .put("title_en", "Legacy Show")
                        .put("type", "tv")
                        .put("year", 2021),
                )
                exchange.respond(200, JSONObject().put("result", results).toString())
            }
            server.route("/api/show/legacy-show") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("slug", "legacy-show")
                        .put("title", "Legacy Show")
                        .put("title_en", "Legacy Show")
                        .put("type", "tv")
                        .put("locales", JSONArray().put("ja-JP"))
                        .toString(),
                )
            }
            server.route("/api/show/legacy-show/episodes") { exchange ->
                val episodes = JSONArray().put(
                    JSONObject().put("slug", "epone").put("episode_number", 1),
                )
                exchange.respond(200, JSONObject().put("result", episodes).toString())
            }
            server.route("/api/show/legacy-show/episode/ep-1-epone") { exchange ->
                val servers = JSONArray().put(
                    JSONObject()
                        .put("name", "VidStreaming")
                        .put("src", server.url("/cat-player/player?id=legacyid&ln=ja-JP")),
                )
                exchange.respond(200, JSONObject().put("servers", servers).toString())
            }
            server.route("/cat-player/player") { exchange ->
                exchange.respond(200, "<html><body>no player data</body></html>", "text/html")
            }
            server.route("/manifest/legacyid/master.m3u8") { exchange ->
                exchange.respond(
                    200,
                    "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=4000000,RESOLUTION=1920x1080\nhigh.m3u8\n",
                    "application/x-mpegURL",
                )
            }
            server.start()

            val scraper = KickAssAnimeScraper(
                http = ScraperHttp(),
                baseUrl = server.baseUrl,
                hlsBaseUrl = server.url("/manifest"),
            )
            val results = scraper.getStreams(
                ScrapeRequest("999", "tv", 1, 1, title = "Legacy Show", year = 2021),
            )

            assertEquals(1, results.size)
            assertEquals(server.url("/manifest/legacyid/master.m3u8"), results.single().url)
            assertEquals("1080p", results.single().quality)
        }
    }

    @Test
    fun extractsPlayerManifestsWithPreferredCurrentPlaylistUrls() {
        val html = """<script>window.__DATA__ = {"legacy":"https:\/\/hls.krussdomi.com\/manifest\/old-id\/master.m3u8","current":"\/\/bl.krussdomi.com\/playlist\/abc123\/master.m3u8?token=1","relative":"\/playlist\/rel\/master.m3u8"}</script>"""
        val urls = extractKickAssManifestUrls(html)
        assertEquals("https://bl.krussdomi.com/playlist/abc123/master.m3u8?token=1", urls.first())
        assertTrue(urls.contains("https://bl.krussdomi.com/playlist/rel/master.m3u8"))
        assertTrue(urls.contains("https://hls.krussdomi.com/manifest/old-id/master.m3u8"))

        val escaped = "<script>source = &quot;https:\\/\\/bl.krussdomi.com\\/playlist\\/escaped\\/master.m3u8&quot;</script>"
        assertEquals(
            "https://bl.krussdomi.com/playlist/escaped/master.m3u8",
            extractKickAssManifestUrls(escaped).first(),
        )
        assertEquals(
            "https://bl.krussdomi.com/playlist/relative/master.m3u8",
            normalizeKickAssManifestUrl("/playlist/relative/master.m3u8"),
        )
        assertEquals(
            "https://bl.krussdomi.com/playlist/proto/master.m3u8",
            normalizeKickAssManifestUrl("//bl.krussdomi.com/playlist/proto/master.m3u8"),
        )
        assertEquals(
            "https://krussdomi.com/cat-player/player?id=abc",
            resolveKickAssPlayerUrl("//krussdomi.com/cat-player/player?id=abc"),
        )
        assertEquals(
            "http://127.0.0.1/player?id=abc",
            resolveKickAssPlayerUrl("http://127.0.0.1/player?id=abc"),
        )
        assertNull(resolveKickAssPlayerUrl("/relative/player"))
    }

    @Test
    fun isolatesHttpAndMalformedJsonFailures() = withoutTmdbKey {
        TestHttpServer().use { server ->
            val searchCalls = AtomicInteger()
            server.route("/api/fsearch") { exchange ->
                searchCalls.incrementAndGet()
                exchange.respond(500, "busy", "text/plain")
            }
            server.start()

            val scraper = KickAssAnimeScraper(
                http = ScraperHttp(),
                baseUrl = server.baseUrl,
                hlsBaseUrl = server.url("/manifest"),
            )
            val request = ScrapeRequest("1396", "tv", 1, 1, title = "Jujutsu Kaisen", year = 2020)

            assertTrue(scraper.getStreams(request).isEmpty())
            assertEquals(1, searchCalls.get())

            server.route("/api/fsearch") { exchange ->
                searchCalls.incrementAndGet()
                exchange.respond(200, "not-json", "text/plain")
            }
            assertTrue(scraper.getStreams(request).isEmpty())
            assertEquals(2, searchCalls.get())

            server.route("/api/fsearch") { exchange ->
                searchCalls.incrementAndGet()
                exchange.respond(200, "{\"result\":[]}", "application/json")
            }
            assertTrue(scraper.getStreams(request).isEmpty())
            assertEquals(3, searchCalls.get())

            assertTrue(
                scraper.getStreams(ScrapeRequest("tt123", "tv", 1, 1, title = "Invalid")).isEmpty(),
            )
            assertEquals(3, searchCalls.get())
        }
    }

    @Test
    fun extractsStreamIdScoresTitlesAndParsesAudioLanguages() {
        assertEquals(
            "64eb2fcb44c6d04c127034e4",
            extractKickAssStreamId("https://krussdomi.com/cat-player/player?id=64eb2fcb44c6d04c127034e4&source=vidstream"),
        )
        assertEquals("a b", extractKickAssStreamId("https://example.com/player?foo=1&id=a%20b&type=hls"))
        assertNull(extractKickAssStreamId("https://example.com/player?type=hls"))
        assertNull(extractKickAssStreamId("https://example.com/player?id="))

        assertEquals(1.0, kaaTitleScore(listOf("Jujutsu Kaisen"), listOf("Jujutsu Kaisen")), 0.0)
        assertTrue(
            kaaTitleScore(listOf("Jujutsu Kaisen"), listOf("Jujutsu Kaisen Official PV")) > 0.45,
        )
        assertEquals(0.0, kaaTitleScore(listOf("Jujutsu Kaisen"), listOf("One Piece")), 0.0)
        assertTrue(
            kaaTitleScore(
                listOf("Jujutsu Kaisen Season 2"),
                listOf("Jujutsu Kaisen Season 2"),
            ) > kaaTitleScore(listOf("Jujutsu Kaisen Season 2"), listOf("Jujutsu Kaisen")),
        )

        val summary = parseHlsMaster(masterWithAudio)
        assertEquals(1920, summary.maxWidth)
        assertEquals(1080, summary.maxHeight)
        assertEquals(listOf("Japanese", "English"), summary.audioLanguages)
        assertEquals("Japanese", audioLanguageName("jpn", "Fallback"))
        assertEquals("Fallback", audioLanguageName("und", "Fallback"))
        assertNotNull(hlsQualityLabel(summary.maxWidth, summary.maxHeight))
        assertFalse(hlsQualitySortRank("1080p") > hlsQualitySortRank("720p"))
    }

    private fun withoutTmdbKey(block: suspend () -> Unit) = runBlocking {
        val previous = ScraperHttp.tmdbApiKeyProvider
        ScraperHttp.tmdbApiKeyProvider = { "" }
        try {
            block()
        } finally {
            ScraperHttp.tmdbApiKeyProvider = previous
        }
    }
}
