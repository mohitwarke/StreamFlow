package com.streamflow.app.integrations.providers

import com.streamflow.app.integrations.core.ContentType
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun homeCurationDropsLowSignalTitlesButKeepsPopularInternationalHits() {
        val sampleJson = """
            {
              "results": [
                {"id":1,"title":"Popular English Movie","poster_path":"/p1.jpg","vote_average":7.8,"vote_count":900,"original_language":"en","genre_ids":[28,53]},
                {"id":2,"title":"Obscure Regional Movie","poster_path":"/p2.jpg","vote_average":9.4,"vote_count":40,"original_language":"ta","genre_ids":[18]},
                {"id":3,"title":"Popular International Hit","poster_path":"/p3.jpg","vote_average":8.1,"vote_count":2500,"original_language":"ko","genre_ids":[18,53]},
                {"id":4,"title":"Low Vote English","poster_path":"/p4.jpg","vote_average":8.0,"vote_count":12,"original_language":"en","genre_ids":[18]},
                {"id":5,"name":"Reality Junk","media_type":"tv","poster_path":"/p5.jpg","first_air_date":"2026-01-01","vote_average":7.5,"vote_count":400,"original_language":"en","genre_ids":[10764]},
                {"id":6,"title":"No Poster","vote_average":8.0,"vote_count":800,"original_language":"en","genre_ids":[28]},
                {"id":7,"title":"Bad Rating","poster_path":"/p7.jpg","vote_average":4.2,"vote_count":800,"original_language":"en","genre_ids":[28]},
                {"id":8,"title":"Adult Film","poster_path":"/p8.jpg","vote_average":7.0,"vote_count":800,"original_language":"en","adult":true,"genre_ids":[28]},
                {"id":9,"name":"Popular Series","media_type":"tv","poster_path":"/p9.jpg","first_air_date":"2024-01-01","vote_average":7.9,"vote_count":150,"original_language":"en","genre_ids":[18]},
                {"id":10,"name":"Foreign Series Pass","media_type":"tv","poster_path":"/p10.jpg","first_air_date":"2023-01-01","vote_average":8.0,"vote_count":220,"original_language":"ja","genre_ids":[16]},
                {"id":11,"name":"Foreign Series Obscure","media_type":"tv","poster_path":"/p11.jpg","first_air_date":"1989-01-01","vote_average":9.3,"vote_count":30,"original_language":"ja","genre_ids":[35]}
              ]
            }
        """.trimIndent()

        val homeItems = TmdbCatalogClient.parseResultsJson(
            rawJson = sampleJson,
            category = "Trending Today",
            forcedType = null,
            curation = TmdbCuration.HOME,
        )
        assertEquals(listOf(1, 3, 9, 10), homeItems.map { it.tmdbId })

        // Cross-type lists still map tv -> series when forcedType is null.
        assertEquals(ContentType.SERIES, homeItems.first { it.tmdbId == 9 }.contentType)

        // Unfiltered parsing keeps search and explicit-title lookups intact.
        val unfiltered = TmdbCatalogClient.parseResultsJson(sampleJson, "Trending Today", null)
        assertEquals(11, unfiltered.size)
    }

    @Test
    fun discoverEndpointsIncludeCuratedSectionsAndQualityParams() {
        val endpoints = TmdbCatalogClient.buildDiscoverEndpoints(LocalDate.of(2027, 1, 2))
        val names = endpoints.map { it.second }.toSet()
        val newNames = listOf(
            "Trending Movies This Week",
            "New Releases",
            "Box Office Hits",
            "Critically Acclaimed",
            "Hidden Gems",
            "Animated Movies",
            "Anime Movies",
            "Classic Movies",
            "New TV Shows",
            "On Netflix",
            "On Prime Video",
            "On Apple TV+",
            "On Disney+",
            "On Max",
            "On Hulu",
            "On Crunchyroll",
            "Anime Series",
            "Korean Dramas",
            "Bollywood & Hindi",
        )
        newNames.forEach { assertTrue("missing $it", it in names) }

        val actionMovies = endpoints.first { it.second == "Action & Adventure" }.first
        assertTrue(actionMovies.contains("include_adult=false"))
        assertTrue(actionMovies.contains("vote_count.gte=60"))
        assertTrue(actionMovies.contains("with_runtime.gte=60"))

        val newReleases = endpoints.first { it.second == "New Releases" }.first
        assertTrue(newReleases.contains("primary_release_date.gte=2026-04-02"))
        assertTrue(newReleases.contains("primary_release_date.lte=2027-01-02"))

        val dramaSeries = endpoints.first { it.second == "Drama Series" }.first
        assertTrue(dramaSeries.contains("without_genres=10763,10764,10766,10767"))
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
