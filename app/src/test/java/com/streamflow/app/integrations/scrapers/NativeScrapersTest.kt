package com.streamflow.app.integrations.scrapers

import com.streamflow.app.integrations.debrid.DebridConfig
import com.streamflow.app.playback.PlaybackCompatibilityChecker
import com.streamflow.app.playback.ProviderHealthTracker
import com.streamflow.app.playback.ProviderOutcome
import com.streamflow.app.playback.ProviderOutcomeKind
import com.streamflow.app.playback.SourceResolver
import com.streamflow.app.playback.StreamFormat
import com.streamflow.app.testutil.TestHttpServer
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeScrapersTest {

    @Test
    fun registryContainsExpectedPriorityOrder() {
        val providers = NativeScrapers.defaultProviders(ScraperHttp.shared)
        val ids = providers.map { it.id }
        assertEquals(25, ids.size)
        assertEquals(ids.distinct().size, ids.size)
        assertEquals("streamflow-cncverse", ids.first())
        assertEquals("streamflow-hdhub", ids[1])
        assertEquals("streamflow-vidrock", ids[2])
        assertEquals("streamflow-vidy", ids[3])
        assertEquals("streamflow-moviebox", ids[4])
        assertEquals("streamflow-hdhub4u", ids[5])
        assertTrue("streamflow-netmirror" !in ids)
        assertEquals("streamflow-vidlink", ids[ids.size - 8])
        assertEquals("streamflow-kickassanime", ids[ids.size - 7])
        assertEquals("streamflow-megaplay", ids[ids.size - 6])
        assertEquals("streamflow-anizone", ids[ids.size - 4])
        assertEquals("streamflow-anikage", ids[ids.size - 3])
        assertEquals("streamflow-archiveorg", ids[ids.size - 2])
        assertEquals(TORRENTIO_SCRAPER_ID, ids.last())
    }

    @Test
    fun providerInfosExposeTierAnimeAndAvailabilityMetadata() {
        val scrapers = NativeScrapers()
        val infos = scrapers.providerInfos()
        assertEquals(25, infos.size)

        val cnc = infos.first { it.id == "streamflow-cncverse" }
        assertTrue(cnc.isPriority)
        assertEquals("CNCVerse", cnc.name)

        val hdhub = infos.first { it.id == "streamflow-hdhub" }
        assertTrue(hdhub.isPriority)

        val vidrock = infos.first { it.id == "streamflow-vidrock" }
        assertEquals("VidRock", vidrock.name)
        assertTrue(vidrock.isAvailable)
        assertTrue(!vidrock.isAnimeOnly)

        val vidy = infos.first { it.id == "streamflow-vidy" }
        assertEquals("Vidy", vidy.name)
        assertTrue(vidy.isAvailable)
        assertTrue(!vidy.isAnimeOnly)

        assertTrue(infos.none { it.id == "streamflow-netmirror" })

        val anime = infos.first { it.id == "streamflow-animesalt" }
        assertTrue(anime.isAnimeOnly)
        assertTrue(anime.isAvailable)

        val kickass = infos.first { it.id == "streamflow-kickassanime" }
        assertEquals("KickAssAnime", kickass.name)
        assertTrue(kickass.isAnimeOnly)
        assertTrue(kickass.isAvailable)

        val megaplay = infos.first { it.id == "streamflow-megaplay" }
        assertEquals("MegaPlay", megaplay.name)
        assertTrue(megaplay.isAnimeOnly)
        assertTrue(megaplay.isAvailable)

        val vidlink = infos.first { it.id == "streamflow-vidlink" }
        assertEquals("VidLink", vidlink.name)
        assertTrue(vidlink.isAvailable)
        assertTrue(!vidlink.isAnimeOnly)

        val anikage = infos.first { it.id == "streamflow-anikage" }
        assertEquals("AniKage", anikage.name)
        assertTrue(anikage.isAnimeOnly)
        assertTrue(anikage.isAvailable)

        val archive = infos.first { it.id == "streamflow-archiveorg" }
        assertEquals("Internet Archive", archive.name)
        assertTrue(archive.isAvailable)
        assertTrue(!archive.isAnimeOnly)
        assertTrue(!archive.isLastResort)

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

    @Test
    fun perRequestSocketTimeoutIsClassifiedAsTimeoutOutcome() = runTest {
        TestHttpServer().use { server ->
            server.start()
            server.route("/slow") { Thread.sleep(700) }
            val http = ScraperHttp()
            val slowScraper = object : NativeScraper {
                override val id = "test-socket-timeout"
                override val name = "StreamFlow - Timeout"
                override val description = "timeout"
                override val budgetMs = 2_000L
                override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                    assertNull(http.fetch(server.url("/slow"), timeoutMs = 120))
                    return emptyList()
                }
            }
            val providers = NativeScrapers(providers = listOf(slowScraper))
                .candidateProviders(ScrapeRequest("42", "movie", 1, 1))
            val outcome = providers[0].fetchOutcome()
            assertTrue("Expected Timeout but was $outcome", outcome is ProviderOutcome.Timeout)
        }
    }

    @Test
    fun stageFailureMarksMapToDetailedPlaybackOutcomes() = runTest {
        val timeoutScraper = object : NativeScraper {
            override val id = "test-detail-timeout"
            override val name = "StreamFlow · Timeout"
            override val description = "timeout"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                markScrapeFailure("helper timed out", timeout = true)
                return emptyList()
            }
        }
        val httpDetailScraper = object : NativeScraper {
            override val id = "test-detail-http"
            override val name = "StreamFlow · HTTP detail"
            override val description = "http"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                markScrapeFailure("helper HTTP 429", httpCode = 429)
                return emptyList()
            }
        }
        val detailScraper = object : NativeScraper {
            override val id = "test-detail-network"
            override val name = "StreamFlow · Detail"
            override val description = "detail"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                markScrapeFailure("helper malformed JSON")
                return emptyList()
            }
        }
        val providers = NativeScrapers(providers = listOf(timeoutScraper, httpDetailScraper, detailScraper))
            .candidateProviders(ScrapeRequest("42", "movie", 1, 1))

        assertEquals(ProviderOutcome.Timeout, providers[0].fetchOutcome())
        val httpOutcome = providers[1].fetchOutcome()
        assertTrue(httpOutcome is ProviderOutcome.HttpError)
        assertEquals(429, (httpOutcome as ProviderOutcome.HttpError).statusCode)
        assertEquals("helper HTTP 429", httpOutcome.message)
        val detailOutcome = providers[2].fetchOutcome()
        assertTrue(detailOutcome is ProviderOutcome.NetworkError)
        assertEquals("helper malformed JSON", (detailOutcome as ProviderOutcome.NetworkError).message)
    }

    @Test
    fun probeRunnerUsesFixedAnimeTargetsAndNeverMutatesBreakerState() = runTest {
        val requests = ConcurrentHashMap<String, ScrapeRequest>()
        val successScraper = object : NativeScraper {
            override val id = "streamflow-animesalt"
            override val name = "StreamFlow · Fake Anime"
            override val description = "probe success"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                requests[id] = req
                return listOf(
                    ScraperResult(
                        title = "Jujutsu Kaisen S01E01",
                        url = "https://cdn.example.com/probe.m3u8",
                        quality = "1080p",
                        provider = "Fake Anime",
                        type = "hls",
                    ),
                )
            }
        }
        val timeoutScraper = object : NativeScraper {
            override val id = "test-probe-timeout"
            override val name = "StreamFlow · Probe Timeout"
            override val description = "probe timeout"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                requests[id] = req
                markScrapeFailure("upstream timed out", timeout = true)
                return emptyList()
            }
        }

        val tracker = ProviderHealthTracker(
            failureThreshold = 2,
            cooldownMs = 60_000L,
            clock = { 1_000L },
        )
        tracker.recordFailure("streamflow-animesalt", nowMs = 1_000L)
        tracker.recordFailure("test-probe-timeout", nowMs = 1_000L)
        tracker.recordFailure("test-probe-timeout", nowMs = 1_000L)
        assertTrue(tracker.isOpen("test-probe-timeout"))

        val runner = ScraperProbeRunner(
            nativeScrapers = NativeScrapers(providers = listOf(successScraper, timeoutScraper)),
            healthTracker = tracker,
        )
        val results = runner.probeAll(debridConfig = DebridConfig.NONE, concurrency = 2)
        assertEquals(2, results.size)

        val success = results.first { it.providerId == "streamflow-animesalt" }
        assertEquals(ProviderOutcomeKind.SUCCESS, success.outcomeKind)
        assertEquals(1, success.linkCount)
        assertEquals("Jujutsu Kaisen S01E01 (2020)", success.targetLabel)
        assertEquals(ProviderOutcomeKind.SUCCESS, tracker.diagnosticsSnapshot("streamflow-animesalt")?.lastOutcome)

        val timeout = results.first { it.providerId == "test-probe-timeout" }
        assertEquals(ProviderOutcomeKind.TIMEOUT, timeout.outcomeKind)
        assertEquals("upstream timed out", timeout.detail)
        assertEquals(0, timeout.linkCount)
        val timeoutDiag = tracker.diagnosticsSnapshot("test-probe-timeout")
        assertEquals(ProviderOutcomeKind.TIMEOUT, timeoutDiag?.lastOutcome)
        assertEquals("upstream timed out", timeoutDiag?.lastDetail)

        val animeRequest = requests.getValue("streamflow-animesalt")
        assertEquals("95479", animeRequest.tmdbId)
        assertEquals("tv", animeRequest.mediaType)
        assertEquals(1, animeRequest.season)
        assertEquals(1, animeRequest.episode)
        assertEquals("Jujutsu Kaisen", animeRequest.title)
        assertEquals(2020, animeRequest.year)
        assertTrue(animeRequest.bypassCache)
        val timeoutRequest = requests.getValue("test-probe-timeout")
        assertEquals("693134", timeoutRequest.tmdbId)
        assertEquals("movie", timeoutRequest.mediaType)
        assertTrue(timeoutRequest.bypassCache)
        assertNull(tracker.diagnosticsSnapshot("test-probe-timeout")?.lastDetail?.takeIf { it.isBlank() })

        // Probe diagnostics never reset or advance playback circuit-breaker state.
        assertEquals(1, tracker.consecutiveFailures("streamflow-animesalt"))
        assertEquals(2, tracker.consecutiveFailures("test-probe-timeout"))
        assertTrue(tracker.isOpen("test-probe-timeout"))
    }

    @Test
    fun probeRunnerSkipsTorrentioWithoutDebridAndUsesArchiveTarget() = runTest {
        val torrentio = object : NativeScraper {
            override val id = TORRENTIO_SCRAPER_ID
            override val name = "StreamFlow · Torrentio"
            override val description = "torrents"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
                error("Torrentio probe should skip without debrid")
        }
        val archiveRequest = java.util.concurrent.atomic.AtomicReference<ScrapeRequest>()
        val archive = object : NativeScraper {
            override val id = "streamflow-archiveorg"
            override val name = "StreamFlow · Internet Archive"
            override val description = "archive"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                archiveRequest.set(req)
                return listOf(
                    ScraperResult(
                        title = "5 Fingers",
                        name = "Internet Archive · 1080p",
                        url = "https://archive.org/download/five-fingers/5-fingers.mp4",
                        quality = "1080p",
                        provider = "Internet Archive",
                        type = "mp4",
                        mimeType = "video/mp4",
                    ),
                )
            }
        }
        val tracker = ProviderHealthTracker()
        val runner = ScraperProbeRunner(
            nativeScrapers = NativeScrapers(providers = listOf(torrentio, archive)),
            healthTracker = tracker,
        )

        val results = runner.probeAll(debridConfig = DebridConfig.NONE)
        val torrentioResult = results.first { it.providerId == TORRENTIO_SCRAPER_ID }
        assertEquals(ProviderOutcomeKind.SKIPPED, torrentioResult.outcomeKind)
        assertEquals("Debrid not configured", torrentioResult.detail)
        assertEquals("Dune: Part Two (2024)", torrentioResult.targetLabel)
        assertEquals(0, tracker.consecutiveFailures(TORRENTIO_SCRAPER_ID))

        val archiveResult = results.first { it.providerId == "streamflow-archiveorg" }
        assertEquals(ProviderOutcomeKind.SUCCESS, archiveResult.outcomeKind)
        assertEquals("5 Fingers (1952)", archiveResult.targetLabel)
        assertEquals("59087", archiveRequest.get()?.tmdbId)
        assertEquals("5 Fingers", archiveRequest.get()?.title)
        assertEquals(1952, archiveRequest.get()?.year)
        assertTrue(archiveRequest.get()?.bypassCache == true)
        assertEquals("5 Fingers (1952)", ScraperProbeTargets.ARCHIVE.label)
        assertEquals("95479", ScraperProbeTargets.ANIME.request.tmdbId)
        assertEquals("693134", ScraperProbeTargets.DEFAULT.request.tmdbId)
    }
}
