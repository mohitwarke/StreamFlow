package com.streamflow.app.integrations.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentIdentityTest {

    @Test
    fun imdbIdParserNormalizesValidIdsAndRejectsInvalid() {
        assertEquals("tt17048514", ImdbIdParser.normalize("tt17048514"))
        assertEquals("tt17048514", ImdbIdParser.normalize(" TT17048514 "))
        assertEquals("tt17048514", ImdbIdParser.normalize("17048514"))
        assertEquals("17048514", ImdbIdParser.numericPart("tt17048514"))
        assertNull(ImdbIdParser.normalize(""))
        assertNull(ImdbIdParser.normalize("tt12"))
        assertNull(ImdbIdParser.normalize("abc"))
    }

    @Test
    fun matcherMatchesByTmdbIdThenImdbIdThenTitleYearType() {
        val tmdbItem = StreamContent(
            id = "tmdb-movie-927085",
            title = "Movie A",
            contentType = ContentType.MOVIE,
            sourceId = "tmdb",
            tmdbId = 927085,
            releaseYear = 2023,
        )
        val vidsrcItem = StreamContent(
            id = "vidsrc-movie-tt17048514",
            title = "Movie A (Alt)",
            contentType = ContentType.MOVIE,
            sourceId = "vidsrc",
            imdbId = "tt17048514",
            tmdbId = 927085,
        )
        assertTrue(ContentIdentityMatcher.matches(tmdbItem, vidsrcItem))

        val merged = ContentIdentityMatcher.merge(tmdbItem, vidsrcItem)
        assertEquals(927085, merged.tmdbId)
        assertEquals("tt17048514", merged.imdbId)
        assertTrue(merged.alternativeTitles.contains("Movie A (Alt)"))
    }

    @Test
    fun matcherDoesNotMergeSolelyOnSimilarTitleWithoutYear() {
        val a = StreamContent(
            id = "1",
            title = "Dune",
            contentType = ContentType.MOVIE,
            sourceId = "a",
            releaseYear = 1984,
        )
        val b = StreamContent(
            id = "2",
            title = "Dune",
            contentType = ContentType.MOVIE,
            sourceId = "b",
            releaseYear = 2021,
        )
        val noYear = StreamContent(
            id = "3",
            title = "Dune",
            contentType = ContentType.MOVIE,
            sourceId = "c",
            releaseYear = null,
        )
        assertFalse(ContentIdentityMatcher.matches(a, b))
        assertFalse(ContentIdentityMatcher.matches(a, noYear))
    }

    @Test
    fun deduplicateMergesMatchingRecordsAndPreservesDistinctOnes() {
        val a = StreamContent(
            id = "tmdb-1",
            title = "Inception",
            posterUrl = "https://img/poster.jpg",
            contentType = ContentType.MOVIE,
            sourceId = "tmdb",
            tmdbId = 27205,
        )
        val b = StreamContent(
            id = "imdb-1",
            title = "Inception",
            contentType = ContentType.MOVIE,
            sourceId = "imdb",
            tmdbId = 27205,
            imdbId = "tt1375666",
            imdbRating = 8.8,
        )
        val c = StreamContent(
            id = "tmdb-2",
            title = "Interstellar",
            contentType = ContentType.MOVIE,
            sourceId = "tmdb",
            tmdbId = 157336,
        )
        val deduped = ContentIdentityMatcher.deduplicate(listOf(a, b, c))
        assertEquals(2, deduped.size)
        assertEquals("tt1375666", deduped[0].imdbId)
        assertEquals(8.8, deduped[0].imdbRating)
        assertEquals("https://img/poster.jpg", deduped[0].posterUrl)
    }
}
