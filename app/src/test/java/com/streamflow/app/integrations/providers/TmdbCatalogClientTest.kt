package com.streamflow.app.integrations.providers

import com.streamflow.app.integrations.core.ContentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TmdbCatalogClientTest {

    @Test
    fun parsesTrendingMoviesAndSeriesSkippingPeople() {
        val sampleJson = """
            {
              "results": [
                {
                  "id": 157336,
                  "media_type": "movie",
                  "title": "Interstellar",
                  "poster_path": "/gEU2QniE6E77NI6lCU6MxlNBvIx.jpg",
                  "backdrop_path": "/xJHokMbljvjADYdit5fK5VQsXEG.jpg",
                  "overview": "Space exploration mission.",
                  "release_date": "2014-11-05",
                  "vote_average": 8.4
                },
                {
                  "id": 1396,
                  "media_type": "tv",
                  "name": "Breaking Bad",
                  "poster_path": "/ztkUQFLlC19CCMYHW9o1zWhJRNq.jpg",
                  "first_air_date": "2008-01-20",
                  "vote_average": 8.9
                },
                {
                  "id": 999,
                  "media_type": "person",
                  "name": "Actor Name"
                }
              ]
            }
        """.trimIndent()

        val items = TmdbCatalogClient.parseResultsJson(
            rawJson = sampleJson,
            category = "Trending Today",
            forcedType = null,
        )

        assertEquals(2, items.size)
        assertEquals("Interstellar", items[0].title)
        assertEquals(ContentType.MOVIE, items[0].contentType)
        assertEquals(2014, items[0].releaseYear)
        assertEquals("https://image.tmdb.org/t/p/w500/gEU2QniE6E77NI6lCU6MxlNBvIx.jpg", items[0].posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w1280/xJHokMbljvjADYdit5fK5VQsXEG.jpg", items[0].backdropUrl)
        assertEquals(157336, items[0].tmdbId)

        assertEquals("Breaking Bad", items[1].title)
        assertEquals(ContentType.SERIES, items[1].contentType)
        assertEquals(2008, items[1].releaseYear)
    }

    @Test
    fun mapsGenreIdsIntoReadableGenreNames() {
        val sampleJson = """
            {
              "results": [
                {
                  "id": 603,
                  "title": "The Matrix",
                  "poster_path": "/f89U3ADr1oiB1s9GkdPOEpXUk5H.jpg",
                  "genre_ids": [28, 878, 53, 28, 999999]
                }
              ]
            }
        """.trimIndent()

        val items = TmdbCatalogClient.parseResultsJson(
            rawJson = sampleJson,
            category = "Sci-Fi & Fantasy",
            forcedType = ContentType.MOVIE,
        )

        assertEquals(1, items.size)
        assertEquals(listOf("Action", "Science Fiction", "Thriller"), items[0].genres)
        assertEquals("tmdb-movie-603", items[0].id)
    }

    @Test
    fun prefersOfficialYoutubeTrailerOverTeaser() {
        val videosJson = """
            {
              "results": [
                { "site": "YouTube", "type": "Teaser", "key": "teaser123" },
                { "site": "YouTube", "type": "Trailer", "key": "trailer456" }
              ]
            }
        """.trimIndent()
        assertEquals(
            "https://www.youtube.com/watch?v=trailer456",
            TmdbCatalogClient.parseYoutubeTrailerUrl(videosJson),
        )
        assertNull(TmdbCatalogClient.parseYoutubeTrailerUrl("""{"results":[]}"""))
    }

    @Test
    fun parsesExternalIdsAndFindByImdb() {
        val extJson = """{"imdb_id":"tt1375666","tvdb_id":null}"""
        val ext = TmdbCatalogClient.parseExternalIdsJson(extJson)
        assertEquals("tt1375666", ext?.imdbId)
        assertNull(ext?.tvdbId)

        val findJson = """
            {
              "movie_results": [
                {
                  "id": 27205,
                  "title": "Inception",
                  "release_date": "2010-07-16",
                  "vote_average": 8.4
                }
              ],
              "tv_results": []
            }
        """.trimIndent()
        val found = TmdbCatalogClient.parseFindByImdbJson(findJson, "tt1375666")
        assertEquals(27205, found?.tmdbId)
        assertEquals("tt1375666", found?.imdbId)
        assertEquals("Inception", found?.title)
    }

    @Test
    fun parsesTvDetailsAndSeasonEpisodes() {
        val tvJson = """
            {
              "id": 1396,
              "name": "Breaking Bad",
              "first_air_date": "2008-01-20",
              "vote_average": 8.9,
              "genres": [{"name": "Drama"}, {"name": "Crime"}],
              "external_ids": {"imdb_id": "tt0903747"},
              "seasons": [
                {"season_number": 0, "name": "Specials", "episode_count": 5},
                {"season_number": 1, "name": "Season 1", "episode_count": 7, "air_date": "2008-01-20"}
              ]
            }
        """.trimIndent()
        val details = TmdbCatalogClient.parseTvDetailsJson(tvJson)
        assertEquals("tt0903747", details?.imdbId)
        assertEquals(listOf("Drama", "Crime"), details?.genres)
        assertEquals(1, details?.seasons?.size)
        assertEquals(1, details?.seasons?.first()?.seasonNumber)

        val seasonJson = """
            {
              "episodes": [
                {
                  "episode_number": 1,
                  "season_number": 1,
                  "name": "Pilot",
                  "overview": "Walter White turns 50.",
                  "air_date": "2008-01-20",
                  "runtime": 58,
                  "vote_average": 8.3
                }
              ]
            }
        """.trimIndent()
        val episodes = TmdbCatalogClient.parseSeasonEpisodesJson(seasonJson, 1)
        assertEquals(1, episodes.size)
        assertEquals("Pilot", episodes[0].name)
        assertEquals(58, episodes[0].runtimeMinutes)
    }
}
