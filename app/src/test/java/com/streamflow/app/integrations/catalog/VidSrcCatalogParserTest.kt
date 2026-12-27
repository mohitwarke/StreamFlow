package com.streamflow.app.integrations.catalog

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VidSrcCatalogParserTest {

    @Test
    fun parsesLatestMoviesAndBuildsPaginatedUrls() {
        val json = """
            {
              "status": 200,
              "type": "movie",
              "result": [
                {
                  "imdb_id": "tt17048514",
                  "tmdb_id": "927085",
                  "quality": "1080p"
                }
              ]
            }
        """.trimIndent()

        val result = VidSrcJsonParser.parse(json, CatalogFeedType.LATEST_MOVIES, page = 1)
        assertEquals(1, result.items.size)
        val item = result.items.first()
        assertEquals("tt17048514", item.imdbId)
        assertEquals(927085, item.tmdbId)
        assertEquals(ContentType.MOVIE, item.contentType)
        assertEquals("Latest Movies", item.category)
        assertNull(item.streamUrl)
        assertFalse(result.hasNextPage)

        val client = VidSrcCatalogClient()
        assertEquals("https://vidsrc.mov/vapi/movie/new", client.buildFeedUrl(CatalogFeedType.LATEST_MOVIES, 1))
        assertEquals("https://vidsrc.mov/vapi/movie/new/15", client.buildFeedUrl(CatalogFeedType.LATEST_MOVIES, 15))
        assertEquals("https://vidsrc.mov/vapi/tv/add/3", client.buildFeedUrl(CatalogFeedType.RECENTLY_ADDED_TV, 3))
        assertEquals("https://vidsrc.mov/vapi/episode/latest", client.buildFeedUrl(CatalogFeedType.LATEST_EPISODES, 1))
    }

    @Test
    fun catalogMergerEnrichesAcrossProvidersWithoutDroppingPartialResults() {
        val tmdb = listOf(
            StreamContent(
                id = "tmdb-movie-927085",
                title = "Rich Title",
                posterUrl = "https://img/poster.jpg",
                contentType = ContentType.MOVIE,
                sourceId = "tmdb",
                category = "Popular Movies",
                tmdbId = 927085,
            ),
        )
        val vidsrc = listOf(
            StreamContent(
                id = "vidsrc-latest_movies-tt17048514",
                title = "IMDb tt17048514",
                contentType = ContentType.MOVIE,
                sourceId = "vidsrc",
                category = "Latest Movies",
                imdbId = "tt17048514",
                tmdbId = 927085,
            ),
        )
        val merged = CatalogMerger.mergeByCategory(tmdb, vidsrc)
        assertEquals(2, merged.size)
        assertTrue(merged[0].imdbId == "tt17048514")
        assertTrue(merged[1].posterUrl == "https://img/poster.jpg")
    }
}
