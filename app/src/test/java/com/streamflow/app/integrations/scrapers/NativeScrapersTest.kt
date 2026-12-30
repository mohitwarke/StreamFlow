package com.streamflow.app.integrations.scrapers

import com.streamflow.app.integrations.debrid.DebridConfig
import com.streamflow.app.playback.PlaybackCompatibilityChecker
import com.streamflow.app.playback.SourceResolver
import com.streamflow.app.playback.StreamFormat
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeScrapersTest {

    @Test
    fun registryContainsExpectedPriorityOrder() {
        val providers = NativeScrapers.defaultProviders(ScraperHttp.shared)
        val ids = providers.map { it.id }
        assertEquals(18, ids.size)
        assertEquals(ids.distinct().size, ids.size)
        assertEquals("streamflow-cncverse", ids.first())
        assertEquals("streamflow-hdhub", ids[1])
        assertEquals("streamflow-moviebox", ids[2])
        assertEquals("streamflow-anizone", ids[ids.size - 2])
        assertEquals(TORRENTIO_SCRAPER_ID, ids.last())
    }

    @Test
    fun providerInfosExposeTierAnimeAndAvailabilityMetadata() {
        val scrapers = NativeScrapers()
        val infos = scrapers.providerInfos()
        assertEquals(18, infos.size)

        val cnc = infos.first { it.id == "streamflow-cncverse" }
        assertTrue(cnc.isPriority)
        assertEquals("CNCVerse", cnc.name)

        val hdhub = infos.first { it.id == "streamflow-hdhub" }
        assertTrue(hdhub.isPriority)

        val anime = infos.first { it.id == "streamflow-animesalt" }
        assertTrue(anime.isAnimeOnly)
        assertTrue(anime.isAvailable)

        val torrentio = infos.first { it.id == TORRENTIO_SCRAPER_ID }
        assertTrue(torrentio.isLastResort)
        assertTrue(torrentio.requiresDebrid)
        assertTrue(!torrentio.isAvailable)

        val debridConfigured = scrapers.providerInfos(debridConfigured = true)
            .first { it.id == TORRENTIO_SCRAPER_ID }
        assertTrue(debridConfigured.isAvailable)
    }

    @Test
    fun defaultProviderListExcludesLastResortUnlessExplicitlyEnabled() {
        val fakeLastResort = object : NativeScraper {
            override val id = TORRENTIO_SCRAPER_ID
            override val name = "StreamFlow · Torrentio"
            override val description = "torrents"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> = listOf(
                ScraperResult(title = "torrent", url = "https://cdn.example.com/x.m3u8"),
            )
        }
        val scrapers = NativeScrapers(providers = listOf(fakeLastResort))
        val request = ScrapeRequest("123", "movie", 1, 1)

        assertTrue(scrapers.candidateProviders(request).isEmpty())
        assertTrue(
            scrapers.candidateProviders(
                request,
                enabledIds = setOf(TORRENTIO_SCRAPER_ID),
                debridConfig = DebridConfig.NONE,
            ).isEmpty(),
        )

        val enabled = scrapers.candidateProviders(
            request,
            enabledIds = setOf(TORRENTIO_SCRAPER_ID),
            debridConfig = DebridConfig(apiKeys = mapOf("realdebrid" to "test-key")),
        )
        assertEquals(1, enabled.size)
        assertTrue(enabled.first().isLastResort)
        assertTrue(enabled.first().supportsRetry.not())
    }

    @Test
    fun mapsScraperResultToCandidateWithHeadersAndSubtitles() = runTest {
        val fakeScraper = object : NativeScraper {
            override val id = "test-fake"
            override val name = "StreamFlow · FakeSource"
            override val description = "fake"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> = listOf(
                ScraperResult(
                    name = "FakeSource · Server · 2160p",
                    title = "Fake.Release.2024.2160p.mkv",
                    url = "https://cdn.example.com/movie.mkv",
                    quality = "2160p",
                    size = "4.2 GB",
                    language = "Hindi · Dub",
                    provider = "FakeSource",
                    type = "mkv",
                    headers = mapOf(
                        "Referer" to "https://player.example.com/",
                        "Origin" to "https://player.example.com",
                        "User-Agent" to "TestUA/1.0",
                        "Cookie" to "a=b",
                        "Accept-Encoding" to "gzip",
                        "Host" to "cdn.example.com",
                        "X-Token" to "secret",
                    ),
                    subtitles = listOf(
                        ScraperSubtitle(
                            id = "sub-1",
                            url = "https://cdn.example.com/en.srt?token=1",
                            lang = "en",
                            label = "English",
                        ),
                    ),
                ),
                ScraperResult(
                    title = "Torrent",
                    url = "torrent://abc123",
                    provider = "FakeSource",
                    type = "torrent",
                ),
            )
        }

        val scrapers = NativeScrapers(providers = listOf(fakeScraper))
        val providers = scrapers.candidateProviders(
            ScrapeRequest(tmdbId = "123", mediaType = "movie", season = 1, episode = 1),
        )
        val updates = SourceResolver().resolve(providers).toList()
        val candidates = updates.last().candidates

        assertEquals(1, candidates.size)
        val candidate = candidates.first()
        assertEquals("FakeSource", candidate.sourceName)
        assertEquals("Fake.Release.2024.2160p.mkv", candidate.title)
        assertEquals("4K", candidate.qualityLabel)
        assertEquals("MKV", candidate.formatLabel)
        assertEquals("https://player.example.com/", candidate.refererUrl)
        assertEquals("https://player.example.com", candidate.originUrl)
        assertEquals("TestUA/1.0", candidate.userAgent)
        assertEquals("a=b", candidate.cookieHeader)
        assertEquals(mapOf("X-Token" to "secret"), candidate.extraHeaders)
        assertEquals("Hindi · Dub", candidate.language)
        assertEquals("4.2 GB", candidate.size)
        assertEquals(1, candidate.subtitleTracks.size)
        assertEquals("English", candidate.subtitleTracks[0].label)
        assertEquals("en", candidate.subtitleTracks[0].language)
        assertTrue(candidate.subtitle?.contains("FakeSource") == true)
        assertNotNull(candidate.priorityScore)
        assertTrue(candidate.priorityScore >= 50)
    }

    @Test
    fun mapsMimeHintForExtensionlessDebridLinks() = runTest {
        val fakeScraper = object : NativeScraper {
            override val id = "test-debrid"
            override val name = "StreamFlow · Debrid"
            override val description = "debrid"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> = listOf(
                ScraperResult(
                    title = "Debrid movie",
                    url = "https://cdn.example.com/download?id=83521",
                    quality = "1080p",
                    provider = "Torrentio · RD",
                    type = "torrent",
                    fileName = "Movie.2024.1080p.mkv",
                    mimeType = "video/x-matroska",
                ),
            )
        }
        val providers = NativeScrapers(providers = listOf(fakeScraper))
            .candidateProviders(ScrapeRequest("123", "movie", 1, 1))
        val candidate = providers.single().fetchCandidates().single()

        assertEquals(StreamFormat.MKV, PlaybackCompatibilityChecker.classifyFormat(candidate.url, candidate.mimeType))
        assertEquals("MKV", candidate.formatLabel)
        assertEquals("video/x-matroska", candidate.mimeType)
        assertNotNull(candidate)
    }

    @Test
    fun retryAwareProviderRecoversOnTransientFailure() = runTest {
        var attempts = 0
        val flaky = object : NativeScraper {
            override val id = "test-flaky"
            override val name = "StreamFlow · Flaky"
            override val description = "flaky"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                attempts++
                if (attempts == 1) throw java.io.IOException("temporary reset")
                return listOf(
                    ScraperResult(
                        title = "Recovered 1080p",
                        url = "https://cdn.example.com/recovered.m3u8",
                        quality = "1080p",
                        type = "hls",
                    ),
                )
            }
        }
        val providers = NativeScrapers(providers = listOf(flaky))
            .candidateProviders(ScrapeRequest("123", "movie", 1, 1))
        val updates = SourceResolver().resolve(providers).toList()
        assertEquals(2, attempts)
        assertEquals(1, updates.last().candidates.size)
        assertEquals("https://cdn.example.com/recovered.m3u8", updates.last().candidates.first().url)
    }

    @Test
    fun isolatesFailingScraperAndKeepsHealthyOne() = runTest {
        val failing = object : NativeScraper {
            override val id = "test-fail"
            override val name = "StreamFlow · Failing"
            override val description = "fail"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
                throw IllegalStateException("boom")
        }
        val healthy = object : NativeScraper {
            override val id = "test-ok"
            override val name = "StreamFlow · Healthy"
            override val description = "ok"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> = listOf(
                ScraperResult(
                    title = "Healthy 1080p",
                    url = "https://cdn.example.com/healthy.m3u8",
                    quality = "1080p",
                    provider = "Healthy",
                    type = "hls",
                ),
            )
        }
        val scrapers = NativeScrapers(providers = listOf(failing, healthy))
        val updates = SourceResolver().resolve(
            scrapers.candidateProviders(ScrapeRequest("42", "movie", 1, 1)),
        ).toList()
        val final = updates.last()
        assertEquals(2, final.completedSources)
        assertEquals(1, final.candidates.size)
        assertEquals("https://cdn.example.com/healthy.m3u8", final.candidates.first().url)
    }

    @Test
    fun scrapeErrorTrackerPropagatesHttpAndNetworkOutcomes() = runTest {
        val http503Scraper = object : NativeScraper {
            override val id = "test-http-503"
            override val name = "StreamFlow · 503"
            override val description = "503"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                kotlin.coroutines.coroutineContext[ScrapeErrorTracker]?.lastTransientHttpCode = 503
                return emptyList()
            }
        }
        val netErrScraper = object : NativeScraper {
            override val id = "test-net-err"
            override val name = "StreamFlow · NetErr"
            override val description = "net"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                kotlin.coroutines.coroutineContext[ScrapeErrorTracker]?.lastNetworkError = "SocketTimeoutException"
                return emptyList()
            }
        }
        val providers = NativeScrapers(providers = listOf(http503Scraper, netErrScraper))
            .candidateProviders(ScrapeRequest("42", "movie", 1, 1))
        val httpOutcome = providers[0].fetchOutcome()
        val netOutcome = providers[1].fetchOutcome()
        assertTrue(httpOutcome is com.streamflow.app.playback.ProviderOutcome.HttpError)
        assertEquals(503, (httpOutcome as com.streamflow.app.playback.ProviderOutcome.HttpError).statusCode)
        assertTrue(netOutcome is com.streamflow.app.playback.ProviderOutcome.NetworkError)
    }
}
