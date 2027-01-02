package com.streamflow.app.integrations.scrapers

import com.streamflow.app.testutil.TestHttpServer
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AniKageScraperTest {

    private val master1080 = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=5200000,RESOLUTION=1920x1080,VIDEO-RANGE=SDR
        1080.m3u8
    """.trimIndent()

    private val master720 = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=2600000,RESOLUTION=1280x720
        720.m3u8
    """.trimIndent()

    private val master720Japanese = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="Japanese",DEFAULT=YES,LANGUAGE="ja",URI="ja.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=2600000,RESOLUTION=1280x720,AUDIO="audio"
        720.m3u8
    """.trimIndent()

    private val master4kMultiAudio = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="Japanese",LANGUAGE="ja",URI="ja.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio",NAME="English",LANGUAGE="en",URI="en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=18000000,RESOLUTION=3840x2160,AUDIO="audio"
        2160.m3u8
    """.trimIndent()

    @Test
    fun resolvesSeasonTwoSubAndDubSourcesWithSubtitlesAndHeaders() = withoutTmdbKey {
        TestHttpServer().use { server ->
            val browseTarget = AtomicReference<String>()
            val browseHeaders = AtomicReference<Map<String, String>>()
            val sourceTargets = Collections.synchronizedList(ArrayList<String>())
            val masterHeaders = AtomicReference<Map<String, String>>()

            server.route("/api/media/anime/browse") { exchange ->
                browseTarget.set(exchange.rawTarget)
                browseHeaders.set(exchange.headers)
                val data = JSONArray()
                    .put(
                        JSONObject()
                            .put("slug", "s1")
                            .put("year", 2020)
                            .put("format", "TV")
                            .put(
                                "title",
                                JSONObject()
                                    .put("english", "JUJUTSU KAISEN")
                                    .put("romaji", "Jujutsu Kaisen")
                                    .put("native", "呪術廻戦"),
                            ),
                    )
                    .put(
                        JSONObject()
                            .put("slug", "s2")
                            .put("year", 2023)
                            .put("format", "TV")
                            .put(
                                "title",
                                JSONObject()
                                    .put("english", "JUJUTSU KAISEN Season 2")
                                    .put("romaji", "Jujutsu Kaisen 2nd Season")
                                    .put("native", "呪術廻戦 第2期"),
                            ),
                    )
                    .put(
                        JSONObject()
                            .put("slug", "s0")
                            .put("year", 2021)
                            .put("format", "MOVIE")
                            .put("title", JSONObject().put("english", "JUJUTSU KAISEN 0")),
                    )
                exchange.respond(200, JSONObject().put("data", data).toString())
            }
            server.route("/api/media/anime/s2/episodes") { exchange ->
                val episodes = JSONArray()
                    .put(JSONObject().put("number", 1).put("seasonNumber", 2).put("episodeInSeason", 1))
                    .put(JSONObject().put("number", 2).put("seasonNumber", 2).put("episodeInSeason", 2))
                exchange.respond(200, episodes.toString())
            }
            server.route("/api/media/anime/s2/episodes/1/servers") { exchange ->
                val servers = JSONArray()
                    .put(
                        JSONObject()
                            .put("id", "koto")
                            .put("label", "Koto")
                            .put("subTypes", JSONArray().put("sub").put("dub"))
                            .put("embed", false),
                    )
                    .put(
                        JSONObject()
                            .put("id", "rai")
                            .put("subTypes", JSONArray().put("sub"))
                            .put("embed", false),
                    )
                    .put(
                        JSONObject()
                            .put("id", "pam")
                            .put("subTypes", JSONArray().put("sub"))
                            .put("embed", true),
                    )
                exchange.respond(200, JSONObject().put("servers", servers).toString())
            }
            server.route("/api/media/anime/s2/episodes/1/sources") { exchange ->
                sourceTargets += exchange.rawTarget
                val target = exchange.rawTarget
                val response = when {
                    target.contains("provider=koto") && target.contains("type=dub") -> JSONObject()
                        .put(
                            "sources",
                            JSONArray().put(JSONObject().put("url", "tok-koto-dub").put("isM3U8", true)),
                        )
                        .put(
                            "subtitles",
                            JSONArray().put(JSONObject().put("file", "en.vtt").put("label", "English")),
                        )
                    target.contains("provider=koto") -> JSONObject()
                        .put(
                            "sources",
                            JSONArray().put(JSONObject().put("url", "tok-koto-sub").put("isM3U8", true)),
                        )
                        .put(
                            "subtitles",
                            JSONArray()
                                .put(JSONObject().put("file", "ar.vtt").put("label", "Arabic"))
                                .put(JSONObject().put("file", "en.vtt").put("label", "English"))
                                .put(
                                    JSONObject()
                                        .put("url", server.url("/streams/es.vtt"))
                                        .put("label", "Spanish"),
                                )
                                .put(JSONObject().put("file", "en.vtt").put("label", "English"))
                                .put(JSONObject().put("url", "ftp://bad/sub.vtt").put("label", "Bad")),
                        )
                    target.contains("provider=rai") -> JSONObject()
                        .put(
                            "sources",
                            JSONArray()
                                .put(JSONObject().put("url", "tok-rai-dead").put("isM3U8", true))
                                .put(JSONObject().put("url", "tok-rai-good").put("isM3U8", true)),
                        )
                        .put(
                            "subtitles",
                            JSONArray().put(JSONObject().put("file", "fr.vtt").put("label", "French")),
                        )
                    else -> JSONObject()
                }
                exchange.respond(200, response.toString())
            }
            server.route("/m3u8/tok-koto-sub") { exchange ->
                masterHeaders.set(exchange.headers)
                exchange.respond(200, master1080, "application/vnd.apple.mpegurl")
            }
            server.route("/m3u8/tok-koto-dub") { exchange ->
                exchange.respond(200, master720, "application/vnd.apple.mpegurl")
            }
            server.route("/m3u8/tok-rai-dead") { exchange ->
                exchange.respond(403, "forbidden origin", "text/plain")
            }
            server.route("/m3u8/tok-rai-good") { exchange ->
                exchange.respond(200, master720Japanese, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = AniKageScraper(
                ScraperHttp(),
                baseUrl = server.baseUrl,
                proxyBaseUrl = server.url(""),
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

            assertTrue(browseTarget.get().contains("q=Jujutsu%20Kaisen%20Season%202"))
            assertTrue(browseTarget.get().contains("limit=15"))
            val seenBrowseHeaders = browseHeaders.get()
            assertNotNull(seenBrowseHeaders)
            assertEquals("${server.baseUrl}/browse", seenBrowseHeaders["referer"])
            assertEquals(server.baseUrl, seenBrowseHeaders["origin"])

            assertEquals(3, results.size)
            assertTrue(results.none { it.url.contains("tok-rai-dead") })
            assertTrue(results.none { it.url.contains("tok-pam") })
            assertEquals(3, sourceTargets.size)
            assertTrue(sourceTargets.any { it.contains("provider=koto") && !it.contains("type=") })
            assertTrue(sourceTargets.any { it.contains("provider=koto") && it.contains("type=dub") })
            assertTrue(sourceTargets.any { it.contains("provider=rai") && !it.contains("type=") })
            assertTrue(sourceTargets.none { it.contains("provider=pam") })

            val sub = results.first { it.url.endsWith("/m3u8/tok-koto-sub") }
            assertEquals("JUJUTSU KAISEN Season 2 S02E01", sub.title)
            assertEquals("AniKage · Koto · Sub · 1080p", sub.name)
            assertEquals("AniKage", sub.provider)
            assertEquals("hls", sub.type)
            assertEquals("application/vnd.apple.mpegurl", sub.mimeType)
            assertEquals("1080p", sub.quality)
            assertEquals("Japanese", sub.language)
            assertEquals("https://anikage.cc/", sub.headers?.get("Referer"))
            assertEquals("https://anikage.cc", sub.headers?.get("Origin"))
            assertEquals(listOf("Arabic", "English", "Spanish"), sub.subtitles.map { it.label })
            assertEquals(listOf("ar", "en", "es"), sub.subtitles.map { it.lang })
            assertEquals(
                listOf(
                    server.url("/stream/ar.vtt"),
                    server.url("/stream/en.vtt"),
                    server.url("/streams/es.vtt"),
                ),
                sub.subtitles.map { it.url },
            )
            assertTrue(sub.subtitles.all { it.addonName == "AniKage" })
            assertTrue(sub.subtitles.all { it.isStreamProvided })
            val seenMasterHeaders = masterHeaders.get()
            assertNotNull(seenMasterHeaders)
            assertEquals("https://anikage.cc/", seenMasterHeaders["referer"])
            assertEquals("https://anikage.cc", seenMasterHeaders["origin"])
            assertTrue(seenMasterHeaders["user-agent"].orEmpty().contains("Mozilla"))

            val dub = results.first { it.url.endsWith("/m3u8/tok-koto-dub") }
            assertEquals("AniKage · Koto · Dub · 720p", dub.name)
            assertEquals("720p", dub.quality)
            assertEquals("English", dub.language)
            assertEquals(listOf("English"), dub.subtitles.map { it.label })

            val rai = results.first { it.url.endsWith("/m3u8/tok-rai-good") }
            assertEquals("AniKage · Rai · Sub · 720p", rai.name)
            assertEquals("720p", rai.quality)
            assertEquals("Japanese", rai.language)
            assertEquals(listOf("French"), rai.subtitles.map { it.label })
            assertEquals(listOf("fr"), rai.subtitles.map { it.lang })
            assertEquals(server.url("/stream/fr.vtt"), rai.subtitles.single().url)
        }
    }

    @Test
    fun resolvesAnimeMovieWithoutEpisodeTagAndJoinsMasterAudioLanguages() = withoutTmdbKey {
        TestHttpServer().use { server ->
            server.route("/api/media/anime/browse") { exchange ->
                val data = JSONArray()
                    .put(
                        JSONObject()
                            .put("slug", "your-name")
                            .put("year", 2016)
                            .put("format", "MOVIE")
                            .put(
                                "title",
                                JSONObject()
                                    .put("english", "Your Name.")
                                    .put("romaji", "Kimi no Na wa.")
                                    .put("native", "君の名は。"),
                            ),
                    )
                exchange.respond(200, JSONObject().put("data", data).toString())
            }
            server.route("/api/media/anime/your-name/episodes") { exchange ->
                exchange.respond(
                    200,
                    JSONArray().put(JSONObject().put("number", 1).put("seasonNumber", 1).put("episodeInSeason", 1))
                        .toString(),
                )
            }
            server.route("/api/media/anime/your-name/episodes/1/servers") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put(
                            "servers",
                            JSONArray().put(
                                JSONObject()
                                    .put("id", "koto")
                                    .put("label", "Koto")
                                    .put("subTypes", JSONArray().put("sub"))
                                    .put("embed", false),
                            ),
                        )
                        .toString(),
                )
            }
            server.route("/api/media/anime/your-name/episodes/1/sources") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put(
                            "sources",
                            JSONArray().put(JSONObject().put("url", "tok-movie").put("isM3U8", true)),
                        )
                        .put(
                            "subtitles",
                            JSONArray().put(JSONObject().put("file", "en.vtt").put("label", "English")),
                        )
                        .toString(),
                )
            }
            server.route("/m3u8/tok-movie") { exchange ->
                exchange.respond(200, master4kMultiAudio, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = AniKageScraper(
                ScraperHttp(),
                baseUrl = server.baseUrl,
                proxyBaseUrl = server.url(""),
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
            val movie = results.single()
            assertEquals("Your Name.", movie.title)
            assertEquals("AniKage · Koto · Sub · 4K", movie.name)
            assertEquals("4K", movie.quality)
            assertEquals("Japanese, English", movie.language)
            assertEquals(server.url("/m3u8/tok-movie"), movie.url)
            assertEquals(listOf("English"), movie.subtitles.map { it.label })
            assertEquals(listOf("en"), movie.subtitles.map { it.lang })
            assertEquals(server.url("/stream/en.vtt"), movie.subtitles.single().url)
        }
    }

    @Test
    fun mapsFlatSeasonTwoEpisodeNumberingWhenSlugIsSeasonSpecific() = withoutTmdbKey {
        TestHttpServer().use { server ->
            server.route("/api/media/anime/browse") { exchange ->
                val candidate = JSONObject()
                    .put("slug", "flat-s2")
                    .put("year", 2023)
                    .put("format", "TV")
                    .put("title", JSONObject().put("english", "Jujutsu Kaisen Season 2"))
                exchange.respond(200, JSONObject().put("data", JSONArray().put(candidate)).toString())
            }
            server.route("/api/media/anime/flat-s2/episodes") { exchange ->
                val episodes = JSONArray()
                    .put(JSONObject().put("number", 1).put("seasonNumber", 1).put("episodeInSeason", 1))
                    .put(JSONObject().put("number", 2).put("seasonNumber", 1).put("episodeInSeason", 2))
                exchange.respond(200, episodes.toString())
            }
            server.route("/api/media/anime/flat-s2/episodes/2/servers") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put(
                            "servers",
                            JSONArray().put(
                                JSONObject().put("id", "koto").put("subTypes", JSONArray().put("sub")),
                            ),
                        )
                        .toString(),
                )
            }
            server.route("/api/media/anime/flat-s2/episodes/2/sources") { exchange ->
                exchange.respond(
                    200,
                    JSONObject()
                        .put(
                            "sources",
                            JSONArray().put(JSONObject().put("url", "tok-flat").put("isM3U8", true)),
                        )
                        .toString(),
                )
            }
            server.route("/m3u8/tok-flat") { exchange ->
                exchange.respond(200, master1080, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = AniKageScraper(
                ScraperHttp(),
                baseUrl = server.baseUrl,
                proxyBaseUrl = server.url(""),
            )
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "95479",
                    mediaType = "tv",
                    season = 2,
                    episode = 2,
                    title = "Jujutsu Kaisen",
                    year = 2023,
                ),
            )

            assertEquals(1, results.size)
            assertEquals("Jujutsu Kaisen Season 2 S02E02", results.single().title)
            assertEquals(server.url("/m3u8/tok-flat"), results.single().url)
        }
    }

    @Test
    fun returnsEmptyOnInvalidIdApiFailureMismatchAndMalformedJson() = withoutTmdbKey {
        TestHttpServer().use { server ->
            val browseCalls = AtomicInteger()
            server.route("/api/media/anime/browse") { exchange ->
                browseCalls.incrementAndGet()
                when {
                    exchange.rawTarget.contains("q=Broken") -> exchange.respond(503, "down", "text/plain")
                    exchange.rawTarget.contains("q=Unrelated") -> exchange.respond(
                        200,
                        JSONObject()
                            .put(
                                "data",
                                JSONArray().put(
                                    JSONObject()
                                        .put("slug", "other")
                                        .put("year", 2020)
                                        .put("format", "TV")
                                        .put("title", JSONObject().put("english", "Something Else")),
                                ),
                            )
                            .toString(),
                    )
                    else -> exchange.respond(200, "<html>not json</html>", "text/html")
                }
            }

            server.start()

            val scraper = AniKageScraper(
                ScraperHttp(),
                baseUrl = server.baseUrl,
                proxyBaseUrl = server.url(""),
            )

            assertTrue(scraper.getStreams(ScrapeRequest("abc", "tv", 1, 1, title = "Broken")).isEmpty())
            assertEquals(0, browseCalls.get())

            assertTrue(scraper.getStreams(ScrapeRequest("123", "tv", 1, 1, title = "Broken")).isEmpty())
            assertEquals(1, browseCalls.get())

            assertTrue(scraper.getStreams(ScrapeRequest("123", "tv", 1, 1, title = "Unrelated")).isEmpty())
            assertEquals(2, browseCalls.get())

            assertTrue(scraper.getStreams(ScrapeRequest("123", "tv", 1, 1, title = "Garbage")).isEmpty())
            assertEquals(3, browseCalls.get())
        }
    }

    @Test
    fun cachesSuccessfulLookupStagesUnlessBypassCacheIsRequested() = withoutTmdbKey {
        TestHttpServer().use { server ->
            val browseCalls = AtomicInteger()
            val episodesCalls = AtomicInteger()
            val serversCalls = AtomicInteger()
            val sourcesCalls = AtomicInteger()
            val proxyCalls = AtomicInteger()

            server.route("/api/media/anime/browse") { exchange ->
                browseCalls.incrementAndGet()
                val data = JSONArray().put(
                    JSONObject()
                        .put("slug", "cache-show")
                        .put("year", 2020)
                        .put("format", "TV")
                        .put("title", JSONObject().put("english", "Cache Show")),
                )
                exchange.respond(200, JSONObject().put("data", data).toString())
            }
            server.route("/api/media/anime/cache-show/episodes") { exchange ->
                episodesCalls.incrementAndGet()
                val episodes = JSONArray().put(
                    JSONObject().put("number", 1).put("seasonNumber", 1).put("episodeInSeason", 1),
                )
                exchange.respond(200, episodes.toString())
            }
            server.route("/api/media/anime/cache-show/episodes/1/servers") { exchange ->
                serversCalls.incrementAndGet()
                val servers = JSONArray().put(
                    JSONObject()
                        .put("id", "koto")
                        .put("label", "Koto")
                        .put("subTypes", JSONArray().put("sub"))
                        .put("embed", false),
                )
                exchange.respond(200, JSONObject().put("servers", servers).toString())
            }
            server.route("/api/media/anime/cache-show/episodes/1/sources") { exchange ->
                sourcesCalls.incrementAndGet()
                val body = JSONObject().put(
                    "sources",
                    JSONArray().put(JSONObject().put("url", "tok-cache").put("isM3U8", true)),
                )
                exchange.respond(200, body.toString())
            }
            server.route("/m3u8/tok-cache") { exchange ->
                proxyCalls.incrementAndGet()
                exchange.respond(200, master1080, "application/vnd.apple.mpegurl")
            }
            server.start()

            val scraper = AniKageScraper(
                ScraperHttp(),
                baseUrl = server.baseUrl,
                proxyBaseUrl = server.url(""),
            )
            val request = ScrapeRequest("123", "tv", 1, 1, title = "Cache Show", year = 2020)

            assertEquals(1, scraper.getStreams(request).size)
            assertEquals(1, scraper.getStreams(request).size)
            assertEquals(1, browseCalls.get())
            assertEquals(1, episodesCalls.get())
            assertEquals(1, serversCalls.get())
            assertEquals(1, sourcesCalls.get())
            assertEquals(2, proxyCalls.get())

            assertEquals(1, scraper.getStreams(request.copy(bypassCache = true)).size)
            assertEquals(2, browseCalls.get())
            assertEquals(2, episodesCalls.get())
            assertEquals(2, serversCalls.get())
            assertEquals(2, sourcesCalls.get())
            assertEquals(3, proxyCalls.get())
        }
    }

    @Test
    fun surfacesStageFailureDetailsAndKeepsLegitimateNoMatchNeutral() = withoutTmdbKey {
        TestHttpServer().use { server ->
            val searchFails = AtomicInteger(0)
            val sourcesMode = AtomicInteger(0) // 0 = token, 1 = HTTP 403, 2 = empty list
            val proxyForbidden = AtomicInteger(1)

            server.route("/api/media/anime/browse") { exchange ->
                if (searchFails.get() == 1) {
                    exchange.respond(503, "busy", "text/plain")
                    return@route
                }
                val data = JSONArray().put(
                    JSONObject()
                        .put("slug", "stage-show")
                        .put("year", 2020)
                        .put("format", "TV")
                        .put("title", JSONObject().put("english", "Stage Show")),
                )
                exchange.respond(200, JSONObject().put("data", data).toString())
            }
            server.route("/api/media/anime/stage-show/episodes") { exchange ->
                val episodes = JSONArray().put(
                    JSONObject().put("number", 1).put("seasonNumber", 1).put("episodeInSeason", 1),
                )
                exchange.respond(200, episodes.toString())
            }
            server.route("/api/media/anime/stage-show/episodes/1/servers") { exchange ->
                val servers = JSONArray().put(
                    JSONObject()
                        .put("id", "koto")
                        .put("label", "Koto")
                        .put("subTypes", JSONArray().put("sub"))
                        .put("embed", false),
                )
                exchange.respond(200, JSONObject().put("servers", servers).toString())
            }
            server.route("/api/media/anime/stage-show/episodes/1/sources") { exchange ->
                when (sourcesMode.get()) {
                    1 -> exchange.respond(403, "forbidden", "text/plain")
                    2 -> exchange.respond(200, JSONObject().put("sources", JSONArray()).toString())
                    else -> exchange.respond(
                        200,
                        JSONObject()
                            .put(
                                "sources",
                                JSONArray().put(JSONObject().put("url", "tok-stage").put("isM3U8", true)),
                            )
                            .toString(),
                    )
                }
            }
            server.route("/m3u8/tok-stage") { exchange ->
                if (proxyForbidden.get() == 1) {
                    exchange.respond(403, "forbidden", "text/plain")
                } else {
                    exchange.respond(200, master1080, "application/vnd.apple.mpegurl")
                }
            }
            server.start()

            val scraper = AniKageScraper(
                ScraperHttp(),
                baseUrl = server.baseUrl,
                proxyBaseUrl = server.url(""),
            )
            val request = ScrapeRequest("123", "tv", 1, 1, title = "Stage Show", year = 2020, bypassCache = true)

            searchFails.set(1)
            val searchTracker = ScrapeErrorTracker()
            assertTrue(withContext(searchTracker) { scraper.getStreams(request) }.isEmpty())
            assertEquals("search HTTP 503", searchTracker.lastDetail)
            assertEquals(503, searchTracker.lastHttpCode)

            searchFails.set(0)
            sourcesMode.set(1)
            val sourcesTracker = ScrapeErrorTracker()
            assertTrue(withContext(sourcesTracker) { scraper.getStreams(request) }.isEmpty())
            assertEquals("sources HTTP 403", sourcesTracker.lastDetail)
            assertEquals(403, sourcesTracker.lastHttpCode)

            sourcesMode.set(0)
            val proxyTracker = ScrapeErrorTracker()
            assertTrue(withContext(proxyTracker) { scraper.getStreams(request) }.isEmpty())
            assertEquals("proxy HTTP 403", proxyTracker.lastDetail)
            assertEquals(403, proxyTracker.lastHttpCode)

            sourcesMode.set(2)
            val emptyTracker = ScrapeErrorTracker()
            assertTrue(withContext(emptyTracker) { scraper.getStreams(request) }.isEmpty())
            assertNull(emptyTracker.lastDetail)
            assertNull(emptyTracker.lastHttpCode)
            assertNull(emptyTracker.lastNetworkError)
        }
    }

    @Test
    fun mapsProxyUrlsAndNormalizesTitleSeasons() {
        assertEquals(
            "https://og.bakayaro.live/m3u8/token-1",
            aniKageProxyStreamUrl("token-1", "https://og.bakayaro.live/"),
        )
        assertEquals(
            "https://cdn.example/direct.m3u8",
            aniKageProxyStreamUrl("https://cdn.example/direct.m3u8", "https://og.bakayaro.live"),
        )
        assertEquals(
            "https://og.bakayaro.live/stream/en.vtt",
            aniKageProxySubtitleUrl("en.vtt", "https://og.bakayaro.live/"),
        )
        assertEquals(
            "https://subs.example/en.vtt",
            aniKageProxySubtitleUrl("https://subs.example/en.vtt", "https://og.bakayaro.live"),
        )
        assertEquals("", aniKageProxySubtitleUrl("ftp://bad/sub.vtt", "https://og.bakayaro.live"))
        assertEquals("", aniKageProxyStreamUrl("   ", "https://og.bakayaro.live"))

        assertEquals(
            1.0,
            aniKageTitleScore(
                listOf("Jujutsu Kaisen", "Jujutsu Kaisen Season 2", "Jujutsu Kaisen 2nd Season"),
                listOf("JUJUTSU KAISEN Season 2"),
            ),
            0.0001,
        )
        assertEquals(
            0.0,
            aniKageTitleScore(listOf("Jujutsu Kaisen"), listOf("Something Else")),
            0.0001,
        )
        assertNull(ScraperLanguage.subtitleLanguageCode("Subtitle"))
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
