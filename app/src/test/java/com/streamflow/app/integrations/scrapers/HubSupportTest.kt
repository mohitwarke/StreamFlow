package com.streamflow.app.integrations.scrapers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HubSupportTest {

    @Test
    fun titleMatchesNumericTitlesWithoutMistakingTheTitleForTheReleaseYear() {
        assertTrue(titleMatches("1917 (2019) 1080p", "1917", "2019", isMovie = true))
        assertTrue(titleMatches("1917 2019 BluRay", "1917", "2019", isMovie = true))
        assertTrue(titleMatches("1917 1080p", "1917", "2019", isMovie = true))
        assertFalse(titleMatches("1917 (1999) 1080p", "1917", "2019", isMovie = true))
    }

    @Test
    fun titleMatchesChecksAnyCandidateYearAndAllowsOneYearTolerance() {
        assertTrue(titleMatches("Blade Runner 2049 (2017)", "Blade Runner 2049", "2017", isMovie = true))
        assertFalse(titleMatches("Blade Runner 2049 (1999)", "Blade Runner 2049", "2017", isMovie = true))
        assertTrue(titleMatches("Dune Part Two 2023", "Dune: Part Two", "2024", isMovie = true))
        assertFalse(titleMatches("Dune Part Two 2021", "Dune: Part Two", "2024", isMovie = true))
    }

    @Test
    fun titleMatchesSeriesWithoutYearAndRejectsMissingTitleWords() {
        assertTrue(titleMatches("Dune Prophecy S01E01 1080p", "Dune: Prophecy", "", isMovie = false))
        assertFalse(titleMatches("Dune S01E01", "Dune: Prophecy", "", isMovie = false))
        assertTrue(titleMatches("Dune Part Two 2024", "Dune", "2024", isMovie = true))
        assertFalse(titleMatches("Duneland 2024", "Dune", "2024", isMovie = true))
    }
}
