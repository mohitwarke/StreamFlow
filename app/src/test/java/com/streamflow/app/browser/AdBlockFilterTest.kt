package com.streamflow.app.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBlockFilterTest {

    @Test
    fun blocksKnownAdAndTrackerDomainsIncludingSubdomains() {
        assertTrue(AdBlockFilter.shouldBlock("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js"))
        assertTrue(AdBlockFilter.shouldBlock("https://sub.doubleclick.net/gampad/ads"))
        assertTrue(AdBlockFilter.shouldBlock("https://cdn.popads.net/pop.js"))
        assertTrue(AdBlockFilter.shouldBlock("https://www.google-analytics.com/analytics.js"))
    }

    @Test
    fun allowsStreamingWebsitesAndVideoContent() {
        assertFalse(AdBlockFilter.shouldBlock("https://cinejoy.pk/"))
        assertFalse(AdBlockFilter.shouldBlock("https://cinejoy.pk/movies/123"))
        assertFalse(AdBlockFilter.shouldBlock("https://www.youtube.com/watch?v=abc"))
        assertFalse(AdBlockFilter.shouldBlock("https://cdn.example.com/hls/master.m3u8"))
        assertFalse(AdBlockFilter.shouldBlock(null))
        assertFalse(AdBlockFilter.shouldBlock(""))
    }
}
