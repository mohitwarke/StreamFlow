package com.streamflow.app.integrations.addons

import com.streamflow.app.testutil.TestHttpServer
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StremioAddonClientTest {

    private val manifestJson =
        """{"id":"org.test.addon","name":"Test Addon","resources":["stream"],"types":["movie"],"idPrefixes":["tt"]}"""

    @Test
    fun manifestCacheSingleFlightsAndExpiresAfterTtl() = runBlocking {
        TestHttpServer().use { server ->
            val hits = AtomicInteger()
            server.route("/manifest.json") { exchange ->
                hits.incrementAndGet()
                Thread.sleep(120L)
                exchange.respond(200, manifestJson)
            }
            server.start()

            var now = 1_000L
            val client = StremioAddonClient(clock = { now })
            val url = server.url("/manifest.json")

            val concurrent = (1..3).map { async { client.fetchManifest(url) } }.awaitAll()
            concurrent.forEach { result ->
                assertTrue(result.isSuccess)
                assertEquals("Test Addon", result.getOrThrow().name)
            }
            assertEquals("concurrent manifest fetches share one request", 1, hits.get())

            assertTrue(client.fetchManifest(url).isSuccess)
            assertEquals("manifest stays cached before TTL", 1, hits.get())

            now += 15 * 60_000L + 1L
            assertTrue(client.fetchManifest(url).isSuccess)
            assertEquals("manifest refreshes after TTL", 2, hits.get())

            assertTrue(client.fetchManifest(url, forceRefresh = true).isSuccess)
            assertEquals("forceRefresh bypasses cache", 3, hits.get())
        }
    }

    @Test
    fun manifestHttpFailureMapsToAddonHttpException() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/manifest.json") { exchange ->
                exchange.respond(503, "unavailable", "text/plain")
            }
            server.start()

            val client = StremioAddonClient()
            val result = client.fetchManifest(server.url("/manifest.json"))
            assertTrue(result.isFailure)
            val error = result.exceptionOrNull()
            assertTrue(error is AddonHttpException)
            assertEquals(503, (error as AddonHttpException).statusCode)
        }
    }
}
