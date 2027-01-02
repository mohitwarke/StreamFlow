package com.streamflow.app.integrations.scrapers

import com.streamflow.app.testutil.TestHttpServer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MegaPlayScraperTest {

    @Test
    fun decryptEnc_roundTripsPayload() {
        val payload = JSONObject()
            .put("file", "https://cdn.example/master.m3u8")
            .put("tracks", org.json.JSONArray())
        val enc = encryptLikePlugin(payload.toString(), iv = "W0;27ToaUpl_P%'c")
        val decrypted = MegaPlayScraper.decryptEnc(enc)
        assertNotNull(decrypted)
        assertEquals("https://cdn.example/master.m3u8", decrypted?.optString("file"))
    }

    @Test
    fun resolveTargets_mapsTvSeasonAndPrefixedIds() = runBlocking {
        TestHttpServer().use { server ->
            server.start()
            server.route("/api/v2/themoviedb") { exchange ->
                exchange.respond(
                    200,
                    """[
                      {"media":"TV","myanimelist":1001,"anilist":2001,"kitsu":3001},
                      {"media":"TV","myanimelist":1002,"anilist":2002,"kitsu":3002},
                      {"media":"MOVIE","myanimelist":9999,"anilist":9998}
                    ]""".trimIndent(),
                    contentType = "application/json",
                )
            }
            server.route("/api/v2/ids") { exchange ->
                exchange.respond(200, """{"myanimelist":777,"anilist":888}""", contentType = "application/json")
            }
            val http = ScraperHttp()
            val scraper = MegaPlayScraper(
                http,
                baseUrl = server.url("/").trimEnd('/'),
                armBaseUrl = server.url("/api/v2").trimEnd('/'),
            )

            val season2 = scraper.resolveTargets(
                ScrapeRequest(tmdbId = "95479", mediaType = "tv", season = 2, episode = 3, title = "Jujutsu Kaisen"),
            )
            assertEquals(1, season2.size)
            assertEquals(1002, season2.first().mal)
            assertEquals(2002, season2.first().anilist)
            assertEquals(3, season2.first().episode)

            val prefixed = scraper.resolveTargets(
                ScrapeRequest(tmdbId = "kitsu:3001", mediaType = "tv", season = 1, episode = 5, title = "X"),
            )
            assertEquals(1, prefixed.size)
            assertEquals(777, prefixed.first().mal)
            assertEquals(888, prefixed.first().anilist)
            assertEquals(5, prefixed.first().episode)
        }
    }

    @Test
    fun getStreams_returnsSubAndDubWithDecryptedHlsAndSubtitles() = runBlocking {
        TestHttpServer().use { server ->
            server.start()
            val base = server.url("/").trimEnd('/')
            val master = "https://cdn.example/master.m3u8"
            val subPayload = JSONObject()
                .put("file", master)
                .put("tracks", org.json.JSONArray().put(
                    JSONObject().put("file", "https://cdn.example/en.vtt").put("label", "English").put("kind", "captions"),
                ))
            val dubPayload = JSONObject().put("file", "https://cdn.example/dub.m3u8")

            server.route("/api/v2/themoviedb") { exchange ->
                exchange.respond(200, """[{"media":"TV","myanimelist":40748,"anilist":113415,"themoviedb-season":1}]""", contentType = "application/json")
            }
            server.route("/stream/mal/40748/1/sub") { exchange ->
                exchange.respond(200, "<html><title>File 123 - MegaPlay</title></html>", contentType = "text/html")
            }
            server.route("/stream/getSources") { exchange ->
                val id = Regex("""[?&]id=([^&]+)""").find(exchange.rawTarget)?.groupValues?.getOrNull(1)
                val payload = if (id == "123") subPayload else dubPayload
                exchange.respond(200, JSONObject().put("enc", encryptLikePlugin(payload.toString(), iv = "W0;27ToaUpl_P%'c")).toString(), contentType = "application/json")
            }
            server.route("/stream/mal/40748/1/dub") { exchange ->
                exchange.respond(200, "<html><title>File 124 - MegaPlay</title></html>", contentType = "text/html")
            }

            server.route("/api/v2/ids") { exchange ->
                exchange.respond(200, """{"myanimelist":40748,"anilist":113415}""", contentType = "application/json")
            }
            val scraper = MegaPlayScraper(ScraperHttp(), baseUrl = base, armBaseUrl = server.url("/api/v2").trimEnd('/'))
            val results = scraper.getStreams(
                ScrapeRequest(tmdbId = "mal:40748", mediaType = "tv", season = 1, episode = 1, title = "Jujutsu Kaisen", year = 2020),
            )

            assertTrue("Expected sub/dub results, got ${results.size}", results.isNotEmpty())
            val sub = results.firstOrNull { it.language == "Japanese" }
            assertNotNull(sub)
            assertEquals(master, sub?.url)
            assertEquals("hls", sub?.type)
            assertEquals("MegaPlay", sub?.provider)
            assertEquals("https://megaplay.buzz/", sub?.headers?.get("Referer"))
            assertEquals(1, sub?.subtitles?.size ?: 0)
            assertEquals("en", sub?.subtitles?.first()?.lang)

            val dub = results.firstOrNull { it.language == "English" }
            assertNotNull(dub)
            assertEquals("https://cdn.example/dub.m3u8", dub?.url)
            assertTrue(dub?.name?.contains("DUB") == true)
        }
    }

    @Test
    fun getStreams_returnsEmptyWhenArmFails() = runBlocking {
        TestHttpServer().use { server ->
            server.start()
            server.route("/api/v2/themoviedb") { exchange -> exchange.respond(503, "err") }
            val scraper = MegaPlayScraper(ScraperHttp(), baseUrl = server.url("/").trimEnd('/'), armBaseUrl = server.url("/api/v2").trimEnd('/'))
            val results = scraper.getStreams(ScrapeRequest(tmdbId = "95479", mediaType = "tv", season = 1, episode = 1))
            assertTrue(results.isEmpty())
        }
    }

    private fun encryptLikePlugin(plainJson: String, iv: String): String {
        val key = ByteArray(32)
        val keyText = "i?LMTAx0Q6,:}50U"
        for (i in keyText.indices) key[i] = keyText[i].code.toByte()
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv.toByteArray(Charsets.UTF_8)))
        val encrypted = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(encrypted)
            .replace('+', '-')
            .replace('/', '_')
            .replace("=", "")
    }
}
