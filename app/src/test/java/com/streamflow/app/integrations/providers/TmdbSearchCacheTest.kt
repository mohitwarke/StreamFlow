package com.streamflow.app.integrations.providers

import com.streamflow.app.testutil.TestHttpServer
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbSearchCacheTest {

    @Test
    fun searchMultiCachesSuccessfulQueriesAndNormalizesKey() = runBlocking {
        TmdbCatalogClient.clearCachesForTests()
        try {
            TestHttpServer().use { server ->
                val hits = AtomicInteger()
                server.route("/search/multi") { exchange ->
                    hits.incrementAndGet()
                    exchange.respond(
                        200,
                        """
                        {
                          "results": [
                            {
                              "id": 438631,
                              "media_type": "movie",
                              "title": "Dune",
                              "release_date": "2021-09-15",
                              "vote_average": 7.8
                            }
                          ]
                        }
                        """.trimIndent(),
                    )
                }
                server.start()

                val first = TmdbCatalogClient.searchMultiAt(server.baseUrl, "test-key", "Dune")
                val second = TmdbCatalogClient.searchMultiAt(server.baseUrl, "test-key", "  dune  ")

                assertEquals(1, first.size)
                assertEquals("Dune", first.single().title)
                assertEquals(first.map { it.id }, second.map { it.id })
                assertEquals("normalized query should reuse cache", 1, hits.get())
            }
        } finally {
            TmdbCatalogClient.clearCachesForTests()
        }
    }

    @Test
    fun failedSearchIsNotCached() = runBlocking {
        TmdbCatalogClient.clearCachesForTests()
        try {
            TestHttpServer().use { server ->
                val hits = AtomicInteger()
                server.route("/search/multi") { exchange ->
                    val hit = hits.incrementAndGet()
                    if (hit == 1) {
                        exchange.respond(500, """{"status_message":"temporary"}""")
                    } else {
                        exchange.respond(
                            200,
                            """
                            {
                              "results": [
                                {
                                  "id": 329865,
                                  "media_type": "movie",
                                  "title": "Arrival",
                                  "release_date": "2016-11-10",
                                  "vote_average": 7.6
                                }
                              ]
                            }
                            """.trimIndent(),
                        )
                    }
                }
                server.start()

                val failed = TmdbCatalogClient.searchMultiAt(server.baseUrl, "test-key", "Arrival")
                val retried = TmdbCatalogClient.searchMultiAt(server.baseUrl, "test-key", "Arrival")

                assertTrue(failed.isEmpty())
                assertEquals(1, retried.size)
                assertEquals("Arrival", retried.single().title)
                assertEquals("failed response must not be cached", 2, hits.get())
            }
        } finally {
            TmdbCatalogClient.clearCachesForTests()
        }
    }
}
