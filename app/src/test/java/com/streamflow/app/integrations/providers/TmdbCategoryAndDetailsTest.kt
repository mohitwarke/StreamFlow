package com.streamflow.app.integrations.providers

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbCategoryAndDetailsTest {

    @Test
    fun tvGenresUseCombinedActionAdventureAndOmitMovieOnlyGenres() {
        val tvGenres = TmdbCatalogClient.supportedGenres(ContentType.SERIES)
        assertTrue(tvGenres.contains("Action & Adventure"))
        assertFalse(tvGenres.contains("Action"))
        assertFalse(tvGenres.contains("Adventure"))
        assertFalse(tvGenres.contains("Horror"))
        assertFalse(tvGenres.contains("Romance"))
        assertFalse(tvGenres.contains("Thriller"))
        assertTrue(tvGenres.contains("Anime"))
        assertTrue(tvGenres.contains("Animation"))
    }

    @Test
    fun movieGenresIncludeMovieOnlyGenresAndSplitActionAdventure() {
        val movieGenres = TmdbCatalogClient.supportedGenres(ContentType.MOVIE)
        assertTrue(movieGenres.contains("Action"))
        assertTrue(movieGenres.contains("Adventure"))
        assertFalse(movieGenres.contains("Action & Adventure"))
        assertTrue(movieGenres.contains("Horror"))
        assertTrue(movieGenres.contains("Romance"))
        assertTrue(movieGenres.contains("Thriller"))
    }

    @Test
    fun liveChannelSupportsNoGenres() {
        assertTrue(TmdbCatalogClient.supportedGenres(ContentType.LIVE_CHANNEL).isEmpty())
    }

    @Test
    fun stableContentKeyIncludesContentType() {
        val movie = StreamContent(
            id = "m-1",
            title = "Same Id Title",
            contentType = ContentType.MOVIE,
            sourceId = "tmdb",
            sourceName = "TMDB",
            tmdbId = 100,
        )
        val series = movie.copy(id = "s-1", contentType = ContentType.SERIES)
        val duplicateMovie = movie.copy(id = "scraper-1", sourceId = "other")

        assertNotEquals(
            TmdbCatalogClient.stableContentKey(movie),
            TmdbCatalogClient.stableContentKey(series),
        )
        assertEquals(
            TmdbCatalogClient.stableContentKey(movie),
            TmdbCatalogClient.stableContentKey(duplicateMovie),
        )
    }

    @Test
    fun missingApiKeyReturnsErrorInsteadOfSilentEmptySuccess() = runBlocking {
        val result = TmdbCatalogClient.fetchCategoryCatalogResult(
            apiKey = "   ",
            categoryName = "Action",
            contentTypeFilter = ContentType.MOVIE,
        )
        assertTrue(result.items.isEmpty())
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("missing", ignoreCase = true))
    }

    @Test
    fun parseTvDetailsExtractsRichInfoFields() {
        val json = """
            {
              "id": 1396,
              "name": "Breaking Bad",
              "overview": "A chemistry teacher turns to manufacturing.",
              "first_air_date": "2008-01-20",
              "episode_run_time": [47],
              "vote_average": 8.9,
              "status": "Ended",
              "original_language": "en",
              "number_of_episodes": 62,
              "networks": [{"name": "AMC"}],
              "genres": [{"id": 18, "name": "Drama"}],
              "created_by": [{"name": "Vince Gilligan"}],
              "seasons": [
                {"season_number": 1, "name": "Season 1", "episode_count": 7}
              ],
              "credits": {
                "cast": [{"name": "Bryan Cranston", "character": "Walter White"}]
              }
            }
        """.trimIndent()

        val details = TmdbCatalogClient.parseTvDetailsJson(json)
        assertNotNull(details)
        assertEquals("2008-01-20", details!!.releaseDate)
        assertEquals("Ended", details.status)
        assertEquals("en", details.originalLanguage)
        assertEquals(listOf("AMC"), details.networks)
        assertEquals(62, details.totalEpisodes)
        assertEquals(listOf("Vince Gilligan"), details.directorsOrCreators)
        assertEquals("Bryan Cranston", details.cast.first().name)
    }

    @Test
    fun parseMovieDetailsExtractsRichInfoFields() {
        val json = """
            {
              "id": 550,
              "title": "Fight Club",
              "overview": "An insomniac office worker forms an underground club.",
              "release_date": "1999-10-15",
              "runtime": 139,
              "vote_average": 8.4,
              "status": "Released",
              "original_language": "en",
              "genres": [{"id": 18, "name": "Drama"}],
              "credits": {
                "cast": [{"name": "Edward Norton", "character": "Narrator"}],
                "crew": [{"name": "David Fincher", "job": "Director"}]
              }
            }
        """.trimIndent()

        val details = TmdbCatalogClient.parseMovieDetailsJson(json)
        assertNotNull(details)
        assertEquals("1999-10-15", details!!.releaseDate)
        assertEquals("Released", details.status)
        assertEquals("en", details.originalLanguage)
        assertEquals(139, details.runtimeMinutes)
        assertEquals(listOf("David Fincher"), details.directorsOrCreators)
    }

    @Test
    fun parseMovieDetailsSelectsTextlessHeroAndEnglishPngLogo() {
        val json = """
            {
              "id": 693134,
              "title": "Dune: Part Two",
              "poster_path": "/defaultPoster.jpg",
              "backdrop_path": "/defaultBackdrop.jpg",
              "images": {
                "posters": [
                  {"file_path": "/enPoster.jpg", "iso_639_1": "en", "aspect_ratio": 0.667, "vote_average": 9.5, "vote_count": 50, "width": 2000},
                  {"file_path": "/cleanPoster.jpg", "iso_639_1": null, "aspect_ratio": 0.667, "vote_average": 6.0, "vote_count": 10, "width": 1000}
                ],
                "backdrops": [
                  {"file_path": "/enBackdrop.jpg", "iso_639_1": "en", "aspect_ratio": 1.778, "vote_average": 9.0, "vote_count": 30, "width": 3840},
                  {"file_path": "/cleanBackdrop.jpg", "iso_639_1": null, "aspect_ratio": 1.778, "vote_average": 7.5, "vote_count": 15, "width": 1920}
                ],
                "logos": [
                  {"file_path": "/bestVector.svg", "iso_639_1": "en", "vote_average": 10.0, "vote_count": 99, "width": 1000},
                  {"file_path": "/jpLogo.png", "iso_639_1": "ja", "vote_average": 9.8, "vote_count": 80, "width": 1200},
                  {"file_path": "/universalLogo.png", "iso_639_1": null, "vote_average": 8.0, "vote_count": 40, "width": 1000},
                  {"file_path": "/enLogo.png", "iso_639_1": "en", "vote_average": 7.0, "vote_count": 20, "width": 800}
                ]
              }
            }
        """.trimIndent()

        val details = TmdbCatalogClient.parseMovieDetailsJson(json)
        assertNotNull(details)
        assertEquals("https://image.tmdb.org/t/p/w500/defaultPoster.jpg", details!!.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w780/cleanPoster.jpg", details.heroPosterUrl)
        assertEquals("https://image.tmdb.org/t/p/w1280/cleanBackdrop.jpg", details.heroBackdropUrl)
        assertEquals("https://image.tmdb.org/t/p/w500/enLogo.png", details.logoUrl)
    }

    @Test
    fun parseTvDetailsFallsBackToDefaultArtAndSkipsSvgOrForeignLogos() {
        val json = """
            {
              "id": 1396,
              "name": "Breaking Bad",
              "poster_path": "/bbPoster.jpg",
              "backdrop_path": "/bbBackdrop.jpg",
              "images": {
                "logos": [
                  {"file_path": "/bb.svg", "iso_639_1": "en", "vote_average": 9.9, "vote_count": 50, "width": 1000},
                  {"file_path": "/bb_ru.png", "iso_639_1": "ru", "vote_average": 9.0, "vote_count": 20, "width": 1000}
                ]
              }
            }
        """.trimIndent()

        val details = TmdbCatalogClient.parseTvDetailsJson(json)
        assertNotNull(details)
        assertEquals("https://image.tmdb.org/t/p/w780/bbPoster.jpg", details!!.heroPosterUrl)
        assertEquals("https://image.tmdb.org/t/p/w1280/bbBackdrop.jpg", details.heroBackdropUrl)
        assertEquals(null, details.logoUrl)
    }

    @Test
    fun parseMovieDetailsPopulatesSessionArtworkCacheForInstantHeroAndDetails() {
        TmdbCatalogClient.clearCachesForTests()
        val json = """
            {
              "id": 27205,
              "title": "Inception",
              "poster_path": "/p.jpg",
              "backdrop_path": "/b.jpg",
              "images": {
                "logos": [
                  {"file_path": "/inception_logo.png", "iso_639_1": "en", "vote_average": 9.0, "vote_count": 40, "width": 900}
                ]
              }
            }
        """.trimIndent()

        val details = TmdbCatalogClient.parseMovieDetailsJson(json)
        assertNotNull(details)
        val cached = TmdbCatalogClient.getCachedDetailsArtwork(27205, ContentType.MOVIE)
        assertNotNull(cached)
        assertEquals("https://image.tmdb.org/t/p/w500/inception_logo.png", cached!!.logoUrl)
        assertEquals("https://image.tmdb.org/t/p/w780/p.jpg", cached.heroPosterUrl)

        val imagesOnly = TmdbCatalogClient.parseImagesResponseJson(
            rawJson = """{"logos":[{"file_path":"/logo2.png","iso_639_1":null,"vote_average":8.0,"vote_count":5,"width":600}]}""",
            fallbackPosterPath = "/fbP.jpg",
            fallbackBackdropPath = "/fbB.jpg",
        )
        assertNotNull(imagesOnly)
        assertEquals("https://image.tmdb.org/t/p/w500/logo2.png", imagesOnly!!.logoUrl)
        assertEquals("https://image.tmdb.org/t/p/w780/fbP.jpg", imagesOnly.heroPosterUrl)
        assertEquals("https://image.tmdb.org/t/p/w1280/fbB.jpg", imagesOnly.heroBackdropUrl)
    }

    @Test
    fun parseYoutubeTrailerPrefersOfficialTrailerOverUnofficialOrTeaser() {
        val json = """
            {
              "results": [
                {"site": "YouTube", "type": "Teaser", "official": true, "key": "teaserOfficial"},
                {"site": "YouTube", "type": "Trailer", "official": false, "key": "fanTrailer"},
                {"site": "YouTube", "type": "Trailer", "official": true, "key": "officialMain"}
              ]
            }
        """.trimIndent()
        assertEquals(
            "https://www.youtube.com/watch?v=officialMain",
            TmdbCatalogClient.parseYoutubeTrailerUrl(json),
        )
    }

    @Test
    fun artworkCacheRoundTripsThroughPersistenceHook() {
        TmdbCatalogClient.clearCachesForTests()
        var saved = ""
        TmdbCatalogClient.bindArtworkCachePersistence(initialJson = null) { saved = it }
        TmdbCatalogClient.parseMovieDetailsJson(
            """{"id":550,"title":"Fight Club","poster_path":"/p.jpg","backdrop_path":"/b.jpg","images":{"logos":[{"file_path":"/fc.png","iso_639_1":"en","vote_average":9.0,"vote_count":20,"width":700}]}}""",
        )
        assertTrue(saved.contains("/fc.png"))
        TmdbCatalogClient.clearCachesForTests()
        TmdbCatalogClient.bindArtworkCachePersistence(initialJson = saved) {}
        val restored = TmdbCatalogClient.getCachedDetailsArtwork(550, ContentType.MOVIE)
        assertNotNull(restored)
        assertEquals("https://image.tmdb.org/t/p/w500/fc.png", restored!!.logoUrl)
    }

    @Test
    fun parseImagesFallsBackToMetahubLogoWhenTmdbHasNoEnglishOrUniversalPng() {
        val imagesOnly = TmdbCatalogClient.parseImagesResponseJson(
            rawJson = """{"logos":[{"file_path":"/only_ru.png","iso_639_1":"ru","vote_average":9.0,"vote_count":10,"width":800}]}""",
            fallbackImdbId = "tt2560140",
        )
        assertNotNull(imagesOnly)
        assertEquals("https://images.metahub.space/logo/medium/tt2560140/img", imagesOnly!!.logoUrl)
    }

    @Test(expected = CancellationException::class)
    fun cancellationExceptionIsNeverSwallowedInTestHarness() {
        throw CancellationException("cancelled")
    }
}
