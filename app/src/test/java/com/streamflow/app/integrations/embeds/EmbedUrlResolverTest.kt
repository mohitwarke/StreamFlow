package com.streamflow.app.integrations.embeds

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbedUrlResolverTest {

    private val vidsrc = EmbedProviderRegistry.providers.first { it.id == "vidsrc" }
    private val superEmbedStd = EmbedProviderRegistry.providers.first { it.id == "superembed-std" }
    private val vidNest = EmbedProviderRegistry.providers.first { it.id == "vidnest" }

    @Test
    fun superEmbedVipIsDisabled() {
        assertTrue(EmbedProviderRegistry.providers.none { it.id == "superembed-vip" })
        assertTrue(EmbedProviderRegistry.enabledProviders().none { it.id == "superembed-vip" })
    }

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
    fun resolvesSuperEmbedStandardWithTmdbFlagOnlyForTmdbIds() {
        assertEquals(
            "https://multiembed.mov/?video_id=tt6791350",
            EmbedUrlResolver.resolve(superEmbedStd, EmbedRequest(ContentType.MOVIE, imdbId = "tt6791350")),
        )
        assertEquals(
            "https://multiembed.mov/?video_id=447365&tmdb=1",
            EmbedUrlResolver.resolve(superEmbedStd, EmbedRequest(ContentType.MOVIE, tmdbId = 447365)),
        )
        assertEquals(
            "https://multiembed.mov/?video_id=114472&tmdb=1&s=1&e=2",
            EmbedUrlResolver.resolve(superEmbedStd, EmbedRequest(ContentType.SERIES, tmdbId = 114472, season = 1, episode = 2)),
        )
    }

    @Test
    fun resolvesVidNestMovieAndTvUsingTmdbIdOnly() {
        assertEquals(
            "https://vidnest.fun/movie/324857",
            EmbedUrlResolver.resolve(vidNest, EmbedRequest(ContentType.MOVIE, tmdbId = 324857)),
        )
        assertEquals(
            "https://vidnest.fun/tv/94997/1/1",
            EmbedUrlResolver.resolve(vidNest, EmbedRequest(ContentType.SERIES, tmdbId = 94997, season = 1, episode = 1)),
        )
        // Prefer TMDB even when an IMDb id is also present.
        assertEquals(
            "https://vidnest.fun/movie/324857",
            EmbedUrlResolver.resolve(
                vidNest,
                EmbedRequest(ContentType.MOVIE, tmdbId = 324857, imdbId = "tt17048514"),
            ),
        )
        assertNull(
            EmbedUrlResolver.resolve(vidNest, EmbedRequest(ContentType.MOVIE, imdbId = "tt17048514")),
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

        // Providers that do not support subtitle injection ignore the subtitle URL.
        assertEquals(
            "https://multiembed.mov/?video_id=447365&tmdb=1",
            EmbedUrlResolver.resolve(
                superEmbedStd,
                EmbedRequest(
                    ContentType.MOVIE,
                    tmdbId = 447365,
                    subtitleUrl = "https://subs.example/en.vtt",
                ),
            ),
        )
    }

    @Test
    fun registryFiltersOutLiveChannelsAndItemsWithoutIds() {
        val live = StreamContent(id = "1", title = "News", contentType = ContentType.LIVE_CHANNEL, sourceId = "m3u", tmdbId = 123)
        val noId = StreamContent(id = "2", title = "Unknown", contentType = ContentType.MOVIE, sourceId = "open")
        val movie = StreamContent(id = "3", title = "Movie", contentType = ContentType.MOVIE, sourceId = "tmdb", tmdbId = 927085)
        val imdbOnly = StreamContent(
            id = "4",
            title = "IMDb Movie",
            contentType = ContentType.MOVIE,
            sourceId = "tmdb",
            imdbId = "tt17048514",
        )

        assertTrue(EmbedProviderRegistry.forContent(live).isEmpty())
        assertTrue(EmbedProviderRegistry.forContent(noId).isEmpty())
        assertEquals(
            listOf("vidnest", "vidsrc", "superembed-std"),
            EmbedProviderRegistry.forContent(movie).map { it.id },
        )
        assertEquals(
            listOf("vidsrc", "superembed-std"),
            EmbedProviderRegistry.forContent(imdbOnly).map { it.id },
        )
    }
}
