package com.streamflow.app.integrations.scrapers

import com.streamflow.app.testutil.TestHttpServer
import java.net.URLDecoder
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetMirrorScraperTest {

    @After
    fun clearDiscoveryCache() {
        NetMirrorScraper.clearDiscoveryCacheForTests()
    }

    private val master1080Plain = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=1000000,RESOLUTION=1920x1080
        v.m3u8
    """.trimIndent()

    private val master1080MultiAudio = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="English",LANGUAGE="en",URI="a-en.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Hindi",LANGUAGE="hi",URI="a-hi.m3u8"
        #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs",NAME="English",LANGUAGE="en",URI="en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080,AUDIO="a"
        v1.m3u8
    """.trimIndent()

    private val master720Plain = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=1280x720
        v.m3u8
    """.trimIndent()

    private fun queryParam(target: String, key: String): String? {
        val query = target.substringAfter('?', "")
        if (query.isEmpty()) return null
        return query.split('&')
            .firstOrNull { it.substringBefore('=') == key }
            ?.substringAfter('=', "")
            ?.let { URLDecoder.decode(it, "UTF-8") }
    }

    private fun searchHits(vararg hits: Pair<String, String>): String =
        JSONObject()
            .put(
                "searchResult",
                JSONArray().apply {
                    hits.forEach { (id, title) -> put(JSONObject().put("id", id).put("t", title)) }
                },
            )
            .toString()

    @Test
    fun resolvesMovieWithPlaybackHeadersQualityAndMultiAudio() = runBlocking {
        TestHttpServer().use { server ->
            val searchOttHeaders = CopyOnWriteArrayList<String>()
            val searchTargets = CopyOnWriteArrayList<String>()
            val nfSearchHeaders = AtomicReference<Map<String, String>>()
            val postTargets = CopyOnWriteArrayList<String>()
            val playerTargets = CopyOnWriteArrayList<String>()
            val masterHeaders = AtomicReference<Map<String, String>>()

            server.route("/search.php") { exchange ->
                val ott = exchange.headers["ott"].orEmpty()
                searchOttHeaders += ott
                searchTargets += exchange.rawTarget
                if (ott == "nf") {
                    nfSearchHeaders.set(exchange.headers)
                    exchange.respond(200, searchHits("m1" to "Fight Club"))
                } else {
                    exchange.respond(200, searchHits())
                }
            }
            server.route("/post.php") { exchange ->
                postTargets += exchange.rawTarget
                exchange.respond(
                    200,
                    JSONObject()
                        .put("title", "Fight Club")
                        .put("type", "m")
                        .put("year", "1999")
                        .put("main_id", "m1")
                        .put("season", JSONArray())
                        .put("episodes", JSONArray().put(JSONObject.NULL))
                        .toString(),
                )
            }
            server.route("/player.php") { exchange ->
                playerTargets += exchange.rawTarget
                exchange.respond(
                    200,
                    JSONObject()
                        .put("status", "otp")
                        .put("video_link", server.url("/master/m1.m3u8"))
                        .put("referer", "https://net90.cc")
                        .toString(),
                )
            }
            server.route("/master/m1.m3u8") { exchange ->
                masterHeaders.set(exchange.headers)
                exchange.respond(200, master1080MultiAudio, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = NetMirrorScraper(ScraperHttp(), baseUrl = server.baseUrl)
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "550",
                    mediaType = "movie",
                    season = 1,
                    episode = 1,
                    title = "Fight Club",
                    year = 1999,
                ),
            )

            assertEquals(1, results.size)
            val result = results.first()
            assertEquals(server.url("/master/m1.m3u8"), result.url)
            assertEquals("Fight Club", result.title)
            assertEquals("1080p", result.quality)
            assertEquals("hls", result.type)
            assertEquals("application/vnd.apple.mpegurl", result.mimeType)
            assertEquals("NetMirror", result.provider)
            assertTrue(result.name.orEmpty().contains("Netflix"))
            assertTrue(result.name.orEmpty().contains("1080p"))
            assertTrue(result.name.orEmpty().contains("Multi-Audio"))
            assertEquals(1, result.subtitleCount)
            assertEquals("https://net90.cc", result.headers?.get("Referer"))
            assertEquals("https://net90.cc", result.headers?.get("Origin"))
            assertTrue(result.headers?.get("User-Agent").orEmpty().contains("Mozilla"))

            // All three OTT lanes searched; the nf lane carried the API headers.
            assertTrue(searchOttHeaders.containsAll(listOf("nf", "pv", "hs")))
            assertTrue(searchTargets.any { it.contains("Fight") && it.contains("Club") })
            val seenNfHeaders = nfSearchHeaders.get()
            assertEquals("NetmirrorNewTV v1.0", seenNfHeaders["x-requested-with"])
            assertTrue(seenNfHeaders["user-agent"].orEmpty().contains("Mozilla"))
            assertTrue(postTargets.any { it.contains("id=m1") })
            assertTrue(playerTargets.any { it.contains("id=m1") })

            // Playback headers were actually sent with the master request.
            val seenMasterHeaders = masterHeaders.get()
            assertEquals("https://net90.cc", seenMasterHeaders["referer"])
            assertEquals("https://net90.cc", seenMasterHeaders["origin"])
            assertTrue(seenMasterHeaders["user-agent"].orEmpty().contains("Mozilla"))
        }
    }

    @Test
    fun resolvesSeriesEpisodeViaPagedSeasonEpisodes() = runBlocking {
        TestHttpServer().use { server ->
            val episodeTargets = CopyOnWriteArrayList<String>()
            val playerTargets = CopyOnWriteArrayList<String>()

            server.route("/search.php") { exchange ->
                if (exchange.headers["ott"] == "nf") {
                    exchange.respond(200, searchHits("show1" to "Example Show"))
                } else {
                    exchange.respond(200, searchHits())
                }
            }
            server.route("/post.php") { exchange ->
                val seasons = JSONArray()
                    .put(JSONObject().put("id", "s1").put("s", "Season 1 (8 EP)").put("selected", false))
                    .put(JSONObject().put("id", "s2").put("s", "Season 2 (10 EP)").put("selected", true))
                exchange.respond(
                    200,
                    JSONObject()
                        .put("title", "Example Show")
                        .put("type", "t")
                        .put("year", "2015")
                        .put("main_id", "show1")
                        .put("season", seasons)
                        .put(
                            "episodes",
                            JSONArray().put(JSONObject().put("id", "emb-e1").put("ep", "1").put("t", "Pilot")),
                        )
                        .put("nextPageShow", 1)
                        .put("nextPageSeason", "s2")
                        .toString(),
                )
            }
            server.route("/episodes.php") { exchange ->
                episodeTargets += exchange.rawTarget
                val episodes = JSONArray()
                    .put(JSONObject().put("id", "s2e1").put("ep", "1"))
                    .put(JSONObject().put("id", "s2e2").put("ep", "2"))
                    .put(JSONObject().put("id", "s2e3").put("ep", "3"))
                    .put(JSONObject().put("id", "s2e4").put("ep", "4"))
                exchange.respond(
                    200,
                    JSONObject().put("episodes", episodes).put("nextPageShow", 0).toString(),
                )
            }
            server.route("/player.php") { exchange ->
                playerTargets += exchange.rawTarget
                val id = queryParam(exchange.rawTarget, "id").orEmpty()
                exchange.respond(
                    200,
                    JSONObject()
                        .put("video_link", server.url("/master/$id.m3u8"))
                        .put("referer", "https://net90.cc")
                        .toString(),
                )
            }
            server.route("/master/s2e3.m3u8") { exchange ->
                exchange.respond(200, master720Plain, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = NetMirrorScraper(ScraperHttp(), baseUrl = server.baseUrl)
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "1399",
                    mediaType = "tv",
                    season = 2,
                    episode = 3,
                    title = "Example Show",
                    year = 2015,
                ),
            )

            assertEquals(1, results.size)
            val result = results.first()
            assertEquals(server.url("/master/s2e3.m3u8"), result.url)
            assertEquals("Example Show S02E03", result.title)
            assertEquals("720p", result.quality)
            assertTrue(result.name.orEmpty().contains("720p"))
            assertTrue(!result.name.orEmpty().contains("Multi-Audio"))
            assertTrue(episodeTargets.any { it.contains("id=s2") && it.contains("page=1") })
            assertTrue(playerTargets.any { it.contains("id=s2e3") })
        }
    }

    @Test
    fun picksSeriesOverSameTitleMovieForTvRequest() = runBlocking {
        TestHttpServer().use { server ->
            val playerTargets = CopyOnWriteArrayList<String>()

            server.route("/search.php") { exchange ->
                if (exchange.headers["ott"] == "nf") {
                    exchange.respond(
                        200,
                        searchHits("movie-boys" to "The Boys", "series-boys" to "The Boys"),
                    )
                } else {
                    exchange.respond(200, searchHits())
                }
            }
            server.route("/post.php") { exchange ->
                when (queryParam(exchange.rawTarget, "id")) {
                    "movie-boys" -> exchange.respond(
                        200,
                        JSONObject()
                            .put("title", "The Boys")
                            .put("type", "m")
                            .put("year", "2024")
                            .put("main_id", "movie-boys")
                            .put("season", JSONArray())
                            .put("episodes", JSONArray().put(JSONObject.NULL))
                            .toString(),
                    )
                    else -> exchange.respond(
                        200,
                        JSONObject()
                            .put("title", "The Boys")
                            .put("type", "t")
                            .put("year", "2019")
                            .put("main_id", "series-boys")
                            .put(
                                "season",
                                JSONArray().put(
                                    JSONObject().put("id", "bs1").put("s", "Season 1 (8 EP)").put("selected", true),
                                ),
                            )
                            .put(
                                "episodes",
                                JSONArray().put(JSONObject().put("id", "bse1").put("ep", "1").put("t", "Pilot")),
                            )
                            .put("nextPageShow", 0)
                            .put("nextPageSeason", "bs1")
                            .toString(),
                    )
                }
            }
            server.route("/episodes.php") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("episodes", JSONArray().put(JSONObject().put("id", "bse1").put("ep", "1")))
                        .put("nextPageShow", 0)
                        .toString(),
                )
            }
            server.route("/player.php") { exchange ->
                playerTargets += exchange.rawTarget
                val id = queryParam(exchange.rawTarget, "id").orEmpty()
                exchange.respond(
                    200,
                    JSONObject()
                        .put("video_link", server.url("/master/$id.m3u8"))
                        .put("referer", "https://net90.cc")
                        .toString(),
                )
            }
            server.route("/master/bse1.m3u8") { exchange ->
                exchange.respond(200, master1080Plain, "application/vnd.apple.mpegurl")
            }
            server.route("/master/movie-boys.m3u8") { exchange ->
                exchange.respond(200, master1080Plain, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = NetMirrorScraper(ScraperHttp(), baseUrl = server.baseUrl)
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "76479",
                    mediaType = "tv",
                    season = 1,
                    episode = 1,
                    title = "The Boys",
                    year = 2019,
                ),
            )

            assertEquals(1, results.size)
            assertEquals(server.url("/master/bse1.m3u8"), results.first().url)
            assertEquals("The Boys S01E01", results.first().title)
            assertTrue(playerTargets.any { it.contains("id=bse1") })
            assertTrue(playerTargets.none { it.contains("id=movie-boys") })
        }
    }

    @Test
    fun deadMasterLaneIsSkippedAndOtherLaneStillResolves() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/search.php") { exchange ->
                when (exchange.headers["ott"]) {
                    "nf" -> exchange.respond(200, searchHits("m1" to "Some Film"))
                    "pv" -> exchange.respond(200, searchHits("p1" to "Some Film"))
                    else -> exchange.respond(200, searchHits())
                }
            }
            server.route("/post.php") { exchange ->
                val id = queryParam(exchange.rawTarget, "id").orEmpty()
                exchange.respond(
                    200,
                    JSONObject()
                        .put("title", "Some Film")
                        .put("type", "m")
                        .put("year", "2020")
                        .put("main_id", id)
                        .put("season", JSONArray())
                        .put("episodes", JSONArray().put(JSONObject.NULL))
                        .toString(),
                )
            }
            server.route("/player.php") { exchange ->
                val id = queryParam(exchange.rawTarget, "id").orEmpty()
                exchange.respond(
                    200,
                    JSONObject()
                        .put("video_link", server.url("/master/$id.m3u8"))
                        .put("referer", "https://net90.cc")
                        .toString(),
                )
            }
            server.route("/master/m1.m3u8") { exchange ->
                exchange.respond(200, "<html>not a playlist</html>", "text/html")
            }
            server.route("/master/p1.m3u8") { exchange ->
                exchange.respond(200, master1080Plain, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = NetMirrorScraper(ScraperHttp(), baseUrl = server.baseUrl)
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "999",
                    mediaType = "movie",
                    season = 1,
                    episode = 1,
                    title = "Some Film",
                    year = 2020,
                ),
            )

            assertEquals(1, results.size)
            assertEquals(server.url("/master/p1.m3u8"), results.first().url)
            assertTrue(results.first().name.orEmpty().contains("Prime Video"))
        }
    }

    @Test
    fun doesNotResolveEpisodeFromWrongSeasonEmbeddedList() = runBlocking {
        TestHttpServer().use { server ->
            val episodeTargets = CopyOnWriteArrayList<String>()
            val playerTargets = CopyOnWriteArrayList<String>()

            server.route("/search.php") { exchange ->
                if (exchange.headers["ott"] == "nf") {
                    exchange.respond(200, searchHits("show1" to "Example Show"))
                } else {
                    exchange.respond(200, searchHits())
                }
            }
            server.route("/post.php") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("title", "Example Show")
                        .put("type", "t")
                        .put("year", "2015")
                        .put("main_id", "show1")
                        .put(
                            "season",
                            JSONArray().put(
                                JSONObject().put("id", "s5").put("s", "Season 5 (10 EP)").put("selected", true),
                            ),
                        )
                        .put(
                            "episodes",
                            JSONArray().put(JSONObject().put("id", "s5e3").put("ep", "3")),
                        )
                        .put("nextPageShow", 1)
                        .put("nextPageSeason", "s5")
                        .toString(),
                )
            }
            server.route("/episodes.php") { exchange ->
                episodeTargets += exchange.rawTarget
                exchange.respond(
                    200,
                    JSONObject()
                        .put("episodes", JSONArray().put(JSONObject().put("id", "s5e3").put("ep", "3")))
                        .put("nextPageShow", 0)
                        .toString(),
                )
            }
            server.route("/player.php") { exchange ->
                playerTargets += exchange.rawTarget
                exchange.respond(200, JSONObject().toString())
            }

            server.start()

            val scraper = NetMirrorScraper(ScraperHttp(), baseUrl = server.baseUrl)
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "1399",
                    mediaType = "tv",
                    season = 2,
                    episode = 3,
                    title = "Example Show",
                    year = 2015,
                ),
            )

            // Requested S02E03 must not silently resolve to the Season 5 episode numbered 3.
            assertTrue(results.isEmpty())
            assertTrue(episodeTargets.none { it.contains("id=s5") })
            assertTrue(playerTargets.isEmpty())
        }
    }

    @Test
    fun returnsEmptyWhenSearchFails() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/search.php") { exchange ->
                exchange.respond(500, "down", "text/plain")
            }
            server.start()

            val scraper = NetMirrorScraper(ScraperHttp(), baseUrl = server.baseUrl)
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "550",
                    mediaType = "movie",
                    season = 1,
                    episode = 1,
                    title = "Fight Club",
                    year = 1999,
                ),
            )

            assertTrue(results.isEmpty())
        }
    }

    @Test
    fun rejectsBelowThresholdCandidateBeforeYearTieBreak() = runBlocking {
        // Scores that drive this scenario: the year-matching candidate is below the accept
        // threshold, so the acceptable candidate must win despite the year bonus favoring
        // the weak one.
        assertEquals(0.5, netMirrorTitleScore("Alpha", "Alpha Beta Gamma"), 0.001)
        assertEquals(2.0 / 3.0, netMirrorTitleScore("Alpha Beta Delta", "Alpha Beta Gamma"), 0.001)

        TestHttpServer().use { server ->
            val playerTargets = CopyOnWriteArrayList<String>()

            server.route("/search.php") { exchange ->
                if (exchange.headers["ott"] == "nf") {
                    exchange.respond(
                        200,
                        searchHits("a1" to "Alpha", "b1" to "Alpha Beta Delta"),
                    )
                } else {
                    exchange.respond(200, searchHits())
                }
            }
            server.route("/post.php") { exchange ->
                val (id, year, seasonId, episodeId) = when (queryParam(exchange.rawTarget, "id")) {
                    "a1" -> listOf("a1", "2015", "sa", "aep1")
                    else -> listOf("b1", "1999", "sb", "bep1")
                }
                exchange.respond(
                    200,
                    JSONObject()
                        .put("title", "Show")
                        .put("type", "t")
                        .put("year", year)
                        .put("main_id", id)
                        .put(
                            "season",
                            JSONArray().put(
                                JSONObject().put("id", seasonId).put("s", "Season 1 (8 EP)").put("selected", true),
                            ),
                        )
                        .put(
                            "episodes",
                            JSONArray().put(JSONObject().put("id", episodeId).put("ep", "1")),
                        )
                        .put("nextPageShow", 0)
                        .put("nextPageSeason", seasonId)
                        .toString(),
                )
            }
            server.route("/episodes.php") { exchange ->
                val episodeId = if (queryParam(exchange.rawTarget, "id") == "sa") "aep1" else "bep1"
                exchange.respond(
                    200,
                    JSONObject()
                        .put("episodes", JSONArray().put(JSONObject().put("id", episodeId).put("ep", "1")))
                        .put("nextPageShow", 0)
                        .toString(),
                )
            }
            server.route("/player.php") { exchange ->
                playerTargets += exchange.rawTarget
                val id = queryParam(exchange.rawTarget, "id").orEmpty()
                exchange.respond(
                    200,
                    JSONObject()
                        .put("video_link", server.url("/master/$id.m3u8"))
                        .put("referer", "https://net90.cc")
                        .toString(),
                )
            }
            server.route("/master/aep1.m3u8") { exchange ->
                exchange.respond(200, master1080Plain, "application/vnd.apple.mpegurl")
            }
            server.route("/master/bep1.m3u8") { exchange ->
                exchange.respond(200, master1080Plain, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = NetMirrorScraper(ScraperHttp(), baseUrl = server.baseUrl)
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "555",
                    mediaType = "tv",
                    season = 1,
                    episode = 1,
                    title = "Alpha Beta Gamma",
                    year = 2015,
                ),
            )

            assertEquals(1, results.size)
            assertEquals(server.url("/master/bep1.m3u8"), results.first().url)
            assertTrue(playerTargets.any { it.contains("id=bep1") })
            assertTrue(playerTargets.none { it.contains("id=aep1") })
        }
    }

    @Test
    fun fallsBackToNextRootWhenFirstRootIsUnreachable() = runBlocking {
        val deadServer = TestHttpServer()
        val deadUrl = deadServer.baseUrl
        deadServer.close()

        TestHttpServer().use { server ->
            val goodSearchCalls = AtomicInteger()

            server.route("/search.php") { exchange ->
                goodSearchCalls.incrementAndGet()
                if (exchange.headers["ott"] == "nf") {
                    exchange.respond(200, searchHits("m1" to "Fight Club"))
                } else {
                    exchange.respond(200, searchHits())
                }
            }
            server.route("/post.php") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("title", "Fight Club")
                        .put("type", "m")
                        .put("year", "1999")
                        .put("main_id", "m1")
                        .put("season", JSONArray())
                        .put("episodes", JSONArray().put(JSONObject.NULL))
                        .toString(),
                )
            }
            server.route("/player.php") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("video_link", server.url("/master/m1.m3u8"))
                        .put("referer", "https://net90.cc")
                        .toString(),
                )
            }
            server.route("/master/m1.m3u8") { exchange ->
                exchange.respond(200, master1080Plain, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = NetMirrorScraper(
                ScraperHttp(),
                rootOverrides = listOf(deadUrl, server.baseUrl),
            )
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "550",
                    mediaType = "movie",
                    season = 1,
                    episode = 1,
                    title = "Fight Club",
                    year = 1999,
                ),
            )

            assertEquals(1, results.size)
            assertEquals(server.url("/master/m1.m3u8"), results.first().url)
            // One winning probe plus the three lane searches on the healthy root.
            assertEquals(4, goodSearchCalls.get())
        }
    }

    @Test
    fun discoversRootViaTokenWhenKnownRootsFail() = runBlocking {
        NetMirrorScraper.clearDiscoveryCacheForTests()
        val deadServer = TestHttpServer()
        val deadUrl = deadServer.baseUrl
        deadServer.close()

        TestHttpServer().use { server ->
            val checkCalls = AtomicInteger()

            server.route("/checknewtv.php") { exchange ->
                checkCalls.incrementAndGet()
                val token = Base64.getEncoder()
                    .encodeToString(server.baseUrl.toByteArray(Charsets.UTF_8))
                exchange.respond(200, JSONObject().put("token_hash", token).toString())
            }
            server.route("/newtv/search.php") { exchange ->
                if (exchange.headers["ott"] == "nf") {
                    exchange.respond(200, searchHits("d1" to "Discovery Film"))
                } else {
                    exchange.respond(200, searchHits())
                }
            }
            server.route("/newtv/post.php") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("title", "Discovery Film")
                        .put("type", "m")
                        .put("year", "2021")
                        .put("main_id", "d1")
                        .put("season", JSONArray())
                        .put("episodes", JSONArray().put(JSONObject.NULL))
                        .toString(),
                )
            }
            server.route("/newtv/player.php") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("video_link", server.url("/master/disc.m3u8"))
                        .put("referer", "https://net90.cc")
                        .toString(),
                )
            }
            server.route("/master/disc.m3u8") { exchange ->
                exchange.respond(200, master1080Plain, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = NetMirrorScraper(
                ScraperHttp(),
                rootOverrides = listOf(deadUrl),
                discoveryOrigins = listOf(server.baseUrl),
            )
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "777",
                    mediaType = "movie",
                    season = 1,
                    episode = 1,
                    title = "Discovery Film",
                    year = 2021,
                ),
            )

            assertEquals(1, results.size)
            assertEquals(server.url("/master/disc.m3u8"), results.first().url)
            assertTrue(checkCalls.get() >= 1)
        }
    }

    @Test
    fun doesNotRediscoverRootWhenSearchAnswersHttpError() = runBlocking {
        TestHttpServer().use { server ->
            val searchCalls = AtomicInteger()

            server.route("/search.php") { exchange ->
                if (searchCalls.incrementAndGet() == 1) {
                    // The root probe: a healthy, parseable answer so this root is picked.
                    exchange.respond(200, searchHits())
                } else {
                    exchange.respond(500, "down", "text/plain")
                }
            }

            server.start()

            val scraper = NetMirrorScraper(
                ScraperHttp(),
                rootOverrides = listOf(server.baseUrl),
                discoveryOrigins = listOf(server.baseUrl),
            )
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "550",
                    mediaType = "movie",
                    season = 1,
                    episode = 1,
                    title = "Fight Club",
                    year = 1999,
                ),
            )

            assertTrue(results.isEmpty())
            // Probe plus three lane searches. The HTTP 500s count as "reached", so no
            // fresh-root retry (which would add a second probe plus three more searches).
            assertEquals(4, searchCalls.get())
        }
    }

    @Test
    fun doesNotClaimMultiAudioForUnknownRendition() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/search.php") { exchange ->
                if (exchange.headers["ott"] == "nf") {
                    exchange.respond(200, searchHits("m1" to "Some Film"))
                } else {
                    exchange.respond(200, searchHits())
                }
            }
            server.route("/post.php") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("title", "Some Film")
                        .put("type", "m")
                        .put("year", "2020")
                        .put("main_id", "m1")
                        .put("season", JSONArray())
                        .put("episodes", JSONArray().put(JSONObject.NULL))
                        .toString(),
                )
            }
            server.route("/player.php") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put("video_link", server.url("/master/m1.m3u8"))
                        .put("referer", "https://net90.cc")
                        .toString(),
                )
            }
            server.route("/master/m1.m3u8") { exchange ->
                val master = """
                    #EXTM3U
                    #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="English",LANGUAGE="en",URI="a-en.m3u8"
                    #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="6. Unknown",LANGUAGE="und",URI="a-und.m3u8"
                    #EXT-X-STREAM-INF:BANDWIDTH=1000000,RESOLUTION=1920x1080,AUDIO="aac"
                    v.m3u8
                """.trimIndent()
                exchange.respond(200, master, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = NetMirrorScraper(ScraperHttp(), baseUrl = server.baseUrl)
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "999",
                    mediaType = "movie",
                    season = 1,
                    episode = 1,
                    title = "Some Film",
                    year = 2020,
                ),
            )

            assertEquals(1, results.size)
            assertTrue(results.first().name.orEmpty().contains("Netflix"))
            assertTrue(!results.first().name.orEmpty().contains("Multi-Audio"))
        }
    }

    @Test
    fun discoveryRacesSlowKnownRootProbeInParallel() = runBlocking {
        NetMirrorScraper.clearDiscoveryCacheForTests()
        TestHttpServer().use { slowServer ->
            TestHttpServer().use { discoveryServer ->
                val knownFinished = AtomicBoolean(false)
                val discoverySawKnownFinished = AtomicBoolean(true)

                slowServer.route("/search.php") { exchange ->
                    Thread.sleep(2_500)
                    knownFinished.set(true)
                    exchange.respond(200, searchHits())
                }
                discoveryServer.route("/checknewtv.php") { exchange ->
                    // Recorded while the slow known-root probe is still in flight: if discovery
                    // ran only after known roots settled, this would already be true.
                    discoverySawKnownFinished.set(knownFinished.get())
                    val token = Base64.getEncoder()
                        .encodeToString(discoveryServer.baseUrl.toByteArray(Charsets.UTF_8))
                    exchange.respond(200, JSONObject().put("token_hash", token).toString())
                }
                discoveryServer.route("/newtv/search.php") { exchange ->
                    if (exchange.headers["ott"] == "nf") {
                        exchange.respond(200, searchHits("r1" to "Race Film"))
                    } else {
                        exchange.respond(200, searchHits())
                    }
                }
                discoveryServer.route("/newtv/post.php") { exchange ->
                    exchange.respond(
                        200,
                        JSONObject()
                            .put("title", "Race Film")
                            .put("type", "m")
                            .put("year", "2023")
                            .put("main_id", "r1")
                            .put("season", JSONArray())
                            .put("episodes", JSONArray().put(JSONObject.NULL))
                            .toString(),
                    )
                }
                discoveryServer.route("/newtv/player.php") { exchange ->
                    exchange.respond(
                        200,
                        JSONObject()
                            .put("video_link", discoveryServer.url("/master/race.m3u8"))
                            .put("referer", "https://net90.cc")
                            .toString(),
                    )
                }
                discoveryServer.route("/master/race.m3u8") { exchange ->
                    exchange.respond(200, master1080Plain, "application/vnd.apple.mpegurl")
                }

                slowServer.start()
                discoveryServer.start()

                val scraper = NetMirrorScraper(
                    ScraperHttp(),
                    rootOverrides = listOf(slowServer.baseUrl),
                    discoveryOrigins = listOf(discoveryServer.baseUrl),
                )
                val results = scraper.getStreams(
                    ScrapeRequest(
                        tmdbId = "909",
                        mediaType = "movie",
                        season = 1,
                        episode = 1,
                        title = "Race Film",
                        year = 2023,
                    ),
                )

                assertEquals(1, results.size)
                assertEquals(discoveryServer.url("/master/race.m3u8"), results.first().url)
                assertTrue(!discoverySawKnownFinished.get())
            }
        }
    }

    @Test
    fun pureHelpersNormalizeRootsDecodeTokensAndParseNumbers() {
        assertEquals("https://tv.imgcdn.kim/newtv", netMirrorNormalizeRoot("https://tv.imgcdn.kim"))
        assertEquals("https://tv.imgcdn.kim/newtv", netMirrorNormalizeRoot("https://tv.imgcdn.kim/newtv"))
        assertEquals("https://tv.imgcdn.kim/newtv", netMirrorNormalizeRoot("https://tv.imgcdn.kim/newtv/"))
        assertEquals("https://tv.imgcdn.kim/newtv", netMirrorNormalizeRoot("  https://tv.imgcdn.kim  "))

        val encodedOrigin = Base64.getEncoder().encodeToString("https://tv.imgcdn.kim".toByteArray(Charsets.UTF_8))
        assertEquals("https://tv.imgcdn.kim", decodeNetMirrorTokenHash(encodedOrigin))
        assertNull(decodeNetMirrorTokenHash("!!!not-base64!!!"))
        assertNull(
            decodeNetMirrorTokenHash(
                Base64.getEncoder().encodeToString("ftp://example.invalid".toByteArray(Charsets.UTF_8)),
            ),
        )

        assertEquals(1, netMirrorSeasonNumber("Season 1 (8 EP)", 0))
        assertEquals(12, netMirrorSeasonNumber("Season 12 (24 EP)", 0))
        assertEquals(3, netMirrorSeasonNumber(null, 2))
        assertEquals(1, netMirrorSeasonNumber("Specials", 0))

        assertEquals(3, netMirrorEpisodeNumber("3"))
        assertEquals(12, netMirrorEpisodeNumber("E12"))
        assertNull(netMirrorEpisodeNumber(null))
        assertNull(netMirrorEpisodeNumber("abc"))

        assertEquals(1.0, netMirrorTitleScore("Fight Club", "Fight Club"), 0.001)
        assertEquals(1.0, netMirrorTitleScore("The Boys", "the boys"), 0.001)
        val diabolical = netMirrorTitleScore("The Boys Presents: Diabolical", "The Boys")
        assertTrue(diabolical < 1.0)
        assertTrue(diabolical >= 0.8)
        assertTrue(netMirrorTitleScore("Totally Different", "Fight Club") < 0.6)

        assertNull(netMirrorKnownAudioLanguage("6. Unknown"))
        assertNull(netMirrorKnownAudioLanguage("und"))
        assertNull(netMirrorKnownAudioLanguage("  "))
        assertEquals("Czech", netMirrorKnownAudioLanguage("1. Czech"))
        assertEquals("English", netMirrorKnownAudioLanguage("English"))

        assertNull(NetMirrorScraper.retryPickBudgetMs(4_000))
        assertNull(NetMirrorScraper.retryPickBudgetMs(5_999))
        assertEquals(2_000L, NetMirrorScraper.retryPickBudgetMs(6_000))
        assertEquals(8_000L, NetMirrorScraper.retryPickBudgetMs(12_000))
        assertEquals(10_000L, NetMirrorScraper.retryPickBudgetMs(24_000))
    }
}
