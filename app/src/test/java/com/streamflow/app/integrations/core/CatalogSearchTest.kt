package com.streamflow.app.integrations.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogSearchTest {

    private fun content(
        title: String,
        category: String = "Popular Movies",
        contentType: ContentType = ContentType.MOVIE,
        genres: List<String> = emptyList(),
        tmdbId: Int? = null,
        imdbId: String? = null,
    ) = StreamContent(
        id = title,
        title = title,
        category = category,
        contentType = contentType,
        sourceId = "tmdb",
        sourceName = "TMDB",
        genres = genres,
        tmdbId = tmdbId,
        imdbId = imdbId,
    )

    @Test
    fun normalizeFoldsCaseAccentsPunctuationAndWhitespace() {
        assertEquals("spider man no way home", CatalogSearch.normalize("  Spider-Man: No Way Home!  "))
        assertEquals("amelie", CatalogSearch.normalize("Amélie"))
        assertEquals("jujutsu kaisen", CatalogSearch.normalize("Jujutsu   Kaisen"))
        assertEquals("", CatalogSearch.normalize("   ---   "))
    }

    @Test
    fun matchesMixedCasePunctuationAndCompactQueries() {
        val anime = content(
            title = "JUJUTSU KAISEN",
            category = "Anime & Animation",
            contentType = ContentType.SERIES,
            genres = listOf("Animation", "Action & Adventure"),
        )
        val spiderMan = content(title = "Spider-Man: No Way Home", tmdbId = 634649, imdbId = "tt10872600")

        assertTrue(CatalogSearch.matches("jujutsu kaisen", anime))
        assertTrue(CatalogSearch.matches("JuJuTsU   KaIsEn", anime))
        assertTrue(CatalogSearch.matches("jujutsukaisen", anime))
        assertTrue(CatalogSearch.matches("spider man", spiderMan))
        assertTrue(CatalogSearch.matches("spiderman", spiderMan))
        assertFalse(CatalogSearch.matches("one piece", anime))
        assertTrue(CatalogSearch.matches("634649", spiderMan))
        assertTrue(CatalogSearch.matches("TT10872600", spiderMan))
    }

    @Test
    fun recognizesGenreAliasesAndTypeIntents() {
        assertEquals("Anime", CatalogSearch.canonicalGenre("anime"))
        assertEquals("Anime", CatalogSearch.canonicalGenre("Anime Series"))
        assertEquals("Sci-Fi", CatalogSearch.canonicalGenre("Sci Fi"))
        assertEquals("Sci-Fi", CatalogSearch.canonicalGenre("science fiction"))
        assertEquals("Action", CatalogSearch.canonicalGenre("Action"))
        assertNull(CatalogSearch.canonicalGenre("Jujutsu Kaisen"))

        assertEquals(CatalogSearch.QueryIntent.ANIME, CatalogSearch.queryIntent("anime"))
        assertEquals(CatalogSearch.QueryIntent.SERIES, CatalogSearch.queryIntent("TV Shows"))
        assertEquals(CatalogSearch.QueryIntent.MOVIE, CatalogSearch.queryIntent("Movies"))
        assertEquals(CatalogSearch.QueryIntent.ANIME_SERIES, CatalogSearch.queryIntent("Anime Series"))
        assertEquals(CatalogSearch.QueryIntent.ANIME_MOVIE, CatalogSearch.queryIntent("Anime Movies"))
        assertEquals(CatalogSearch.QueryIntent.GENERIC, CatalogSearch.queryIntent("Breaking Bad"))
    }

    @Test
    fun typeAndAnimeIntentsMatchByContentKind() {
        val animeSeries = content(
            title = "One Piece",
            category = "Anime",
            contentType = ContentType.SERIES,
            genres = listOf("Animation"),
        )
        val animeMovie = content(
            title = "Your Name.",
            category = "Anime",
            contentType = ContentType.MOVIE,
            genres = listOf("Animation", "Romance"),
        )
        val plainSeries = content(
            title = "Breaking Bad",
            category = "Popular TV Shows",
            contentType = ContentType.SERIES,
            genres = listOf("Drama", "Crime"),
        )
        val episode = content(
            title = "Pilot",
            category = "Popular TV Shows",
            contentType = ContentType.EPISODE,
        )
        val plainMovie = content(title = "Dune", category = "Popular Movies")

        assertTrue(CatalogSearch.matches("anime", animeSeries))
        assertTrue(CatalogSearch.matches("anime", animeMovie))
        assertFalse(CatalogSearch.matches("anime", plainMovie))
        assertFalse(CatalogSearch.matches("anime", plainSeries))

        assertTrue(CatalogSearch.matches("series", plainSeries))
        assertTrue(CatalogSearch.matches("tv shows", episode))
        assertFalse(CatalogSearch.matches("series", plainMovie))
        assertTrue(CatalogSearch.matches("movies", plainMovie))
        assertFalse(CatalogSearch.matches("movie", plainSeries))

        assertTrue(CatalogSearch.matches("anime series", animeSeries))
        assertFalse(CatalogSearch.matches("anime series", animeMovie))
        assertTrue(CatalogSearch.matches("anime movies", animeMovie))
        assertFalse(CatalogSearch.matches("anime movies", animeSeries))
    }

    @Test
    fun fuzzyMatchesRecoverMisspelledMovieAndSeriesTitles() {
        val catalog = listOf(
            content("Interstellar"),
            content("Breaking Bad", contentType = ContentType.SERIES),
            content("Avengers: Doomsday"),
            content("Spider-Man: No Way Home"),
            content("Dune: Part Two"),
        )

        assertEquals("Interstellar", CatalogSearch.fuzzyMatches("interstelar", catalog).firstOrNull()?.title)
        assertEquals("Breaking Bad", CatalogSearch.fuzzyMatches("brakng bad", catalog).firstOrNull()?.title)
        assertEquals("Avengers: Doomsday", CatalogSearch.fuzzyMatches("avngers", catalog).firstOrNull()?.title)
        assertEquals("Spider-Man: No Way Home", CatalogSearch.fuzzyMatches("spderman", catalog).firstOrNull()?.title)
        assertTrue(CatalogSearch.fuzzyMatches("zzzzqqqqxxxx", catalog).isEmpty())
        assertTrue(CatalogSearch.fuzzyMatches("a", catalog).isEmpty())
    }
}
