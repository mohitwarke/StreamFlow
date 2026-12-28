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
}
