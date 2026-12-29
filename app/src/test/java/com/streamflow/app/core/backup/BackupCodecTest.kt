package com.streamflow.app.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    @Test
    fun roundTripsSafeUserDataWithoutSecrets() {
        val payload = BackupPayload(
            appVersion = "0.17.0",
            exportedAt = 1_700_000_000_000L,
            websites = listOf(
                BackupWebsite(
                    id = "site-1",
                    name = "Example",
                    url = "https://example.com",
                    category = "Movies",
                    isFavorite = true,
                    lastVisitedAt = 123L,
                    accentColorHex = 0xFF112233L,
                    faviconUrl = "https://example.com/favicon.ico",
                    isPreloaded = false,
                    createdAt = 100L,
                    preferredUserAgent = "DESKTOP",
                    renderMode = "ORIGINAL_WEB",
                ),
            ),
            watchlist = listOf(
                BackupWatchlistItem(
                    contentId = "tmdb:1",
                    sourceId = "tmdb",
                    sourceName = "TMDB",
                    title = "Movie",
                    posterUrl = null,
                    description = "Desc",
                    contentType = "MOVIE",
                    category = "Action",
                    releaseYear = 2024,
                    streamUrl = null,
                    addedAt = 200L,
                ),
            ),
            nativeSources = listOf(
                BackupNativeSource("src-1", "Playlist", "https://example.com/list.m3u", 300L),
            ),
            history = listOf(
                BackupHistoryItem("h-1", "site-1", "Home", "https://example.com", 400L),
            ),
            playbackProgress = listOf(
                BackupPlaybackProgress(
                    mediaKey = "streamflow://native/1",
                    websiteId = null,
                    title = "Episode 2",
                    pageUrl = "https://example.com/watch/2",
                    streamUrl = "https://cdn.example.com/2.m3u8",
                    positionMs = 12_000L,
                    durationMs = 60_000L,
                    updatedAt = 500L,
                    isNextEpisode = true,
                    tmdbId = 42,
                    seasonNumber = 1,
                    episodeNumber = 2,
                ),
            ),
            preferences = BackupPreferences(
                userAgentMode = "DESKTOP",
                blockPopups = true,
                screenTransitions = false,
                themeMode = "DARK",
                defaultVideoQuality = "FHD_1080P",
                preferredAudioLanguage = "ENGLISH",
                preferredSubtitleLanguage = "ENGLISH",
                subtitleTextScale = "MEDIUM",
                subtitleStylePreset = "CLASSIC",
                autoLaunchNativePlayer = true,
                disabledScraperIds = listOf("scraper-a"),
                enabledPluginIds = listOf("plugin-1"),
                searchHistory = listOf("inception"),
                seriesAudioTrackPrefs = mapOf("tmdb:42" to "English 5.1"),
                seriesSubtitleTrackPrefs = mapOf("tmdb:42" to "English"),
            ),
        )

        val encoded = BackupCodec.encode(payload)
        assertFalse(encoded.contains("apiKey", ignoreCase = true))
        assertFalse(encoded.contains("debridKey", ignoreCase = true))
        assertFalse(encoded.contains("password", ignoreCase = true))

        val decoded = BackupCodec.decode(encoded).getOrThrow()
        assertEquals(payload.version, decoded.version)
        assertEquals(1, decoded.websites.size)
        assertEquals("https://example.com", decoded.websites.first().url)
        assertEquals(1, decoded.watchlist.size)
        assertEquals(1, decoded.nativeSources.size)
        assertEquals(1, decoded.history.size)
        assertEquals(42, decoded.playbackProgress.first().tmdbId)
        assertTrue(decoded.playbackProgress.first().isNextEpisode)
        assertEquals("DESKTOP", decoded.preferences.userAgentMode)
        assertEquals(listOf("inception"), decoded.preferences.searchHistory)
        assertEquals("English 5.1", decoded.preferences.seriesAudioTrackPrefs["tmdb:42"])
    }

    @Test
    fun rejectsWrongFormatAndUnsupportedVersion() {
        assertTrue(BackupCodec.decode("").isFailure)
        assertTrue(BackupCodec.decode("{\"format\":\"other\",\"version\":1}").isFailure)
        assertTrue(BackupCodec.decode("{\"format\":\"streamflow-backup\",\"version\":99}").isFailure)
        assertTrue(BackupCodec.decode("not json").isFailure)
    }

    @Test
    fun skipsMalformedItemsOnDecode() {
        val raw = """
            {
              "format": "streamflow-backup",
              "version": 1,
              "websites": [
                {"id": "", "name": "Bad", "url": "https://bad.example"},
                {"id": "ok", "name": "Good", "url": "https://good.example"}
              ],
              "playbackProgress": [
                {"mediaKey": "k", "pageUrl": "https://example.com/w", "positionMs": -5, "durationMs": -1}
              ]
            }
        """.trimIndent()
        val decoded = BackupCodec.decode(raw).getOrThrow()
        assertEquals(1, decoded.websites.size)
        assertEquals("ok", decoded.websites.first().id)
        assertEquals(0L, decoded.playbackProgress.first().positionMs)
        assertEquals(0L, decoded.playbackProgress.first().durationMs)
        assertNull(decoded.preferences.screenTransitions)
        assertEquals(emptyList<String>(), decoded.preferences.disabledScraperIds ?: listOf<String>())
    }
}
