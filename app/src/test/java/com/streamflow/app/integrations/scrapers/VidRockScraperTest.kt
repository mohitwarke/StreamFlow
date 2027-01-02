package com.streamflow.app.integrations.scrapers

import com.streamflow.app.testutil.TestHttpServer
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VidRockScraperTest {

    private val masterWithVariants = """
        #EXTM3U
        #EXT-X-INDEPENDENT-SEGMENTS
        #EXT-X-STREAM-INF:BANDWIDTH=673566,RESOLUTION=640x268
        low.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2507470,RESOLUTION=1280x534
        mid.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=4564110,RESOLUTION=1920x802
        high.m3u8
    """.trimIndent()

    @Test
    fun decryptsLanesAndSkipsEmptyFailedAndDeadStreams() = runBlocking {
        TestHttpServer().use { server ->
            val apiHeaders = AtomicReference<Map<String, String>>()
            val streamHeaders = AtomicReference<Map<String, String>>()
            server.route("/api/movie/693134") { exchange ->
                apiHeaders.set(exchange.headers)
                val json = JSONObject()
                    .put("Nova", JSONObject().put("url", "").put("language", "").put("flag", "").put("type", ""))
                    .put(
                        "Astra",
                        JSONObject()
                            .put("url", encryptVidRockUrl(server.url("/hls/astra/master.m3u8"), 1))
                            .put("language", "English")
                            .put("flag", "us")
                            .put("type", "hls"),
                    )
                    .put(
                        "Atlas",
                        JSONObject()
                            .put("url", encryptVidRockUrl(server.url("/hls/atlas/media.m3u8"), 2))
                            .put("language", "English")
                            .put("flag", "us")
                            .put("type", "hls"),
                    )
                    .put(
                        "Lyra",
                        JSONObject()
                            .put("url", encryptVidRockUrl(server.url("/hls/dead/master.m3u8"), 3))
                            .put("language", "English")
                            .put("flag", "us")
                            .put("type", "hls"),
                    )
                exchange.respond(200, json.toString())
            }
            server.route("/hls/astra/master.m3u8") { exchange ->
                streamHeaders.set(exchange.headers)
                exchange.respond(200, masterWithVariants, "application/vnd.apple.mpegurl")
            }
            server.route("/hls/atlas/media.m3u8") { exchange ->
                exchange.respond(
                    200,
                    "#EXTM3U\n#EXTINF:10,\nsegment.jpg\n",
                    "application/vnd.apple.mpegurl",
                )
            }
            server.route("/hls/dead/master.m3u8") { exchange -> exchange.respond(404, "gone", "text/plain") }
            server.start()

            val scraper = VidRockScraper(ScraperHttp(), server.baseUrl)
            val results = scraper.getStreams(
                ScrapeRequest(tmdbId = "693134", mediaType = "movie", season = 1, episode = 1, title = "Dune Part Two"),
            )

            assertEquals(2, results.size)
            val astra = results.first { it.name == "VidRock · Astra · 1080p" }
            assertEquals(server.url("/hls/astra/master.m3u8"), astra.url)
            assertEquals("Dune Part Two", astra.title)
            assertEquals("1080p", astra.quality)
            assertEquals("English", astra.language)
            assertEquals("VidRock", astra.provider)
            assertEquals("hls", astra.type)
            assertEquals("https://vidrock.net/", astra.headers?.get("Referer"))
            assertEquals("https://vidrock.net", astra.headers?.get("Origin"))
            assertTrue(astra.headers?.get("User-Agent").orEmpty().isNotBlank())

            val atlas = results.first { it.name == "VidRock · Atlas · 1080p" }
            assertEquals(server.url("/hls/atlas/media.m3u8"), atlas.url)
            assertEquals("1080p", atlas.quality)
            assertEquals("https://vidrock.net/", atlas.headers?.get("Referer"))
            assertEquals("https://vidrock.net", atlas.headers?.get("Origin"))

            assertEquals("https://vidrock.net/", apiHeaders.get()?.get("referer"))
            assertEquals("https://vidrock.net", apiHeaders.get()?.get("origin"))
            assertEquals("https://vidrock.net/", streamHeaders.get()?.get("referer"))
            assertEquals("https://vidrock.net", streamHeaders.get()?.get("origin"))
        }
    }

    @Test
    fun requestsTvPathWithSeasonEpisodeAndIsolatesFailures() = runBlocking {
        TestHttpServer().use { server ->
            val tvCalls = AtomicInteger()
            server.route("/api/tv/1396/2/3") { exchange ->
                tvCalls.incrementAndGet()
                exchange.respond(200, "{}")
            }
            server.route("/api/movie/500") { exchange -> exchange.respond(500, "server error", "text/plain") }
            server.route("/api/movie/501") { exchange -> exchange.respond(200, "not-json", "text/plain") }
            server.start()

            val scraper = VidRockScraper(ScraperHttp(), server.baseUrl)
            assertTrue(
                scraper.getStreams(
                    ScrapeRequest("1396", "tv", season = 2, episode = 3, title = "Breaking Bad"),
                ).isEmpty(),
            )
            assertEquals(1, tvCalls.get())
            assertTrue(
                scraper.getStreams(ScrapeRequest("500", "movie", 1, 1, title = "Error")).isEmpty(),
            )
            assertTrue(
                scraper.getStreams(ScrapeRequest("501", "movie", 1, 1, title = "Bad JSON")).isEmpty(),
            )

            // Invalid ids must not touch the network or throw.
            assertTrue(
                scraper.getStreams(ScrapeRequest("tt123", "movie", 1, 1, title = "Invalid")).isEmpty(),
            )
            assertEquals(1, tvCalls.get())
        }
    }

    @Test
    fun decryptsValidTokensAndRejectsMalformedOrTamperedTokens() {
        val url = "https://cdn.example.com/movie/master.m3u8?token=abc"
        val token = encryptVidRockUrl(url, 7)
        assertEquals(url, decryptVidRockUrl(token))

        assertNull(decryptVidRockUrl("not*base64"))
        val short = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(20))
        assertNull(decryptVidRockUrl(short))

        val bytes = Base64.getUrlDecoder().decode(token)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0x01).toByte()
        val tampered = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        assertNull(decryptVidRockUrl(tampered))
    }

    @Test
    fun masterParsingPicksHighestBandwidthVariantAndWidthAwareQuality() {
        val summary = parseHlsMaster(masterWithVariants)
        assertEquals(1920, summary.maxWidth)
        assertEquals(802, summary.maxHeight)
        assertEquals("1080p", hlsQualityLabel(summary.maxWidth, summary.maxHeight))
        assertEquals("720p", hlsQualityLabel(1280, 534))
        assertEquals("360p", hlsQualityLabel(640, 268))
        assertEquals("4K", hlsQualityLabel(3840, 2160))
        assertNull(hlsQualityLabel(0, 0))
        assertNotNull(summary.audioLanguages)
        assertTrue(summary.audioLanguages.isEmpty())
    }

    private fun encryptVidRockUrl(url: String, ivSeed: Int): String {
        val key = ByteArray(VIDROCK_STREAM_KEY_HEX.length / 2) { index ->
            VIDROCK_STREAM_KEY_HEX.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
        val iv = ByteArray(12) { index -> (ivSeed + index * 7).toByte() }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val ciphertextAndTag = cipher.doFinal(url.toByteArray(Charsets.UTF_8))
        val packed = iv + ciphertextAndTag
        return Base64.getUrlEncoder().withoutPadding().encodeToString(packed)
    }
}
