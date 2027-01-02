package com.streamflow.app.ui.discover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayButtonUiTest {

    private fun pending(
        compact: Boolean = false,
        candidateCount: Int = 0,
        completedSources: Int = 3,
        totalSources: Int = 21,
        qualityLabel: String? = null,
        waitCapReached: Boolean = false,
        isSeriesLike: Boolean = false,
        season: Int = 1,
        episode: Int = 2,
    ) = buildPlayButtonContent(
        isSeriesLike = isSeriesLike,
        season = season,
        episode = episode,
        isPendingPlay = true,
        isPreparingPlayback = false,
        waitCapReached = waitCapReached,
        candidateCount = candidateCount,
        completedSources = completedSources,
        totalSources = totalSources,
        qualityLabel = qualityLabel,
        hasMultiAudio = false,
        compact = compact,
    )

    @Test
    fun tvPendingKeepsQualityAndShowsProgressAndSkip() {
        val content = pending(
            candidateCount = 2,
            completedSources = 4,
            totalSources = 21,
            qualityLabel = "1080p",
        )

        assertEquals("Play", content.label)
        assertEquals("1080p", content.qualityBadge)
        assertEquals("Checking 4/21 · Skip", content.status)
        assertTrue(content.showSpinner)
    }

    @Test
    fun pendingWithoutQualityYetOmitsBadgeInsteadOfGuessing() {
        val content = pending(candidateCount = 0, qualityLabel = "   ")

        assertEquals("Play", content.label)
        assertNull(content.qualityBadge)
        assertEquals("Checking 3/21 · Skip", content.status)
        assertTrue(content.showSpinner)
    }

    @Test
    fun compactPendingKeepsQualityAndDropsSecondaryTextToProtectRowWidth() {
        val content = pending(
            compact = true,
            isSeriesLike = true,
            season = 2,
            episode = 5,
            candidateCount = 1,
            completedSources = 7,
            totalSources = 23,
            qualityLabel = "4K",
        )

        assertEquals("Play S2E5", content.label)
        assertEquals("4K", content.qualityBadge)
        assertNull(content.status)
        assertTrue(content.showSpinner)
    }

    @Test
    fun compactPendingWithoutQualityUsesProgressThenFindingFallback() {
        val withProgress = pending(
            compact = true,
            candidateCount = 1,
            completedSources = 7,
            totalSources = 23,
            qualityLabel = null,
        )
        val noSources = pending(
            compact = true,
            totalSources = 0,
            completedSources = 0,
            qualityLabel = null,
        )

        assertEquals("Skip 7/23", withProgress.status)
        assertNull(withProgress.qualityBadge)
        assertEquals("Finding… · Skip", noSources.status)
    }

    @Test
    fun waitCapWithoutCandidatesOffersEmbedSkipOnBothLayouts() {
        assertEquals(
            "Skip to Embed",
            pending(waitCapReached = true, candidateCount = 0).status,
        )
        assertEquals(
            "Skip",
            pending(compact = true, waitCapReached = true, candidateCount = 0).status,
        )
    }

    @Test
    fun verifyingKeepsQualityOnBothLayouts() {
        val tv = buildPlayButtonContent(
            isSeriesLike = true,
            season = 1,
            episode = 1,
            isPendingPlay = false,
            isPreparingPlayback = true,
            waitCapReached = false,
            candidateCount = 3,
            completedSources = 21,
            totalSources = 21,
            qualityLabel = "1080p",
            hasMultiAudio = true,
            compact = false,
        )
        val phone = buildPlayButtonContent(
            isSeriesLike = true,
            season = 1,
            episode = 1,
            isPendingPlay = false,
            isPreparingPlayback = true,
            waitCapReached = false,
            candidateCount = 3,
            completedSources = 21,
            totalSources = 21,
            qualityLabel = "1080p",
            hasMultiAudio = true,
            compact = true,
        )

        assertEquals(PlayButtonContent("Play S1E1", "1080p", "Verifying Stream…", showSpinner = true), tv)
        assertEquals(PlayButtonContent("Play S1E1", "1080p", null, showSpinner = true), phone)
    }

    @Test
    fun readyTvShowsQualityAndMultiAudioWithoutSpinner() {
        val content = buildPlayButtonContent(
            isSeriesLike = true,
            season = 1,
            episode = 4,
            isPendingPlay = false,
            isPreparingPlayback = false,
            waitCapReached = false,
            candidateCount = 2,
            completedSources = 21,
            totalSources = 21,
            qualityLabel = "4K",
            hasMultiAudio = true,
            compact = false,
        )

        assertEquals(PlayButtonContent("Play S1E4", "4K", "Multi-Audio", showSpinner = false), content)
    }

    @Test
    fun readyCompactKeepsQualityButDropsMultiAudioToProtectRowWidth() {
        val content = buildPlayButtonContent(
            isSeriesLike = false,
            season = 1,
            episode = 1,
            isPendingPlay = false,
            isPreparingPlayback = false,
            waitCapReached = false,
            candidateCount = 2,
            completedSources = 21,
            totalSources = 21,
            qualityLabel = "720p",
            hasMultiAudio = true,
            compact = true,
        )

        assertEquals("Play", content.label)
        assertEquals("720p", content.qualityBadge)
        assertNull(content.status)
        assertFalse(content.showSpinner)
    }

    @Test
    fun bestKnownQualitySkipsBlankLabelsAndTrims() {
        assertNull(bestKnownQualityLabel(sequenceOf(null, "", "  ")))
        assertEquals("1080p", bestKnownQualityLabel(sequenceOf(null, " ", " 1080p ", "4K")))
    }
}
