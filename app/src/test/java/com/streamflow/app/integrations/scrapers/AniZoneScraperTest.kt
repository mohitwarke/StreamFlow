package com.streamflow.app.integrations.scrapers

import com.streamflow.app.testutil.TestHttpServer
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AniZoneScraperTest {

    private val masterMultiAudio = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Japanese",LANGUAGE="ja",URI="ja.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="English",LANGUAGE="en",URI="en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=5200000,RESOLUTION=1920x1080,AUDIO="a"
        1080.m3u8
    """.trimIndent()

    private val masterJapanese = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Japanese",LANGUAGE="ja",URI="ja.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=2600000,RESOLUTION=1280x720,AUDIO="a"
        720.m3u8
    """.trimIndent()

    @Test
    fun resolvesLaterSeasonWithArmFallbackMultiAudioAndEnglishFirstSubtitles() = runBlocking {
        TestHttpServer().use { server ->
            val graphqlBody = AtomicReference<String>()
            val searchTarget = AtomicReference<String>()
            val watchHeaders = AtomicReference<Map<String, String>>()
            val masterHeaders = AtomicReference<Map<String, String>>()
            val watchTargets = ArrayList<String>()

            server.route("/themoviedb") { exchange ->
                assertTrue(exchange.rawTarget.contains("id=95479"))
                val arm = JSONArray()
                    .put(armEntry("TV", 1, anilist = 100, mal = 100, kitsu = 100))
                    .put(armEntry("TV", 1, anilist = 40748, mal = 40748, kitsu = 4001))
                exchange.respond(200, arm.toString())
            }
            server.route("/graphql") { exchange ->
                graphqlBody.set(exchange.requestBody)
                val media = JSONObject()
                    .put(
                        "title",
                        JSONObject()
                            .put("english", "JUJUTSU KAISEN Season 2")
                            .put("romaji", "Jujutsu Kaisen 2nd Season"),
                    )
                    .put("seasonYear", 2023)
                    .put("startDate", JSONObject().put("year", 2023))
                exchange.respond(200, JSONObject().put("data", JSONObject().put("Media", media)).toString())
            }
            server.route("/anime") { exchange ->
                searchTarget.set(exchange.rawTarget)
                val items = JSONArray()
                    .put(
                        JSONObject()
                            .put("slug", "jjk-s1")
                            .put("main_title", "Jujutsu Kaisen")
                            .put("type", "TV")
                            .put("start_year", 2020)
                            .put("title_list", JSONObject().put("en", "JUJUTSU KAISEN")),
                    )
                    .put(
                        JSONObject()
                            .put("slug", "jjk-s2")
                            .put("main_title", "Jujutsu Kaisen (2023)")
                            .put("type", "TV")
                            .put("start_year", 2023)
                            .put("title_list", JSONObject().put("en", "JUJUTSU KAISEN Season 2")),
                    )
                exchange.respond(200, searchHtml(items), "text/html")
            }
            server.route("/anime/jjk-s2/1") { exchange ->
                watchHeaders.set(exchange.headers)
                watchTargets += exchange.rawTarget
                val subtitles = JSONArray()
                    .put(JSONObject().put("file", server.url("/streams/es.vtt")).put("title", "Español").put("language", "es"))
                    .put(JSONObject().put("file", server.url("/streams/en.vtt")).put("title", "English"))
                    .put(JSONObject().put("file", server.url("/streams/en.vtt")).put("title", "English duplicate"))
                    .put(JSONObject().put("file", server.url("/streams/fr.vtt")).put("language", "French"))
                    .put(JSONObject().put("file", "ftp://bad/sub.vtt").put("title", "Bad"))
                val player = JSONObject()
                    .put("src", server.url("/media/jjk-s2.m3u8"))
                    .put("subtitles", subtitles)
                exchange.respond(200, playerHtml("vidstackPlayer", player), "text/html")
            }
            server.route("/media/jjk-s2.m3u8") { exchange ->
                masterHeaders.set(exchange.headers)
                exchange.respond(200, masterMultiAudio, "application/vnd.apple.mpegurl")
            }
            server.start()

            val scraper = AniZoneScraper(
                http = ScraperHttp(),
                baseUrl = server.url(""),
                armBaseUrl = server.url(""),
                anilistUrl = server.url("/graphql"),
                kitsuBaseUrl = server.url(""),
            )
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "95479",
                    mediaType = "tv",
                    season = 2,
                    episode = 1,
                    title = "Jujutsu Kaisen",
                    year = 2020,
                ),
            )

            // Season 2 fallback picked the 2nd TV entry (anilist 40748) and asked AniList with that id.
            assertTrue(graphqlBody.get().orEmpty().contains("\"id\":40748"))
            assertTrue(searchTarget.get().orEmpty().contains("search=JUJUTSU%20KAISEN%20Season%202"))
            assertTrue(searchTarget.get().orEmpty().contains("sort=title-asc"))
            assertEquals(listOf("/anime/jjk-s2/1"), watchTargets)

            val seenWatchHeaders = watchHeaders.get()
            assertEquals("text/html,application/json,*/*", seenWatchHeaders["accept"])
            assertEquals(null, seenWatchHeaders["referer"])
            assertEquals(null, seenWatchHeaders["origin"])
            assertTrue(seenWatchHeaders["user-agent"].orEmpty().contains("Mozilla"))

            val seenMasterHeaders = masterHeaders.get()
            assertTrue(seenMasterHeaders["user-agent"].orEmpty().contains("Mozilla"))
            assertNull(seenMasterHeaders["referer"])
            assertNull(seenMasterHeaders["origin"])

            assertEquals(1, results.size)
            val result = results.single()
            assertEquals("AniZone · Japanese + English · HLS", result.title)
            assertEquals("AniZone · Multi-audio · 1080p", result.name)
            assertEquals("1080p", result.quality)
            assertEquals("Multi-audio (Japanese + English)", result.language)
            assertEquals("AniZone", result.provider)
            assertEquals("hls", result.type)
            assertEquals("application/vnd.apple.mpegurl", result.mimeType)
            assertEquals(server.url("/media/jjk-s2.m3u8"), result.url)
            assertEquals(setOf("User-Agent"), result.headers?.keys)
            assertTrue(result.headers?.get("User-Agent").orEmpty().contains("Mozilla"))

            assertEquals(listOf("English", "Español", "French"), result.subtitles.map { it.label })
            assertEquals(listOf("en", "es", "fr"), result.subtitles.map { it.lang })
            assertEquals(
                listOf(
                    server.url("/streams/en.vtt"),
                    server.url("/streams/es.vtt"),
                    server.url("/streams/fr.vtt"),
                ),
                result.subtitles.map { it.url },
            )
            assertEquals(listOf("anizone-sub-0", "anizone-sub-1", "anizone-sub-2"), result.subtitles.map { it.id })
            assertTrue(result.subtitles.all { it.addonName == "AniZone" && it.isStreamProvided })
            assertTrue(result.subtitles.all { it.headers?.get("User-Agent")?.contains("Mozilla") == true })
        }
    }

    @Test
    fun resolvesMovieViaKitsuFallbackAndFallsBackToAutoQualityWhenMasterIsDead() = runBlocking {
        TestHttpServer().use { server ->
            val graphqlCalls = AtomicInteger()
            val kitsuTarget = AtomicReference<String>()
            val watchTargets = ArrayList<String>()

            server.route("/themoviedb") { exchange ->
                val arm = JSONArray()
                    .put(armEntry("MOVIE", null, anilist = null, mal = null, kitsu = 77))
                    .put(armEntry("TV", 1, anilist = 888, mal = 888, kitsu = 888))
                exchange.respond(200, arm.toString())
            }
            server.route("/graphql") { exchange ->
                graphqlCalls.incrementAndGet()
                exchange.respond(200, JSONObject().put("data", JSONObject()).toString())
            }
            server.route("/anime/77") { exchange ->
                kitsuTarget.set(exchange.rawTarget)
                val attributes = JSONObject()
                    .put("canonicalTitle", "Jujutsu Kaisen")
                    .put("titles", JSONObject().put("en", "JUJUTSU KAISEN").put("en_jp", "Jujutsu Kaisen"))
                    .put("startDate", "2023-07-06T00:00:00.000Z")
                val data = JSONObject().put("data", JSONObject().put("attributes", attributes))
                exchange.respond(200, data.toString())
            }
            server.route("/anime") { exchange ->
                val items = JSONArray()
                    // TV entry would exact-match but must be filtered out for movie requests.
                    .put(
                        JSONObject()
                            .put("slug", "tv-wrong")
                            .put("main_title", "Jujutsu Kaisen")
                            .put("type", "TV")
                            .put("start_year", 2023),
                    )
                    // Movie entry only matches via base-title prefix + year.
                    .put(
                        JSONObject()
                            .put("slug", "movie-good")
                            .put("main_title", "Jujutsu Kaisen The Movie")
                            .put("type", "Movie")
                            .put("start_year", 2023),
                    )
                exchange.respond(200, searchHtml(items), "text/html")
            }
            server.route("/anime/movie-good/1") { exchange ->
                watchTargets += exchange.rawTarget
                val player = JSONObject().put("src", server.url("/media/dead.m3u8"))
                exchange.respond(200, playerHtml("vidstackPlayer", player), "text/html")
            }
            server.route("/media/dead.m3u8") { exchange ->
                exchange.respond(403, "forbidden", "text/plain")
            }
            server.start()

            val scraper = AniZoneScraper(
                http = ScraperHttp(),
                baseUrl = server.url(""),
                armBaseUrl = server.url(""),
                anilistUrl = server.url("/graphql"),
                kitsuBaseUrl = server.url(""),
            )
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "123",
                    mediaType = "movie",
                    season = 1,
                    episode = 5,
                    title = "Jujutsu Kaisen",
                    year = 2023,
                ),
            )

            assertEquals(0, graphqlCalls.get())
            assertEquals("/anime/77", kitsuTarget.get())
            assertEquals(listOf("/anime/movie-good/1"), watchTargets)
            assertEquals(1, results.size)
            val result = results.single()
            assertEquals("AniZone · Japanese · HLS", result.title)
            assertEquals("AniZone · Japanese · Auto", result.name)
            assertEquals("Auto", result.quality)
            assertEquals("Japanese", result.language)
            assertEquals(server.url("/media/dead.m3u8"), result.url)
            assertTrue(result.subtitles.isEmpty())
        }
    }

    @Test
    fun supportsPrefixedTrackerIdsThroughArmIdsEndpoint() = runBlocking {
        TestHttpServer().use { server ->
            val armIdsTarget = AtomicReference<String>()
            val graphqlBody = AtomicReference<String>()
            val kitsuHits = AtomicInteger()

            server.route("/ids") { exchange ->
                armIdsTarget.set(exchange.rawTarget)
                exchange.respond(200, JSONObject().put("myanimelist", 40748).toString())
            }
            server.route("/graphql") { exchange ->
                graphqlBody.set(exchange.requestBody)
                val media = JSONObject()
                    .put("title", JSONObject().put("english", "One Piece").put("romaji", "One Piece"))
                    .put("seasonYear", 1999)
                exchange.respond(200, JSONObject().put("data", JSONObject().put("Media", media)).toString())
            }
            server.route("/anime/1") { exchange ->
                kitsuHits.incrementAndGet()
                val data = JSONObject().put(
                    "data",
                    JSONObject().put(
                        "attributes",
                        JSONObject()
                            .put("canonicalTitle", "One Piece")
                            .put("titles", JSONObject().put("en", "One Piece"))
                            .put("startDate", "1999-10-20T00:00:00.000Z"),
                    ),
                )
                exchange.respond(200, data.toString())
            }
            server.route("/anime") { exchange ->
                val items = JSONArray().put(
                    JSONObject()
                        .put("slug", "one-piece")
                        .put("main_title", "One Piece")
                        .put("type", "TV")
                        .put("start_year", 1999),
                )
                exchange.respond(200, searchHtml(items), "text/html")
            }
            server.route("/anime/one-piece/3") { exchange ->
                val player = JSONObject().put("src", server.url("/media/op.m3u8"))
                exchange.respond(200, playerHtml("vidstackPlayer", player), "text/html")
            }
            server.route("/media/op.m3u8") { exchange ->
                exchange.respond(200, masterJapanese, "application/vnd.apple.mpegurl")
            }
            server.start()

            val scraper = AniZoneScraper(
                http = ScraperHttp(),
                baseUrl = server.url(""),
                armBaseUrl = server.url(""),
                anilistUrl = server.url("/graphql"),
                kitsuBaseUrl = server.url(""),
            )

            val results = scraper.getStreams(
                ScrapeRequest(tmdbId = "mal:40748", mediaType = "tv", season = 1, episode = 3),
            )
            assertEquals(1, results.size)
            assertEquals("AniZone · Japanese · 720p", results.single().name)
            assertTrue(armIdsTarget.get().contains("source=myanimelist"))
            assertTrue(armIdsTarget.get().contains("id=40748"))
            assertTrue(graphqlBody.get().contains("idMal:40748"))
            assertEquals(0, kitsuHits.get())

            // kitsu: prefix falls back to the supplied id when ARM /ids fails / omits it.
            server.route("/ids") { exchange -> exchange.respond(503, "down", "text/plain") }
            val kitsuResults = scraper.getStreams(
                ScrapeRequest(tmdbId = "kitsu:1", mediaType = "tv", season = 1, episode = 3),
            )
            assertEquals(1, kitsuResults.size)
            assertEquals(1, kitsuHits.get())
        }
    }

    @Test
    fun seasonWithoutExplicitEntryFallsBackToNthTvEntrySortedByTrackerId() = runBlocking {
        TestHttpServer().use { server ->
            val graphqlBody = AtomicReference<String>()
            server.route("/themoviedb") { exchange ->
                val arm = JSONArray()
                    .put(armEntry("TV", 1, anilist = 30, mal = 30, kitsu = 30))
                    .put(armEntry("TV", 1, anilist = 20, mal = 20, kitsu = 20))
                    .put(armEntry("TV", 1, anilist = 10, mal = 10, kitsu = 10))
                exchange.respond(200, arm.toString())
            }
            server.route("/graphql") { exchange ->
                graphqlBody.set(exchange.requestBody)
                val media = JSONObject()
                    .put("title", JSONObject().put("english", "Show Season 3").put("romaji", "Show 3rd Season"))
                    .put("seasonYear", 2025)
                exchange.respond(200, JSONObject().put("data", JSONObject().put("Media", media)).toString())
            }
            server.route("/anime") { exchange ->
                val items = JSONArray().put(
                    JSONObject()
                        .put("slug", "show-s3")
                        .put("main_title", "Show Season 3")
                        .put("type", "TV")
                        .put("start_year", 2025),
                )
                exchange.respond(200, searchHtml(items), "text/html")
            }
            server.route("/anime/show-s3/1") { exchange ->
                val player = JSONObject().put("src", server.url("/media/show.m3u8"))
                exchange.respond(200, playerHtml("vidstackPlayer", player), "text/html")
            }
            server.route("/media/show.m3u8") { exchange ->
                exchange.respond(200, masterJapanese, "application/vnd.apple.mpegurl")
            }
            server.start()

            val scraper = AniZoneScraper(
                http = ScraperHttp(),
                baseUrl = server.url(""),
                armBaseUrl = server.url(""),
                anilistUrl = server.url("/graphql"),
                kitsuBaseUrl = server.url(""),
            )
            val results = scraper.getStreams(
                ScrapeRequest(tmdbId = "555", mediaType = "tv", season = 3, episode = 1),
            )
            assertEquals(1, results.size)
            // Sorted AniList ids are [10, 20, 30]; season 3 picks the 3rd entry (30).
            assertTrue(graphqlBody.get().contains("id:30"))
        }
    }

    @Test
    fun cachesLookupsUnlessBypassCacheIsRequested() = runBlocking {
        TestHttpServer().use { server ->
            val armCalls = AtomicInteger()
            val graphqlCalls = AtomicInteger()
            val searchCalls = AtomicInteger()
            val watchCalls = AtomicInteger()
            val masterCalls = AtomicInteger()

            server.route("/themoviedb") { exchange ->
                armCalls.incrementAndGet()
                exchange.respond(
                    200,
                    JSONArray().put(armEntry("TV", 1, anilist = 50, mal = 50, kitsu = 50)).toString(),
                )
            }
            server.route("/graphql") { exchange ->
                graphqlCalls.incrementAndGet()
                val media = JSONObject()
                    .put("title", JSONObject().put("english", "Cache Show").put("romaji", "Cache Show"))
                    .put("seasonYear", 2020)
                exchange.respond(200, JSONObject().put("data", JSONObject().put("Media", media)).toString())
            }
            server.route("/anime") { exchange ->
                searchCalls.incrementAndGet()
                val items = JSONArray().put(
                    JSONObject()
                        .put("slug", "cache-show")
                        .put("main_title", "Cache Show")
                        .put("type", "TV")
                        .put("start_year", 2020),
                )
                exchange.respond(200, searchHtml(items), "text/html")
            }
            server.route("/anime/cache-show/1") { exchange ->
                watchCalls.incrementAndGet()
                val player = JSONObject().put("src", server.url("/media/cache.m3u8"))
                exchange.respond(200, playerHtml("vidstackPlayer", player), "text/html")
            }
            server.route("/media/cache.m3u8") { exchange ->
                masterCalls.incrementAndGet()
                exchange.respond(200, masterJapanese, "application/vnd.apple.mpegurl")
            }
            server.start()

            val scraper = AniZoneScraper(
                http = ScraperHttp(),
                baseUrl = server.url(""),
                armBaseUrl = server.url(""),
                anilistUrl = server.url("/graphql"),
                kitsuBaseUrl = server.url(""),
            )
            val request = ScrapeRequest("123", "tv", 1, 1, title = "Cache Show", year = 2020)

            assertEquals(1, scraper.getStreams(request).size)
            assertEquals(1, scraper.getStreams(request).size)
            assertEquals(1, armCalls.get())
            assertEquals(1, graphqlCalls.get())
            assertEquals(1, searchCalls.get())
            assertEquals(1, watchCalls.get())
            assertEquals(2, masterCalls.get())

            assertEquals(1, scraper.getStreams(request.copy(bypassCache = true)).size)
            assertEquals(2, armCalls.get())
            assertEquals(2, graphqlCalls.get())
            assertEquals(2, searchCalls.get())
            assertEquals(2, watchCalls.get())
            assertEquals(3, masterCalls.get())
        }
    }

    @Test
    fun surfacesStageFailureDetailsAndKeepsLegitimateNoMatchNeutral() = runBlocking {
        TestHttpServer().use { server ->
            val armMode = AtomicInteger(0) // 0 = ok, 1 = 503, 2 = malformed, 3 = empty array
            val searchMode = AtomicInteger(0) // 0 = ok, 1 = 500
            val titlesMode = AtomicInteger(0) // 0 = ok, 1 = 503
            val watchMode = AtomicInteger(0) // 0 = ok, 1 = 404, 2 = unplayable page

            server.route("/themoviedb") { exchange ->
                when (armMode.get()) {
                    1 -> exchange.respond(503, "down", "text/plain")
                    2 -> exchange.respond(200, "<html>not json</html>", "text/html")
                    3 -> exchange.respond(200, "[]")
                    else -> exchange.respond(
                        200,
                        JSONArray().put(armEntry("TV", 1, anilist = 60, mal = 60, kitsu = 60)).toString(),
                    )
                }
            }
            server.route("/graphql") { exchange ->
                if (titlesMode.get() == 1) {
                    exchange.respond(503, "down", "text/plain")
                    return@route
                }
                val media = JSONObject()
                    .put("title", JSONObject().put("english", "Stage Show").put("romaji", "Stage Show"))
                    .put("seasonYear", 2020)
                exchange.respond(200, JSONObject().put("data", JSONObject().put("Media", media)).toString())
            }
            server.route("/anime") { exchange ->
                if (searchMode.get() == 1) {
                    exchange.respond(500, "boom", "text/plain")
                    return@route
                }
                val items = JSONArray().put(
                    JSONObject()
                        .put("slug", "stage-show")
                        .put("main_title", "Stage Show")
                        .put("type", "TV")
                        .put("start_year", 2020),
                )
                exchange.respond(200, searchHtml(items), "text/html")
            }
            server.route("/anime/stage-show/1") { exchange ->
                when (watchMode.get()) {
                    1 -> exchange.respond(404, "missing", "text/plain")
                    2 -> exchange.respond(200, "<html><body>no player here</body></html>", "text/html")
                    else -> {
                        val player = JSONObject().put("src", server.url("/media/stage.m3u8"))
                        exchange.respond(200, playerHtml("vidstackPlayer", player), "text/html")
                    }
                }
            }
            server.route("/media/stage.m3u8") { exchange ->
                exchange.respond(200, masterJapanese, "application/vnd.apple.mpegurl")
            }
            server.start()

            val scraper = AniZoneScraper(
                http = ScraperHttp(),
                baseUrl = server.url(""),
                armBaseUrl = server.url(""),
                anilistUrl = server.url("/graphql"),
                kitsuBaseUrl = server.url(""),
            )
            fun request(id: String) = ScrapeRequest(
                tmdbId = id,
                mediaType = "tv",
                season = 1,
                episode = 1,
                title = "Stage Show",
                year = 2020,
                bypassCache = true,
            )

            // Invalid id never hits the network and stays neutral.
            val invalidTracker = ScrapeErrorTracker()
            assertTrue(withContext(invalidTracker) { scraper.getStreams(request("abc")) }.isEmpty())
            assertNull(invalidTracker.lastDetail)

            armMode.set(1)
            val armHttpTracker = ScrapeErrorTracker()
            assertTrue(withContext(armHttpTracker) { scraper.getStreams(request("123")) }.isEmpty())
            assertEquals("arm HTTP 503", armHttpTracker.lastDetail)
            assertEquals(503, armHttpTracker.lastHttpCode)

            armMode.set(2)
            val armJsonTracker = ScrapeErrorTracker()
            assertTrue(withContext(armJsonTracker) { scraper.getStreams(request("123")) }.isEmpty())
            assertEquals("arm malformed JSON", armJsonTracker.lastDetail)

            armMode.set(3)
            val armEmptyTracker = ScrapeErrorTracker()
            assertTrue(withContext(armEmptyTracker) { scraper.getStreams(request("123")) }.isEmpty())
            assertNull(armEmptyTracker.lastDetail)

            armMode.set(0)
            titlesMode.set(1)
            val titlesTracker = ScrapeErrorTracker()
            assertTrue(withContext(titlesTracker) { scraper.getStreams(request("123")) }.isEmpty())
            assertEquals("titles HTTP 503", titlesTracker.lastDetail)
            assertEquals(503, titlesTracker.lastHttpCode)
            titlesMode.set(0)

            searchMode.set(1)
            val searchTracker = ScrapeErrorTracker()
            assertTrue(withContext(searchTracker) { scraper.getStreams(request("123")) }.isEmpty())
            assertEquals("search HTTP 500", searchTracker.lastDetail)
            assertEquals(500, searchTracker.lastHttpCode)
            searchMode.set(0)

            watchMode.set(1)
            val watchTracker = ScrapeErrorTracker()
            assertTrue(withContext(watchTracker) { scraper.getStreams(request("123")) }.isEmpty())
            assertEquals("episode HTTP 404", watchTracker.lastDetail)
            assertEquals(404, watchTracker.lastHttpCode)

            watchMode.set(2)
            val noPlayerTracker = ScrapeErrorTracker()
            assertTrue(withContext(noPlayerTracker) { scraper.getStreams(request("123")) }.isEmpty())
            assertNull(noPlayerTracker.lastDetail)
            assertNull(noPlayerTracker.lastHttpCode)
            assertNull(noPlayerTracker.lastNetworkError)
        }
    }

    @Test
    fun helperParsingMatchesUpstreamSemantics() {
        assertEquals("spyandfamily", anizoneNorm("Spy & Family!"))
        assertEquals("jujutsukaisen", anizoneNorm("JUJUTSU KAISEN"))
        assertEquals("Jujutsu Kaisen", anizoneStripSeason("Jujutsu Kaisen Season 2"))
        assertEquals("Jujutsu Kaisen", anizoneStripSeason("Jujutsu Kaisen 2nd Season"))
        assertEquals("Mushoku Tensei", anizoneStripSeason("Mushoku Tensei Part 2"))
        assertEquals("One Piece", anizoneStripSeason("One Piece Cour 2"))
        assertEquals("Show", anizoneStripSeason("Show"))

        assertEquals("""{"src":"http://x/a.m3u8"}""", anizoneUnescapeJs("""{"src":"http:\/\/x\/a.m3u8"}"""))
        assertEquals("A", anizoneUnescapeJs("\\u0041"))
        assertEquals("A", anizoneUnescapeJs("\\x41"))
        assertEquals("line\nnext\tend", anizoneUnescapeJs("line\\nnext\\tend"))
        assertEquals("it's", anizoneUnescapeJs("it\\'s"))
        assertEquals("\\", anizoneUnescapeJs("\\\\"))

        assertEquals("en", anizoneSubtitleLang("English", "English"))
        assertEquals("en", anizoneSubtitleLang(null, "English"))
        assertEquals("es", anizoneSubtitleLang("", "Spanish"))
        assertEquals("de", anizoneSubtitleLang("German", "Deutsch"))
        assertEquals("ja", anizoneSubtitleLang("ja-JP", "Japanese"))
        assertEquals("und", anizoneSubtitleLang(null, "Subtitle"))
    }

    private fun armEntry(
        media: String,
        season: Int?,
        anilist: Int?,
        mal: Int?,
        kitsu: Int?,
    ): JSONObject {
        val obj = JSONObject().put("media", media)
        if (season != null) obj.put("themoviedb-season", season)
        if (anilist != null) obj.put("anilist", anilist)
        if (mal != null) obj.put("myanimelist", mal)
        if (kitsu != null) obj.put("kitsu", kitsu)
        return obj
    }

    private fun searchHtml(items: JSONArray): String {
        val json = items.toString()
        return "<html><script>window.__data = { items: JSON.parse('${escapeForJsString(json)}') };</script></html>"
    }

    private fun playerHtml(fn: String, player: JSONObject): String {
        val json = player.toString()
        return "<html><script>$fn(JSON.parse('${escapeForJsString(json)}'))</script></html>"
    }

    /** Mimics the site embedding JSON inside a single-quoted JS string with escaped slashes/unicode. */
    private fun escapeForJsString(json: String): String =
        json.replace("\\", "\\\\")
            .replace("/", "\\/")
            .replace("'", "\\'")
            .replace("ñ", "\\u00f1")
}
