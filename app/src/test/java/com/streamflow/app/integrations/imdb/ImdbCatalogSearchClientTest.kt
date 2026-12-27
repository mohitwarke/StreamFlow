package com.streamflow.app.integrations.imdb

import com.streamflow.app.integrations.core.ContentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImdbCatalogSearchClientTest {

    @Test
    fun parsesExternalIndexerResponseWithPagination() {
        val json = """
            {
              "has_next": true,
              "results": [
                {
                  "tconst": "tt0111161",
                  "primaryTitle": "The Shawshank Redemption",
                  "titleType": "movie",
                  "startYear": 1994,
                  "runtimeMinutes": 142,
                  "averageRating": 9.3,
                  "genres": ["Drama"],
                  "tmdb_id": 278
                },
                {
                  "imdb_id": "tt0944947",
                  "title": "Game of Thrones",
                  "type": "tvSeries",
                  "year": 2011,
                  "averageRating": 9.2,
                  "genres": "Action,Adventure,Drama"
                }
              ]
            }
        """.trimIndent()

        val client = ImdbCatalogSearchClient()
        val (items, hasNext) = client.parseIndexerResponse(json, "IMDb Top Rated")

        assertTrue(hasNext)
        assertEquals(2, items.size)
        assertEquals("tt0111161", items[0].imdbId)
        assertEquals(278, items[0].tmdbId)
        assertEquals(142, items[0].runtimeMinutes)
        assertEquals(ContentType.MOVIE, items[0].contentType)

        assertEquals("tt0944947", items[1].imdbId)
        assertEquals(ContentType.SERIES, items[1].contentType)
        assertEquals(listOf("Action", "Adventure", "Drama"), items[1].genres)
    }
}
