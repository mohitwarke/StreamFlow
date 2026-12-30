package com.streamflow.app.integrations.providers

import com.streamflow.app.testutil.TestHttpServer
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbCatalogClientTimeoutTest {

    @Test
    fun sharedJsonRequestRetriesWhenOwnerTimesOut() = runBlocking {
        TmdbCatalogClient.clearCachesForTests()
        try {
            TestHttpServer().use { server ->
                val hits = AtomicInteger()
                server.route("/shared") { exchange ->
                    val hit = hits.incrementAndGet()
                    if (hit == 1) {
                        try {
                            Thread.sleep(1_500)
                        } catch (_: InterruptedException) {
                            // Cancelled by test shutdown.
                        }
                    }
                    exchange.respond(200, """{"shared":true}""")
                }
                server.start()

                val url = server.url("/shared")
                val owner = async {
                    runCatching {
                        withTimeout(200L) {
                            TmdbCatalogClient.getJson(url, "test-key")
                        }
                    }
                }
                delay(60L)
                val waiter = async { TmdbCatalogClient.getJson(url, "test-key") }

                assertTrue(owner.await().isFailure)
                val (body, error) = waiter.await()
                assertEquals("""{"shared":true}""", body)
                assertNull(error)
                assertTrue("waiter should retry after owner cancellation", hits.get() >= 2)

                val cached = TmdbCatalogClient.getJson(url, "test-key")
                assertEquals("""{"shared":true}""", cached.first)
                assertNull(cached.second)
            }
        } finally {
            TmdbCatalogClient.clearCachesForTests()
        }
    }

    @Test
    fun fetchJsonMapsUnauthorizedResponseToRejectedKeyMessage() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/denied") { exchange -> exchange.respond(401, """{"status_message":"denied"}""") }
            server.start()

            val outcome = TmdbCatalogClient.fetchJson(server.url("/denied"), "test-key")
            assertNull(outcome.body)
            assertTrue(outcome.error.orEmpty().contains("401"))
        }
    }
}
