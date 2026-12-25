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
        assertEquals("https://image.tmdb.org/t/p/w342/gEU2QniE6E77NI6lCU6MxlNBvIx.jpg", items[0].posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w780/xJHokMbljvjADYdit5fK5VQsXEG.jpg", items[0].backdropUrl)
        assertEquals(157336, items[0].tmdbId)

        assertEquals("Breaking Bad", items[1].title)
        assertEquals(ContentType.SERIES, items[1].contentType)
        assertEquals(2008, items[1].releaseYear)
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
}
