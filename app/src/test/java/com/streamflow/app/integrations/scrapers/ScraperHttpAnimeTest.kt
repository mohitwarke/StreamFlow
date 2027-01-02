package com.streamflow.app.integrations.scrapers

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScraperHttpAnimeTest {

    private val http = ScraperHttp()

    @Test
    fun armMediaFieldClassifiesLongRunningTvAnimeWithMissingSeason() {
        // One Piece TMDB 37854 previously exposed a single entry with media=TV and no season.
        val onePiece = JSONObject()
            .put("media", "TV")
            .put("themoviedb-season", JSONObject.NULL)

        assertTrue(http.armEntryMatches(onePiece, isMovie = false))
        assertFalse(http.armEntryMatches(onePiece, isMovie = true))
    }

    @Test
    fun armMediaFieldDistinguishesMoviesAndTv() {
        val movie = JSONObject().put("media", "MOVIE")
        val tv = JSONObject().put("media", "TV").put("themoviedb-season", 2)
        val ova = JSONObject().put("media", "OVA")

        assertTrue(http.armEntryMatches(movie, isMovie = true))
        assertFalse(http.armEntryMatches(movie, isMovie = false))
        assertTrue(http.armEntryMatches(tv, isMovie = false))
        assertFalse(http.armEntryMatches(tv, isMovie = true))
        assertFalse(http.armEntryMatches(ova, isMovie = true))
        assertTrue(http.armEntryMatches(ova, isMovie = false))
    }

    @Test
    fun armLegacyPayloadWithoutMediaFallsBackToSeasonPresence() {
        val legacyMovie = JSONObject().put("themoviedb-season", JSONObject.NULL)
        val legacyTv = JSONObject().put("themoviedb-season", 1)

        assertTrue(http.armEntryMatches(legacyMovie, isMovie = true))
        assertFalse(http.armEntryMatches(legacyMovie, isMovie = false))
        assertTrue(http.armEntryMatches(legacyTv, isMovie = false))
        assertFalse(http.armEntryMatches(legacyTv, isMovie = true))
    }

    @Test
    fun tmdbFallbackDetectsJapaneseAnimationByLanguageOrOriginCountry() {
        val japaneseLanguage = JSONObject()
            .put("original_language", "ja")
            .put(
                "genres",
                JSONArray()
                    .put(JSONObject().put("id", 16).put("name", "Animation"))
                    .put(JSONObject().put("id", 10759).put("name", "Action & Adventure")),
            )
        val japaneseCountryOnly = JSONObject()
            .put("original_language", "xx")
            .put("origin_country", JSONArray().put("JP"))
            .put("genres", JSONArray().put(JSONObject().put("id", 16).put("name", "Animation")))
        val westernAnimation = JSONObject()
            .put("original_language", "en")
            .put("origin_country", JSONArray().put("US"))
            .put("genres", JSONArray().put(JSONObject().put("id", 16).put("name", "Animation")))
        val japaneseLiveAction = JSONObject()
            .put("original_language", "ja")
            .put("origin_country", JSONArray().put("JP"))
            .put("genres", JSONArray().put(JSONObject().put("id", 18).put("name", "Drama")))
        val missingGenres = JSONObject().put("original_language", "ja")

        assertTrue(http.tmdbDetailsLooksLikeAnime(japaneseLanguage))
        assertTrue(http.tmdbDetailsLooksLikeAnime(japaneseCountryOnly))
        assertFalse(http.tmdbDetailsLooksLikeAnime(westernAnimation))
        assertFalse(http.tmdbDetailsLooksLikeAnime(japaneseLiveAction))
        assertFalse(http.tmdbDetailsLooksLikeAnime(missingGenres))
    }
}
