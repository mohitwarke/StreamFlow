package com.streamflow.app.integrations.embeds

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbedUrlResolverTest {

    private val vidsrc = EmbedProviderRegistry.providers.first { it.id == "vidsrc" }
    private val superEmbedVip = EmbedProviderRegistry.providers.first { it.id == "superembed-vip" }
    private val superEmbedStd = EmbedProviderRegistry.providers.first { it.id == "superembed-std" }

    @Test
    fun resolvesVidsrcMovieAndTvWithImdbOrTmdb() {
        assertEquals(
            "https://vidsrc.mov/embed/movie/tt17048514",
            EmbedUrlResolver.resolve(vidsrc, EmbedRequest(ContentType.MOVIE, imdbId = "tt17048514")),
        )
        assertEquals(
            "https://vidsrc.mov/embed/movie/927085",
            EmbedUrlResolver.resolve(vidsrc, EmbedRequest(ContentType.MOVIE, tmdbId = 927085)),
        )
        assertEquals(
            "https://vidsrc.mov/embed/tv/tt0944947/1/5",
            EmbedUrlResolver.resolve(vidsrc, EmbedRequest(ContentType.SERIES, imdbId = "tt0944947", season = 1, episode = 5)),
        )
    }

    @Test
    fun resolvesSuperEmbedVipAndStandardWithTmdbFlagOnlyForTmdbIds() {
        assertEquals(
            "https://multiembed.mov/directstream.php?video_id=tt6791350",
            EmbedUrlResolver.resolve(superEmbedVip, EmbedRequest(ContentType.MOVIE, imdbId = "tt6791350")),
        )
        assertEquals(
            "https://multiembed.mov/directstream.php?video_id=447365&tmdb=1",
            EmbedUrlResolver.resolve(superEmbedVip, EmbedRequest(ContentType.MOVIE, tmdbId = 447365)),
        )
        assertEquals(
            "https://multiembed.mov/?video_id=114472&tmdb=1&s=1&e=2",
            EmbedUrlResolver.resolve(superEmbedStd, EmbedRequest(ContentType.SERIES, tmdbId = 114472, season = 1, episode = 2)),
        )
    }

    @Test
    fun encodesSubtitleParametersSafely() {
        val vidsrcUrl = EmbedUrlResolver.resolve(
            vidsrc,
            EmbedRequest(
                ContentType.MOVIE,
                imdbId = "tt17048514",
                subtitleUrl = "https://subs.example/en.json",
            ),
        )
        assertTrue(vidsrcUrl!!.contains("?sub.info=https%3A%2F%2Fsubs.example%2Fen.json"))

        val seUrl = EmbedUrlResolver.resolve(
            superEmbedVip,
            EmbedRequest(
                ContentType.MOVIE,
                tmdbId = 447365,
                subtitleUrl = "https://subs.example/en.vtt",
                subtitleLabel = "English CC",
            ),
        )
        assertTrue(seUrl!!.contains("&sub_url=https%3A%2F%2Fsubs.example%2Fen.vtt"))
        assertTrue(seUrl.contains("&sub_label=English+CC"))
    }

    @Test
    fun resolvesSuperEmbedAvailabilityCheckUrl() {
        assertEquals(
            "https://multiembed.mov/directstream.php?video_id=tt6791350&check=1",
            EmbedUrlResolver.resolveAvailabilityCheckUrl(
                superEmbedVip,
                EmbedRequest(ContentType.MOVIE, imdbId = "tt6791350"),
            ),
        )
        assertNull(
            EmbedUrlResolver.resolveAvailabilityCheckUrl(
                vidsrc,
                EmbedRequest(ContentType.MOVIE, imdbId = "tt17048514"),
            ),
        )
    }

    @Test
    fun registryFiltersOutLiveChannelsAndItemsWithoutIds() {
        val live = StreamContent(id = "1", title = "News", contentType = ContentType.LIVE_CHANNEL, sourceId = "m3u", tmdbId = 123)
        val noId = StreamContent(id = "2", title = "Unknown", contentType = ContentType.MOVIE, sourceId = "open")
        val movie = StreamContent(id = "3", title = "Movie", contentType = ContentType.MOVIE, sourceId = "tmdb", tmdbId = 927085)

        assertTrue(EmbedProviderRegistry.forContent(live).isEmpty())
        assertTrue(EmbedProviderRegistry.forContent(noId).isEmpty())
        assertEquals(3, EmbedProviderRegistry.forContent(movie).size)
    }
}
