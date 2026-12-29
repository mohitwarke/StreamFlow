package com.streamflow.app.integrations.trakt

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TraktPayloadsTest {

    @Test
    fun parsesDeviceCodeAndTokenExpiry() {
        val code = TraktPayloads.parseDeviceCode(
            """{"device_code":"dev","user_code":"ABC123","verification_url":"https://trakt.tv/activate","expires_in":600,"interval":5}""",
        ).getOrThrow()
        assertEquals("dev", code.deviceCode)
        assertEquals("ABC123", code.userCode)
        assertEquals(5, code.intervalSeconds)

        val token = TraktPayloads.parseToken(
            """{"access_token":"acc","refresh_token":"ref","expires_in":3600,"created_at":1000}""",
            nowMillis = 5_000L,
        )
        assertEquals("acc", token.accessToken)
        assertEquals("ref", token.refreshToken)
        assertEquals(1000_000L + 3_600_000L, token.expiresAtMillis)
    }

    @Test
    fun buildsMovieAndEpisodeScrobblePayloads() {
        val movie = StreamContent(
            id = "movie-1",
            title = "Movie",
            sourceId = "tmdb",
            contentType = ContentType.MOVIE,
            tmdbId = 603,
        )
        val start = TraktPayloads.buildScrobbleRequest(
            content = movie,
            seasonNumber = null,
            episodeNumber = null,
            positionMs = 30_000L,
            durationMs = 60_000L,
            completed = false,
        )
        assertNotNull(start)
        assertEquals("/scrobble/start", start!!.path)
        val startJson = JSONObject(start.body)
        assertEquals(50.0, startJson.getDouble("progress"), 0.001)
        assertEquals(603, startJson.getJSONObject("movie").getJSONObject("ids").getInt("tmdb"))

        val episode = StreamContent(
            id = "ep-1",
            title = "Episode",
            sourceId = "tmdb",
            contentType = ContentType.EPISODE,
            tmdbId = 1396,
            seasonNumber = 1,
            episodeNumber = 2,
        )
        val stop = TraktPayloads.buildScrobbleRequest(
            content = episode,
            seasonNumber = 1,
            episodeNumber = 2,
            positionMs = 58_000L,
            durationMs = 60_000L,
            completed = true,
        )
        assertNotNull(stop)
        assertEquals("/scrobble/stop", stop!!.path)
        val stopJson = JSONObject(stop.body)
        assertEquals(100.0, stopJson.getDouble("progress"), 0.001)
        val epJson = stopJson.getJSONObject("episode")
        assertEquals(1, epJson.getInt("season"))
        assertEquals(2, epJson.getInt("number"))
        assertEquals(1396, epJson.getJSONObject("ids").getInt("tmdb"))
    }

    @Test
    fun ignoresItemsWithoutTmdbIdOrProgress() {
        val noId = StreamContent(id = "x", title = "X", sourceId = "s", contentType = ContentType.MOVIE)
        assertNull(
            TraktPayloads.buildScrobbleRequest(noId, null, null, 10_000L, 20_000L, false),
        )
        val movie = noId.copy(tmdbId = 1)
        assertNull(TraktPayloads.buildScrobbleRequest(movie, null, null, 0L, 20_000L, false))
        assertTrue(TraktPayloads.progressPercent(0L, 0L, true) == 100.0)
    }
}
