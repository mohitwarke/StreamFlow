package com.streamflow.app.integrations.providers

import com.streamflow.app.integrations.core.ContentType
import org.junit.Assert.assertEquals
import org.junit.Test

class M3uPlaylistParserTest {

    @Test
    fun parsesExtinfMetadataAndFiltersUnsafeSchemes() {
        val sample = """
            #EXTM3U
            #EXTINF:-1 tvg-logo="https://img.example.com/news.png" group-title="News",Global News HD
            https://stream.example.com/live/news.m3u8
            #EXTINF:-1 group-title="Movies",Open Short Film
            https://cdn.example.com/movies/short.mp4
            #EXTINF:-1 group-title="Unsafe",Bad Scheme
            javascript:alert(1)
        """.trimIndent()

        val items = M3uPlaylistParser.parse(sample, sourceId = "m3u-1", sourceName = "My IPTV")
        assertEquals(2, items.size)

        assertEquals("Global News HD", items[0].title)
        assertEquals("News", items[0].category)
        assertEquals("https://img.example.com/news.png", items[0].posterUrl)
        assertEquals(ContentType.LIVE_CHANNEL, items[0].contentType)

        assertEquals("Open Short Film", items[1].title)
        assertEquals(ContentType.MOVIE, items[1].contentType)
    }
}
