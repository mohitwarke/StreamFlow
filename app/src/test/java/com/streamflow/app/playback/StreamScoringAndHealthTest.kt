package com.streamflow.app.playback

import com.streamflow.app.browser.DetectedSubtitleTrack
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamScoringAndHealthTest {

    @Test
    fun detectsMultiAndDualAudioSignalsWithoutFalsePositives() {
        assertTrue(StreamScoring.detectMultiAudio("Movie 1080p Dual Audio"))
        assertTrue(StreamScoring.detectMultiAudio("Show S01E01", "Multi-Audio HLS"))
        assertTrue(StreamScoring.detectMultiAudio("Hindi+English 4K"))
        assertFalse(StreamScoring.detectMultiAudio("Movie.2025.1080p.WEB-DL.x265-GROUP"))
        assertFalse(StreamScoring.detectMultiAudio("Movie 1080p Multi Server"))
        assertFalse(StreamScoring.detectMultiAudio("Movie 1080p Dual"))
        assertFalse(StreamScoring.detectMultiAudio("Movie 1080p Dual Subs"))
        assertFalse(StreamScoring.detectMultiAudio("Movie 2025 Hindi English Subtitles"))
        assertFalse(StreamScoring.detectMultiAudio("https://cdn.example.com/multi/dual/stream.m3u8"))
    }

    @Test
    fun ranksMultiAudioFirstThen4kOver1080pOver720p() {
        val multi720 = StreamScoring.score("720P", StreamFormat.HLS, hasMultiAudio = true)
        val multi4k = StreamScoring.score("4K", StreamFormat.HLS, hasMultiAudio = true)
        val single4k = StreamScoring.score("4K", StreamFormat.HLS, hasMultiAudio = false)
        val single1080 = StreamScoring.score("1080P", StreamFormat.HLS, hasMultiAudio = false)
        val single720 = StreamScoring.score("720P", StreamFormat.HLS, hasMultiAudio = false)
        val single480 = StreamScoring.score("480P", StreamFormat.HLS, hasMultiAudio = false)

        assertTrue(multi4k > multi720)
        assertTrue(multi720 > single4k)
        assertTrue(single4k > single1080)
        assertTrue(single1080 > single720)
        assertTrue(single720 > single480)
    }

    @Test
    fun deprioritizesRecentlyFailedUrlsInSourceResolver() = runTest {
        val deadUrl = "https://dead.example.com/4k.m3u8"
        val healthyUrl = "https://live.example.com/1080p.m3u8"
        SourceHealthProbe.markFailed(deadUrl)
        try {
            assertTrue(SourceHealthProbe.isRecentlyFailed(deadUrl))
            val provider = object : StreamCandidateProvider {
                override val providerId = "test"
                override val displayName = "Test"
                override suspend fun fetchCandidates() = listOf(
                    ResolvedStreamCandidate(
                        id = "dead",
                        sourceId = "test",
                        sourceName = "Dead Server",
                        title = "4K",
                        url = deadUrl,
                        qualityLabel = "4K",
                        priorityScore = 75,
                    ),
                    ResolvedStreamCandidate(
                        id = "live",
                        sourceId = "test",
                        sourceName = "Live Server",
                        title = "1080p Multi-Audio",
                        url = healthyUrl,
                        qualityLabel = "1080P",
                        priorityScore = 160,
                        hasMultiAudio = true,
                    ),
                )
            }
            val finalUpdate = SourceResolver(maxConcurrency = 1).resolve(listOf(provider)).toList().last()
            assertEquals(healthyUrl, finalUpdate.candidates.first().url)
            assertEquals(deadUrl, finalUpdate.candidates.last().url)
        } finally {
            SourceHealthProbe.markHealthy(deadUrl)
        }
    }

    @Test
    fun extractsCapabilityTagsForVideoAudioAndSubtitles() {
        val candidate = ResolvedStreamCandidate(
            id = "cap-1",
            sourceId = "cnc",
            sourceName = "Cloud Server",
            title = "Movie.2025.2160p.DV.HEVC.DDP5.1.Multi-Audio",
            subtitle = "HDR • Hindi + English",
            url = "https://cdn.example.com/stream.m3u8",
            qualityLabel = "4K",
            formatLabel = "HLS",
            hasMultiAudio = true,
            subtitleTracks = listOf(
                DetectedSubtitleTrack(
                    url = "https://cdn.example.com/en.vtt",
                    label = "English",
                    language = "en",
                    mimeType = "text/vtt",
                ),
                DetectedSubtitleTrack(
                    url = "https://cdn.example.com/hi.vtt",
                    label = "Hindi",
                    language = "hi",
                    mimeType = "text/vtt",
                ),
            ),
        )
        val tags = StreamScoring.capabilityTags(candidate)
        assertTrue("Multi-Audio" in tags)
        assertTrue("4K" in tags)
        assertTrue("Dolby Vision" in tags)
        assertTrue("HEVC" in tags)
        assertTrue("5.1" in tags)
        assertTrue("CC (2)" in tags)
        assertTrue("HLS" in tags)
    }

    @Test
    fun capabilityTagsUsesHlsSubtitleCountWhenNoSidecarTracks() {
        val candidate = ResolvedStreamCandidate(
            id = "cap-2",
            sourceId = "netmirror",
            sourceName = "NetMirror",
            title = "Breaking Bad S01E01 1080p Multi-Audio",
            url = "https://cdn.example.com/master.m3u8",
            qualityLabel = "1080p",
            formatLabel = "HLS",
            hasMultiAudio = true,
            subtitleCount = 32,
        )
        val tags = StreamScoring.capabilityTags(candidate)
        assertTrue("CC (32)" in tags)
    }

    @Test
    fun healthProbeSeparatesEntriesByHeadersAndCandidate() {
        val sharedUrl = "https://cdn.example.com/header-isolated.m3u8"
        val headersA = mapOf("Referer" to "https://site-a.example/")
        val headersB = mapOf("Referer" to "https://site-b.example/")
        val candA = ResolvedStreamCandidate(
            id = "h-a",
            sourceId = "s-a",
            sourceName = "Site A",
            title = "Site A 1080p",
            url = sharedUrl,
            refererUrl = "https://site-a.example/",
        )
        val candB = ResolvedStreamCandidate(
            id = "h-b",
            sourceId = "s-b",
            sourceName = "Site B",
            title = "Site B 1080p",
            url = sharedUrl,
            refererUrl = "https://site-b.example/",
        )
        try {
            SourceHealthProbe.markFailed(sharedUrl, headersA)
            assertTrue(SourceHealthProbe.isRecentlyFailed(sharedUrl, headersA))
            assertTrue(SourceHealthProbe.isRecentlyFailed(candA))
            assertTrue(!SourceHealthProbe.isRecentlyFailed(sharedUrl, headersB))
            assertTrue(!SourceHealthProbe.isRecentlyFailed(candB))

            SourceHealthProbe.markHealthy(candA)
            assertTrue(!SourceHealthProbe.isRecentlyFailed(sharedUrl, headersA))
            assertTrue(SourceHealthProbe.isKnownHealthy(candA))
            assertTrue(!SourceHealthProbe.isKnownHealthy(candB))
        } finally {
            SourceHealthProbe.markHealthy(sharedUrl, headersA)
            SourceHealthProbe.markHealthy(sharedUrl, headersB)
        }
    }

    @Test
    fun healthProbeSeparatesOriginAndUserAgentVariants() {
        val sharedUrl = "https://cdn.example.com/origin-isolated.m3u8"
        val headersA = mapOf(
            "Origin" to "https://site-a.example",
            "User-Agent" to "UA-A",
        )
        val headersB = mapOf(
            "Origin" to "https://site-b.example",
            "User-Agent" to "UA-B",
        )
        val candA = ResolvedStreamCandidate(
            id = "o-a",
            sourceId = "s-a",
            sourceName = "Site A",
            title = "Site A 1080p",
            url = sharedUrl,
            originUrl = "https://site-a.example",
            userAgent = "UA-A",
        )
        val candB = ResolvedStreamCandidate(
            id = "o-b",
            sourceId = "s-b",
            sourceName = "Site B",
            title = "Site B 1080p",
            url = sharedUrl,
            originUrl = "https://site-b.example",
            userAgent = "UA-B",
        )
        try {
            SourceHealthProbe.markFailed(sharedUrl, headersA)
            assertTrue(SourceHealthProbe.isRecentlyFailed(sharedUrl, headersA))
            assertTrue(SourceHealthProbe.isRecentlyFailed(candA))
            assertFalse(SourceHealthProbe.isRecentlyFailed(sharedUrl, headersB))
            assertFalse(SourceHealthProbe.isRecentlyFailed(candB))
            assertFalse(SourceHealthProbe.isRecentlyFailed(sharedUrl))

            SourceHealthProbe.markHealthy(candB)
            assertTrue(SourceHealthProbe.isKnownHealthy(candB))
            assertFalse(SourceHealthProbe.isKnownHealthy(candA))
        } finally {
            SourceHealthProbe.markHealthy(sharedUrl, headersA)
            SourceHealthProbe.markHealthy(sharedUrl, headersB)
        }
    }

    @Test
    fun parsesNativeProgressKeysIntoRealStreamContent() {
        val movie = parseNativeProgressKey(
            mediaKey = "streamflow://native/movie-693134",
            title = "Dune: Part Two",
            fallbackStreamUrl = "https://cdn.example/dune.m3u8",
        )
        assertEquals(693134, movie?.tmdbId)
        assertEquals(com.streamflow.app.integrations.core.ContentType.MOVIE, movie?.contentType)
        assertEquals("Dune: Part Two", movie?.title)
        assertEquals("https://cdn.example/dune.m3u8", movie?.streamUrl)

        val episode = parseNativeProgressKey(
            mediaKey = "streamflow://native/series-1396/s2e5",
            title = "Breaking Bad • S2E5",
        )
        assertEquals(1396, episode?.tmdbId)
        assertEquals(com.streamflow.app.integrations.core.ContentType.SERIES, episode?.contentType)
        assertEquals("Breaking Bad", episode?.title)
        assertEquals(2, episode?.seasonNumber)
        assertEquals(5, episode?.episodeNumber)

        val imdb = parseNativeProgressKey(
            mediaKey = "streamflow://native/tt0133093",
            title = "The Matrix",
        )
        assertEquals("tt0133093", imdb?.imdbId)
        assertEquals(com.streamflow.app.integrations.core.ContentType.MOVIE, imdb?.contentType)

        assertEquals(null, parseNativeProgressKey("https://example.com/watch/123", "Web Movie"))
    }
}
