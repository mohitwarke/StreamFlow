package com.streamflow.app.integrations.scrapers

import com.streamflow.app.player.SubtitleMimeType
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test

class PunkflixScraperTest {
    @Test
    fun parsesDirectJsonSubtitlesWithFullTrackBeforeSdhAndForced() {
        val json = JSONArray(
            """
            [
              { "language": "eng", "title": "English-FORCED-SRT", "url": "https://media.punkflix.net/movies/iw/subtitles_english_forced/88f6d0.vtt?k=1" },
              { "language": "eng", "title": "English-SDH-SRT", "url": "https://media.punkflix.net/movies/iw/subtitles_english_2/88f6d0.vtt?k=1" },
              { "language": "eng", "title": "English-SRT", "url": "https://media.punkflix.net/movies/iw/subtitles_english/88f6d0.vtt?k=1" }
            ]
            """.trimIndent(),
        )
        val subs = PunkflixScraper.parsePunkflixSubtitles(json)
        assertEquals(3, subs.size)
        assertEquals("English", subs[0].label)
        assertEquals("en", subs[0].lang)
        assertEquals(SubtitleMimeType.TEXT_VTT, subs[0].mimeType)
        assertEquals("English (SDH)", subs[1].label)
        assertEquals("English (Forced)", subs[2].label)
    }
}
