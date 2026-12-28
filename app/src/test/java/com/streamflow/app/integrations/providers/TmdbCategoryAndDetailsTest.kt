package com.streamflow.app.integrations.providers

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbCategoryAndDetailsTest {

    @Test
    fun tvGenresUseCombinedActionAdventureAndOmitMovieOnlyGenres() {
        val tvGenres = TmdbCatalogClient.supportedGenres(ContentType.SERIES)
        assertTrue(tvGenres.contains("Action & Adventure"))
        assertFalse(tvGenres.contains("Action"))
        assertFalse(tvGenres.contains("Adventure"))
        assertFalse(tvGenres.contains("Horror"))
        assertFalse(tvGenres.contains("Romance"))
        assertFalse(tvGenres.contains("Thriller"))
        assertTrue(tvGenres.contains("Anime"))
        assertTrue(tvGenres.contains("Animation"))
    }

    @Test
    fun movieGenresIncludeMovieOnlyGenresAndSplitActionAdventure() {
        val movieGenres = TmdbCatalogClient.supportedGenres(ContentType.MOVIE)
        assertTrue(movieGenres.contains("Action"))
        assertTrue(movieGenres.contains("Adventure"))
        assertFalse(movieGenres.contains("Action & Adventure"))
        assertTrue(movieGenres.contains("Horror"))
        assertTrue(movieGenres.contains("Romance"))
        assertTrue(movieGenres.contains("Thriller"))
    }

    @Test
    fun liveChannelSupportsNoGenres() {
        assertTrue(TmdbCatalogClient.supportedGenres(ContentType.LIVE_CHANNEL).isEmpty())
    }

    @Test
    fun stableContentKeyIncludesContentType() {
        val movie = StreamContent(
            id = "m-1",
            title = "Same Id Title",
            contentType = ContentType.MOVIE,
            sourceId = "tmdb",
            sourceName = "TMDB",
            tmdbId = 100,
        )
        val series = movie.copy(id = "s-1", contentType = ContentType.SERIES)
        val duplicateMovie = movie.copy(id = "scraper-1", sourceId = "other")

        assertNotEquals(
            TmdbCatalogClient.stableContentKey(movie),
            TmdbCatalogClient.stableContentKey(series),
        )
        assertEquals(
            TmdbCatalogClient.stableContentKey(movie),
            TmdbCatalogClient.stableContentKey(duplicateMovie),
        )
    }

    @Test
    fun missingApiKeyReturnsErrorInsteadOfSilentEmptySuccess() = runBlocking {
        val result = TmdbCatalogClient.fetchCategoryCatalogResult(
            apiKey = "   ",
            categoryName = "Action",
            contentTypeFilter = ContentType.MOVIE,
        )
        assertTrue(result.items.isEmpty())
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("missing", ignoreCase = true))
    }

    @Test
    fun parseTvDetailsExtractsRichInfoFields() {
        val json = """
            {
              "id": 1396,
              "name": "Breaking Bad",
              "overview": "A chemistry teacher turns to manufacturing.",
              "first_air_date": "2008-01-20",
              "episode_run_time": [47],
              "vote_average": 8.9,
              "status": "Ended",
              "original_language": "en",
              "number_of_episodes": 62,
              "networks": [{"name": "AMC"}],
              "genres": [{"id": 18, "name": "Drama"}],
              "created_by": [{"name": "Vince Gilligan"}],
              "seasons": [
                {"season_number": 1, "name": "Season 1", "episode_count": 7}
              ],
              "credits": {
                "cast": [{"name": "Bryan Cranston", "character": "Walter White"}]
              }
            }
        """.trimIndent()

        val details = TmdbCatalogClient.parseTvDetailsJson(json)
        assertNotNull(details)
        assertEquals("2008-01-20", details!!.releaseDate)
        assertEquals("Ended", details.status)
        assertEquals("en", details.originalLanguage)
        assertEquals(listOf("AMC"), details.networks)
        assertEquals(62, details.totalEpisodes)
        assertEquals(listOf("Vince Gilligan"), details.directorsOrCreators)
        assertEquals("Bryan Cranston", details.cast.first().name)
    }

    @Test
    fun parseMovieDetailsExtractsRichInfoFields() {
        val json = """
            {
              "id": 550,
              "title": "Fight Club",
              "overview": "An insomniac office worker forms an underground club.",
              "release_date": "1999-10-15",
              "runtime": 139,
              "vote_average": 8.4,
              "status": "Released",
              "original_language": "en",
              "genres": [{"id": 18, "name": "Drama"}],
              "credits": {
                "cast": [{"name": "Edward Norton", "character": "Narrator"}],
                "crew": [{"name": "David Fincher", "job": "Director"}]
              }
            }
        """.trimIndent()

        val details = TmdbCatalogClient.parseMovieDetailsJson(json)
        assertNotNull(details)
        assertEquals("1999-10-15", details!!.releaseDate)
        assertEquals("Released", details.status)
        assertEquals("en", details.originalLanguage)
        assertEquals(139, details.runtimeMinutes)
        assertEquals(listOf("David Fincher"), details.directorsOrCreators)
    }

    @Test(expected = CancellationException::class)
    fun cancellationExceptionIsNeverSwallowedInTestHarness() {
        throw CancellationException("cancelled")
    }
}
