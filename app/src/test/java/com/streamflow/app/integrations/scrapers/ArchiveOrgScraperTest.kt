package com.streamflow.app.integrations.scrapers

import com.streamflow.app.testutil.TestHttpServer
import java.net.URLDecoder
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveOrgScraperTest {

    @Test
    fun searchesFeatureFilmsSkipsRestrictedItemsAndRanksDirectMediaWithSubtitles() = withoutTmdbKey {
        TestHttpServer().use { server ->
            val searchTarget = AtomicReference<String>()
            val metadataIds = Collections.synchronizedList(ArrayList<String>())
            val searchCalls = AtomicInteger()

            server.route("/advancedsearch.php") { exchange ->
                searchCalls.incrementAndGet()
                searchTarget.set(exchange.rawTarget)
                val docs = JSONArray()
                    .put(
                        JSONObject()
                            .put("identifier", "restricted-film")
                            .put("title", "5 Fingers")
                            .put("year", 1952)
                            .put("downloads", 900),
                    )
                    .put(
                        JSONObject()
                            .put("identifier", "five-fingers-1952")
                            .put("title", "Five Fingers")
                            .put("year", 1952)
                            .put("downloads", 500),
                    )
                exchange.respond(200, JSONObject().put("response", JSONObject().put("docs", docs)).toString())
            }
            server.route("/metadata/restricted-film") { exchange ->
                metadataIds += "restricted-film"
                val files = JSONArray().put(
                    JSONObject()
                        .put("name", "restricted-1080p.mp4")
                        .put("width", 1920)
                        .put("height", 1080)
                        .put("size", "1000000")
                        .put("source", "original"),
                )
                val body = JSONObject()
                    .put(
                        "metadata",
                        JSONObject()
                            .put("title", "5 Fingers")
                            .put("collection", JSONArray().put("feature_films").put("inlibrary")),
                    )
                    .put("files", files)
                exchange.respond(200, body.toString())
            }
            server.route("/metadata/five-fingers-1952") { exchange ->
                metadataIds += "five-fingers-1952"
                val files = JSONArray()
                    .put(
                        JSONObject()
                            .put("name", "5-fingers-1080p.mp4")
                            .put("width", 1920)
                            .put("height", 1080)
                            .put("size", "2147483648")
                            .put("source", "original"),
                    )
                    .put(
                        JSONObject()
                            .put("name", "5-fingers-1080p.webm")
                            .put("width", 1920)
                            .put("height", 1080)
                            .put("size", "900000000")
                            .put("source", "derivative"),
                    )
                    .put(
                        JSONObject()
                            .put("name", "5-fingers-720p.mp4")
                            .put("width", 1280)
                            .put("height", 720)
                            .put("size", "700000000")
                            .put("source", "derivative"),
                    )
                    .put(
                        JSONObject()
                            .put("name", "5-fingers-1080p.en.vtt")
                            .put("size", "1200"),
                    )
                    .put(
                        JSONObject()
                            .put("name", "5-fingers-1080p.es.srt")
                            .put("size", "1300"),
                    )
                    .put(
                        JSONObject()
                            .put("name", "5-fingers-1080p.private.vtt")
                            .put("private", true),
                    )
                    .put(
                        JSONObject()
                            .put("name", "5-fingers-1080p.thumbnail.jpg")
                            .put("private", false),
                    )
                val body = JSONObject()
                    .put(
                        "metadata",
                        JSONObject()
                            .put("title", "Five Fingers")
                            .put("year", "1952")
                            .put("collection", JSONArray().put("feature_films")),
                    )
                    .put("files", files)
                exchange.respond(200, body.toString())
            }
            server.start()

            val scraper = ArchiveOrgScraper(ScraperHttp(), baseUrl = server.baseUrl)
            val results = scraper.getStreams(
                ScrapeRequest(
                    tmdbId = "59087",
                    mediaType = "movie",
                    season = 1,
                    episode = 1,
                    title = "5 Fingers",
                    year = 1952,
                ),
            )

            assertEquals(1, searchCalls.get())
            val decodedTarget = URLDecoder.decode(searchTarget.get(), "UTF-8")
            assertTrue(decodedTarget.contains("advancedsearch.php?"))
            assertTrue(decodedTarget.contains("q=title:(\"5 Fingers\") AND mediatype:movies AND collection:feature_films"))
            assertTrue(decodedTarget.contains("rows=12"))
            assertTrue(decodedTarget.contains("sort[]=downloads desc"))
            assertTrue(decodedTarget.contains("output=json"))
            assertTrue(decodedTarget.contains("fl[]=identifier"))
            assertEquals(listOf("restricted-film", "five-fingers-1952"), metadataIds)

            assertEquals(3, results.size)
            val best = results.first()
            assertEquals("5 Fingers", best.title)
            assertEquals(server.url("/download/five-fingers-1952/5-fingers-1080p.mp4"), best.url)
            assertEquals("1080p", best.quality)
            assertEquals("mp4", best.type)
            assertEquals("video/mp4", best.mimeType)
            assertEquals("Internet Archive", best.provider)
            assertTrue(best.name.orEmpty().contains("Original"))
            assertEquals(emptyMap<String, String>(), best.headers)
            assertEquals(listOf("English", "Spanish"), best.subtitles.map { it.label })
            assertEquals(listOf("en", "es"), best.subtitles.map { it.lang })
            assertEquals(
                listOf(
                    server.url("/download/five-fingers-1952/5-fingers-1080p.en.vtt"),
                    server.url("/download/five-fingers-1952/5-fingers-1080p.es.srt"),
                ),
                best.subtitles.map { it.url },
            )
            assertTrue(best.subtitles.all { it.isStreamProvided })
            assertTrue(best.subtitles.all { it.addonName == "Internet Archive" })

            assertEquals(
                listOf("1080p", "1080p", "720p"),
                results.map { it.quality },
            )
            assertEquals("webm", results[1].type)
            assertEquals("video/webm", results[1].mimeType)
            assertEquals(server.url("/download/five-fingers-1952/5-fingers-1080p.webm"), results[1].url)
            assertEquals("mp4", results[2].type)
            assertEquals(server.url("/download/five-fingers-1952/5-fingers-720p.mp4"), results[2].url)
        }
    }

    @Test
    fun cachesLookupsUnlessBypassCacheIsRequested() = withoutTmdbKey {
        TestHttpServer().use { server ->
            val searchCalls = AtomicInteger()
            val metadataCalls = AtomicInteger()
            server.route("/advancedsearch.php") { exchange ->
                searchCalls.incrementAndGet()
                val docs = JSONArray().put(
                    JSONObject()
                        .put("identifier", "five-fingers-1952")
                        .put("title", "5 Fingers")
                        .put("year", 1952)
                        .put("downloads", 500),
                )
                exchange.respond(200, JSONObject().put("response", JSONObject().put("docs", docs)).toString())
            }
            server.route("/metadata/five-fingers-1952") { exchange ->
                metadataCalls.incrementAndGet()
                val files = JSONArray().put(
                    JSONObject()
                        .put("name", "5-fingers-1080p.mp4")
                        .put("width", 1920)
                        .put("height", 1080)
                        .put("size", "1000000")
                        .put("source", "original"),
                )
                val body = JSONObject()
                    .put("metadata", JSONObject().put("title", "5 Fingers"))
                    .put("files", files)
                exchange.respond(200, body.toString())
            }
            server.start()

            val scraper = ArchiveOrgScraper(ScraperHttp(), baseUrl = server.baseUrl)
            val request = ScrapeRequest(
                tmdbId = "59087",
                mediaType = "movie",
                season = 1,
                episode = 1,
                title = "5 Fingers",
                year = 1952,
            )

            assertEquals(1, scraper.getStreams(request).size)
            assertEquals(1, scraper.getStreams(request).size)
            assertEquals(1, searchCalls.get())
            assertEquals(1, metadataCalls.get())

            assertEquals(1, scraper.getStreams(request.copy(bypassCache = true)).size)
            assertEquals(2, searchCalls.get())
            assertEquals(2, metadataCalls.get())
        }
    }

    @Test
    fun returnsEmptyAndMarksStageDetailsOnSearchAndMetadataFailures() = withoutTmdbKey {
        TestHttpServer().use { server ->
            val searchCalls = AtomicInteger()
            val metadataCalls = AtomicInteger()
            server.route("/advancedsearch.php") { exchange ->
                when (searchCalls.incrementAndGet()) {
                    1 -> exchange.respond(500, "busy", "text/plain")
                    else -> {
                        val docs = JSONArray().put(
                            JSONObject()
                                .put("identifier", "bad-meta")
                                .put("title", "5 Fingers")
                                .put("year", 1952)
                                .put("downloads", 1),
                        )
                        exchange.respond(200, JSONObject().put("response", JSONObject().put("docs", docs)).toString())
                    }
                }
            }
            server.route("/metadata/bad-meta") { exchange ->
                metadataCalls.incrementAndGet()
                exchange.respond(404, "missing", "text/plain")
            }
            server.start()

            val scraper = ArchiveOrgScraper(ScraperHttp(), baseUrl = server.baseUrl)
            val request = ScrapeRequest(
                tmdbId = "59087",
                mediaType = "movie",
                season = 1,
                episode = 1,
                title = "5 Fingers",
                year = 1952,
                bypassCache = true,
            )

            val httpTracker = ScrapeErrorTracker()
            val httpResults = withContext(httpTracker) { scraper.getStreams(request) }
            assertTrue(httpResults.isEmpty())
            assertEquals("search HTTP 500", httpTracker.lastDetail)
            assertEquals(500, httpTracker.lastHttpCode)

            server.route("/advancedsearch.php") { exchange ->
                searchCalls.incrementAndGet()
                exchange.respond(200, "not json", "text/plain")
            }
            val malformedTracker = ScrapeErrorTracker()
            val malformedResults = withContext(malformedTracker) { scraper.getStreams(request) }
            assertTrue(malformedResults.isEmpty())
            assertEquals("search malformed JSON", malformedTracker.lastDetail)

            server.route("/advancedsearch.php") { exchange ->
                searchCalls.incrementAndGet()
                val docs = JSONArray().put(
                    JSONObject()
                        .put("identifier", "bad-meta")
                        .put("title", "5 Fingers")
                        .put("year", 1952)
                        .put("downloads", 1),
                )
                exchange.respond(200, JSONObject().put("response", JSONObject().put("docs", docs)).toString())
            }
            val metadataTracker = ScrapeErrorTracker()
            val metadataResults = withContext(metadataTracker) { scraper.getStreams(request) }
            assertTrue(metadataResults.isEmpty())
            assertEquals(1, metadataCalls.get())
            assertEquals("metadata HTTP 404", metadataTracker.lastDetail)
            assertEquals(404, metadataTracker.lastHttpCode)
        }
    }

    @Test
    fun scoresTitlesHandlesNumberWordsAndBuildsEncodedDownloadUrls() {
        assertEquals(1.0, archiveTitleScore(listOf("5 Fingers"), listOf("Five Fingers")), 0.0)
        assertTrue(archiveTitleScore(listOf("5 Fingers"), listOf("five-fingers-1952")) >= 0.5)
        assertTrue(
            archiveCandidateScore(
                ArchiveSearchItem("five-fingers-1952", "Five Fingers", 1952, 100L),
                listOf("5 Fingers"),
                1952,
                ScrapeRequest("59087", "movie", 1, 1),
            ) >= 0.5,
        )
        assertEquals(0.0, archiveTitleScore(listOf("5 Fingers"), listOf("Unrelated Feature")), 0.0)
        assertEquals(
            "https://archive.org/download/five%20fingers/clip%201080p/film%20one.mp4",
            archiveDownloadUrl(
                "https://archive.org/download/",
                "five fingers",
                "clip 1080p/film one.mp4",
            ),
        )
        assertEquals("4K", archiveQualityLabel(3840, 2160, "film.mp4"))
        assertEquals("1080p", archiveQualityLabel(1920, 1080, "clip.mp4"))
        assertEquals("720p", archiveQualityLabel(0, 0, "5-fingers-720p.mp4"))
        assertEquals("Auto", archiveQualityLabel(0, 0, "clip.mp4"))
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
