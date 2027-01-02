package com.streamflow.app.integrations.subtitles

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.player.SubtitleMimeType
import com.streamflow.app.testutil.TestHttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenSubtitlesClientTest {

    @Test
    fun buildEndpointUrlHandlesMovieAndSeriesEpisode() {
        assertEquals(
            "https://opensubtitles-v3.strem.io/subtitles/movie/tt0137523.json",
            OpenSubtitlesClient.buildEndpointUrl(OpenSubtitlesClient.DEFAULT_BASE_URL, "tt0137523", false, null, null),
        )
        assertEquals(
            "https://opensubtitles-v3.strem.io/subtitles/series/tt0903747:1:2.json",
            OpenSubtitlesClient.buildEndpointUrl(OpenSubtitlesClient.DEFAULT_BASE_URL, "tt0903747", true, 1, 2),
        )
    }

    @Test
    fun parseSubtitlesPrioritizesPreferredLanguageSkipsSubAndInfersMimeFromFileName() {
        val json = """
            {
              "subtitles": [
                {"id":"1","url":"https://subs.example/file/1","lang":"spa","subtitleFileName":"Show.SPA.vtt","g":"50"},
                {"id":"2","url":"https://subs.example/file/2","lang":"eng","subtitleFileName":"Show.ENG.sub","g":"999"},
                {"id":"3","url":"https://subs.example/file/3","lang":"eng","subtitleFileName":"Show.ENG.srt","movieReleaseName":"BluRay 1080p","g":"120"},
                {"id":"4","url":"https://subs.example/file/4","lang":"hin","subtitleFileName":"Show.HIN.ass","movieReleaseName":"WEB-DL","g":"10"}
              ]
            }
        """.trimIndent()

        val result = OpenSubtitlesClient.parseSubtitlesJson(json, preferredLanguageCode = "hi")
        assertEquals(3, result.size)
        assertEquals("hin", result[0].languageCode)
        assertEquals(SubtitleMimeType.TEXT_SSA, result[0].mimeType)
        assertEquals("eng", result[1].languageCode)
        assertEquals(SubtitleMimeType.APPLICATION_SUBRIP, result[1].mimeType)
        assertEquals("spa", result[2].languageCode)
        assertEquals(SubtitleMimeType.TEXT_VTT, result[2].mimeType)
    }

    @Test
    fun fetchSubtitlesCallsLocalServerCleanly() = runBlocking {
        TestHttpServer().use { server ->
            server.route("/subtitles/movie/tt0137523.json") { ex ->
                ex.respond(
                    200,
                    """{"subtitles":[{"id":"9","url":"https://subs.example/9","lang":"eng","subtitleFileName":"FC.srt","movieReleaseName":"1080p","g":"42"}]}""",
                )
            }
            server.start()
            val client = OpenSubtitlesClient(baseUrl = server.baseUrl)
            val subs = client.fetchSubtitles("TT0137523", ContentType.MOVIE)
            assertEquals(1, subs.size)
            assertEquals("English · 1080p", subs[0].displayLabel)
            assertTrue(client.fetchSubtitles("invalid", ContentType.MOVIE).isEmpty())
        }
    }

    @Test
    fun ranksFullReleaseAndStandardFpsAboveSplitPartsAndDoubleFpsAndMatchesStreamHint() {
        val json = """
            {
              "subtitles": [
                {"id":"split","url":"https://subs.example/split","lang":"eng","subtitleFileName":"Movie.1999.CD1.srt","movieReleaseName":"Movie.1999.CD1","fpsMilli":23976,"g":"255"},
                {"id":"doublefps","url":"https://subs.example/48","lang":"eng","subtitleFileName":"Movie.1999.BDRip.srt","movieReleaseName":"Movie.1999.BDRip","releaseFormat":"BluRay","fpsMilli":47952,"g":"180"},
                {"id":"dvd","url":"https://subs.example/dvd","lang":"eng","subtitleFileName":"Movie.1999.DVDRip.srt","movieReleaseName":"Movie.1999.DVDRip","releaseFormat":"DVD","fpsMilli":25000,"g":"150"},
                {"id":"bluray","url":"https://subs.example/br","lang":"eng","subtitleFileName":"Movie.1999.BluRay.1080p-EuReKA.srt","movieReleaseName":"Movie.1999.BluRay.1080p-EuReKA","releaseFormat":"BluRay","releaseGroup":"EuReKA","fpsMilli":23976,"g":"40"}
              ]
            }
        """.trimIndent()

        val result = OpenSubtitlesClient.parseSubtitlesJson(
            rawJson = json,
            preferredLanguageCode = "en",
            streamTitleHint = "Movie 1999 1080p BluRay EuReKA",
        )
        assertEquals("bluray", result[0].id)
        assertEquals("23.976 fps", result[0].fpsLabel)
        assertTrue(result[0].detailLine?.contains("BluRay") == true)
        assertTrue(result[0].detailLine?.contains("23.976 fps") == true)
        assertEquals("split", result.last().id)
        assertTrue(result.last().isSplitPart)
    }
}
