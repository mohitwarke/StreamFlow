package com.streamflow.app.ui.discover

import org.junit.Assert.assertEquals
import org.junit.Test

class TrailerLauncherTest {
    @Test
    fun buildsNativeYoutubeSchemeFirstThenHttpsFallback() {
        val uris = buildTrailerLaunchUris(
            trailerUrl = "https://www.youtube.com/watch?v=Way9Dexny3w",
            videoId = "Way9Dexny3w",
        )
        assertEquals(
            listOf(
                "vnd.youtube:Way9Dexny3w",
                "https://www.youtube.com/watch?v=Way9Dexny3w",
            ),
            uris,
        )
    }

    @Test
    fun fallsBackToOriginalUrlWhenNoVideoId() {
        val uris = buildTrailerLaunchUris(
            trailerUrl = "https://vimeo.com/12345678",
            videoId = null,
        )
        assertEquals(listOf("https://vimeo.com/12345678"), uris)
    }

    @Test
    fun returnsEmptyForBlankUrl() {
        assertEquals(emptyList<String>(), buildTrailerLaunchUris("   ", videoId = null))
    }
}
