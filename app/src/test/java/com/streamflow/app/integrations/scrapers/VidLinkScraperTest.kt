package com.streamflow.app.integrations.scrapers

import com.streamflow.app.testutil.TestHttpServer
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

class VidLinkScraperTest {

    private val master1080 = """
        #EXTM3U
        #EXT-X-INDEPENDENT-SEGMENTS
        #EXT-X-STREAM-INF:BANDWIDTH=4564110,RESOLUTION=1920x1080
        high.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=1200000,RESOLUTION=640x360
        low.m3u8
    """.trimIndent()

    @Test
    fun resolvesMovieQualitiesAndCaptionsWithMediaHeaders() = runBlocking {
        TestHttpServer().use { server ->
            val encTarget = AtomicReference<String>()
            val encHeaders = AtomicReference<Map<String, String>>()
            val apiTarget = AtomicReference<String>()
            val apiHeaders = AtomicReference<Map<String, String>>()
            val encCalls = AtomicInteger()

            server.route("/api/enc-vidlink") { exchange ->
                encCalls.incrementAndGet()
                encTarget.set(exchange.rawTarget)
                encHeaders.set(exchange.headers)
                exchange.respond(200, JSONObject().put("status", 200).put("result", "tok-movie").toString())
            }
            server.route("/api/b/movie/tok-movie") { exchange ->
                apiTarget.set(exchange.rawTarget)
                apiHeaders.set(exchange.headers)
                val qualities = JSONObject()
                    .put(
                        "720p",
                        JSONObject()
                            .put("url", server.url("/media/720.mp4"))
                            .put("type", "mp4"),
                    )
                    .put(
                        "1080",
                        JSONObject()
                            .put("url", server.url("/media/1080.mp4?token=1"))
                            .put("type", "mp4")
                            .put(
                                "headers",
                                JSONObject()
                                    .put("User-Agent", "Mozilla/5.0 Tengine CDN")
                                    .put("Referer", "https://cdn.example/ref"),
                            ),
                    )
                    .put("dead", JSONObject().put("url", ""))
                val captions = JSONArray()
                    .put(JSONObject().put("url", server.url("/subs/en.vtt")).put("language", "English"))
                    .put(JSONObject().put("url", server.url("/subs/es.vtt")).put("label", "Spanish"))
                    .put(JSONObject().put("url", server.url("/subs/en.vtt")).put("language", "English"))
                    .put(JSONObject().put("url", "not-a-url").put("language", "French"))
                val stream = JSONObject()
                    .put("qualities", qualities)
                    .put("captions", captions)
                    .put(
                        "headers",
                        JSONObject()
                            .put("Referer", "https://cdn.example/stream")
                            .put("Origin", "https://cdn.example"),
                    )
                exchange.respond(200, JSONObject().put("stream", stream).toString())
            }

            server.start()

            val scraper = VidLinkScraper(
                ScraperHttp(),
                baseUrl = server.baseUrl,
                encBaseUrl = server.baseUrl,
            )
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "872585",
                    mediaType = "movie",
                    season = 1,
                    episode = 1,
                    title = "Oppenheimer",
                    year = 2023,
                ),
            )

            assertEquals(1, encCalls.get())
            assertEquals("/api/enc-vidlink?text=872585", encTarget.get())
            val helperHeaders = encHeaders.get()
            assertNotNull(helperHeaders)
            assertEquals("https://vidlink.pro/", helperHeaders["referer"])
            assertEquals("https://vidlink.pro", helperHeaders["origin"])
            assertTrue(helperHeaders["user-agent"].orEmpty().contains("Mozilla"))
            assertEquals("/api/b/movie/tok-movie", apiTarget.get())
            val headers = apiHeaders.get()
            assertNotNull(headers)
            assertEquals("https://vidlink.pro/", headers["referer"])
            assertEquals("https://vidlink.pro", headers["origin"])
            assertTrue(headers["user-agent"].orEmpty().contains("Mozilla"))

            assertEquals(2, results.size)
            assertEquals(listOf("VidLink · 1080p", "VidLink · 720p"), results.map { it.name })
            val hd = results.first()
            assertEquals("Oppenheimer", hd.title)
            assertEquals(server.url("/media/1080.mp4?token=1"), hd.url)
            assertEquals("1080p", hd.quality)
            assertEquals("mp4", hd.type)
            assertEquals("video/mp4", hd.mimeType)
            assertEquals("VidLink", hd.provider)
            assertEquals("okhttp/4.12.0", hd.headers?.get("User-Agent"))
            assertEquals("https://cdn.example/ref", hd.headers?.get("Referer"))
            assertEquals("https://cdn.example", hd.headers?.get("Origin"))
            assertEquals(listOf("English", "Spanish"), hd.subtitles.map { it.label })
            assertEquals(listOf("en", "es"), hd.subtitles.map { it.lang })
            assertEquals(
                listOf(server.url("/subs/en.vtt"), server.url("/subs/es.vtt")),
                hd.subtitles.map { it.url },
            )
            assertTrue(hd.subtitles.all { it.isStreamProvided })
            assertTrue(hd.subtitles.all { it.headers?.get("User-Agent") == "okhttp/4.12.0" })

            val sd = results[1]
            assertEquals("VidLink · 720p", sd.name)
            assertEquals("720p", sd.quality)
            assertEquals("mp4", sd.type)
            assertEquals(2, sd.subtitles.size)
            assertNull(sd.language)
        }
    }

    @Test
    fun usesTvPathAndFallsBackToHlsPlaylistWhenNoQualitiesExist() = runBlocking {
        TestHttpServer().use { server ->
            val apiTarget = AtomicReference<String>()
            val masterHeaders = AtomicReference<Map<String, String>>()

            server.route("/api/enc-vidlink") { exchange ->
                exchange.respond(200, JSONObject().put("status", 200).put("result", "tok-tv").toString())
            }
            server.route("/api/b/tv/tok-tv/1/2") { exchange ->
                apiTarget.set(exchange.rawTarget)
                val stream = JSONObject()
                    .put("playlist", server.url("/hls/master.m3u8"))
                    .put("qualities", JSONObject())
                exchange.respond(200, JSONObject().put("stream", stream).toString())
            }
            server.route("/hls/master.m3u8") { exchange ->
                masterHeaders.set(exchange.headers)
                exchange.respond(200, master1080, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = VidLinkScraper(
                ScraperHttp(),
                baseUrl = server.baseUrl,
                encBaseUrl = server.baseUrl,
            )
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "1396",
                    mediaType = "tv",
                    season = 1,
                    episode = 2,
                    title = "Breaking Bad",
                ),
            )

            assertEquals("/api/b/tv/tok-tv/1/2", apiTarget.get())
            assertEquals(1, results.size)
            val result = results.first()
            assertEquals("Breaking Bad S01E02", result.title)
            assertEquals("VidLink · 1080p", result.name)
            assertEquals(server.url("/hls/master.m3u8"), result.url)
            assertEquals("1080p", result.quality)
            assertEquals("hls", result.type)
            assertEquals("application/vnd.apple.mpegurl", result.mimeType)
            assertEquals("okhttp/4.12.0", result.headers?.get("User-Agent"))
            val seenMasterHeaders = masterHeaders.get()
            assertNotNull(seenMasterHeaders)
            assertEquals("okhttp/4.12.0", seenMasterHeaders["user-agent"])
        }
    }

    @Test
    fun mergesPlaylistQualitiesEvenWhenDirectQualitiesOnlyExpose360p() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/api/enc-vidlink") { exchange ->
                exchange.respond(200, JSONObject().put("status", 200).put("result", "tok-merge").toString())
            }
            server.route("/api/b/movie/tok-merge") { exchange ->
                val stream = JSONObject()
                    .put(
                        "qualities",
                        JSONObject().put(
                            "360p",
                            JSONObject()
                                .put("url", server.url("/media/360.mp4"))
                                .put("type", "mp4"),
                        ),
                    )
                    .put("playlist", server.url("/hls/merge.m3u8"))
                exchange.respond(200, JSONObject().put("stream", stream).toString())
            }
            server.route("/hls/merge.m3u8") { exchange ->
                exchange.respond(200, master1080, "application/vnd.apple.mpegurl")
            }

            server.start()

            val scraper = VidLinkScraper(
                ScraperHttp(),
                baseUrl = server.baseUrl,
                encBaseUrl = server.baseUrl,
            )
            val results = scraper.getStreams(
                ScrapeRequest("550", "movie", 1, 1, title = "Fight Club"),
            )

            assertEquals(2, results.size)
            assertEquals(listOf("1080p", "360p"), results.map { it.quality })
            val hls = results.first()
            assertEquals(server.url("/hls/merge.m3u8"), hls.url)
            assertEquals("hls", hls.type)
            assertEquals("1080p", hls.quality)
            assertEquals("okhttp/4.12.0", hls.headers?.get("User-Agent"))
            assertEquals(server.url("/media/360.mp4"), results.last().url)
        }
    }

    @Test
    fun retriesEncHelperOnceInsideTheBudget() = runBlocking {
        TestHttpServer().use { server ->
            val encCalls = AtomicInteger()
            server.route("/api/enc-vidlink") { exchange ->
                if (encCalls.incrementAndGet() == 1) {
                    exchange.respond(500, "flaky helper", "text/plain")
                } else {
                    exchange.respond(200, JSONObject().put("status", 200).put("result", "tok-retry").toString())
                }
            }
            server.route("/api/b/movie/tok-retry") { exchange ->
                val stream = JSONObject().put(
                    "qualities",
                    JSONObject().put(
                        "360p",
                        JSONObject()
                            .put("url", server.url("/media/360.mp4"))
                            .put("type", "mp4"),
                    ),
                )
                exchange.respond(200, JSONObject().put("stream", stream).toString())
            }

            server.start()

            val scraper = VidLinkScraper(
                ScraperHttp(),
                baseUrl = server.baseUrl,
                encBaseUrl = server.baseUrl,
            )
            val results = scraper.getStreams(
                ScrapeRequest("550", "movie", 1, 1, title = "Fight Club"),
            )

            assertEquals(2, encCalls.get())
            assertEquals(1, results.size)
            assertEquals("360p", results.first().quality)
            assertEquals("VidLink · 360p", results.first().name)
        }
    }

    @Test
    fun returnsEmptyOnHelperFailureApiFailureMalformedJsonAndInvalidId() = runBlocking {
        TestHttpServer().use { server ->
            val encCalls = AtomicInteger()
            val encAlwaysFails = AtomicInteger()
            server.route("/api/enc-vidlink") { exchange ->
                val target = exchange.rawTarget
                when {
                    target.contains("text=111") -> {
                        encAlwaysFails.incrementAndGet()
                        exchange.respond(503, "down", "text/plain")
                    }
                    target.contains("text=222") -> {
                        encCalls.incrementAndGet()
                        exchange.respond(200, JSONObject().put("status", 200).put("result", "tok-bad-api").toString())
                    }
                    target.contains("text=444") -> {
                        encCalls.incrementAndGet()
                        exchange.respond(200, "<html>helper not json</html>", "text/html")
                    }
                    else -> {
                        encCalls.incrementAndGet()
                        exchange.respond(200, JSONObject().put("status", 200).put("result", "tok-malformed").toString())
                    }
                }
            }
            server.route("/api/b/movie/tok-bad-api") { exchange ->
                exchange.respond(404, "not found", "text/plain")
            }
            server.route("/api/b/movie/tok-malformed") { exchange ->
                exchange.respond(200, "<html>not json</html>", "text/html")
            }

            server.start()

            val scraper = VidLinkScraper(
                ScraperHttp(),
                baseUrl = server.baseUrl,
                encBaseUrl = server.baseUrl,
            )

            val helperTracker = ScrapeErrorTracker()
            assertTrue(
                withContext(helperTracker) {
                    scraper.getStreams(ScrapeRequest("111", "movie", 1, 1))
                }.isEmpty(),
            )
            assertEquals(2, encAlwaysFails.get())
            assertEquals("helper HTTP 503", helperTracker.lastDetail)
            assertEquals(503, helperTracker.lastHttpCode)

            val apiTracker = ScrapeErrorTracker()
            assertTrue(
                withContext(apiTracker) {
                    scraper.getStreams(ScrapeRequest("222", "movie", 1, 1))
                }.isEmpty(),
            )
            assertEquals(1, encCalls.get())
            assertEquals("api HTTP 404", apiTracker.lastDetail)
            assertEquals(404, apiTracker.lastHttpCode)

            val apiMalformedTracker = ScrapeErrorTracker()
            assertTrue(
                withContext(apiMalformedTracker) {
                    scraper.getStreams(ScrapeRequest("333", "movie", 1, 1))
                }.isEmpty(),
            )
            assertEquals(2, encCalls.get())
            assertEquals("api malformed JSON", apiMalformedTracker.lastDetail)

            val helperMalformedTracker = ScrapeErrorTracker()
            assertTrue(
                withContext(helperMalformedTracker) {
                    scraper.getStreams(ScrapeRequest("444", "movie", 1, 1))
                }.isEmpty(),
            )
            assertEquals(4, encCalls.get())
            assertEquals("helper malformed JSON", helperMalformedTracker.lastDetail)

            val beforeInvalid = encCalls.get()
            assertTrue(scraper.getStreams(ScrapeRequest("abc", "movie", 1, 1)).isEmpty())
            assertEquals(beforeInvalid, encCalls.get())
        }
    }

    @Test
    fun mapsQualityKeysAndPlaybackHeaders() {
        assertEquals("4K", vidlinkQualityLabel("4k"))
        assertEquals("1440p", vidlinkQualityLabel("1440"))
        assertEquals("1080p", vidlinkQualityLabel("1080"))
        assertEquals("1080p", vidlinkQualityLabel("FullHD 1080p"))
        assertEquals("720p", vidlinkQualityLabel("720p"))
        assertEquals("480p", vidlinkQualityLabel("480"))
        assertEquals("360p", vidlinkQualityLabel("360p"))
        assertEquals("Auto", vidlinkQualityLabel("unknown"))

        val stream = JSONObject().put(
            "headers",
            JSONObject()
                .put("user-agent", "Mozilla/5.0 Chrome")
                .put("Referer", "https://stream.example/")
                .put("X-Token", "abc"),
        )
        val quality = JSONObject().put(
            "headers",
            JSONObject()
                .put("User-Agent", "CustomPlayer/1.0")
                .put("Origin", "https://stream.example"),
        )
        val headers = vidlinkPlaybackHeaders(quality, stream)
        assertEquals("CustomPlayer/1.0", headers["User-Agent"])
        assertEquals("https://stream.example/", headers["Referer"])
        assertEquals("https://stream.example", headers["Origin"])
        assertEquals("abc", headers["X-Token"])

        assertEquals("en", ScraperLanguage.subtitleLanguageCode("English"))
        assertEquals("es", ScraperLanguage.subtitleLanguageCode("Spanish (- Espanol)"))
        assertEquals("pt", ScraperLanguage.subtitleLanguageCode("pt-BR"))
        assertNull(ScraperLanguage.subtitleLanguageCode("Subtitle"))
    }
}
