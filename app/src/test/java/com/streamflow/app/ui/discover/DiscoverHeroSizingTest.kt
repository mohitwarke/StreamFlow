package com.streamflow.app.ui.discover

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class DiscoverHeroSizingTest {

    @Test
    fun mobileHeroGrowsToHalfViewportAndCapsAt400Dp() {
        assertEquals(320.dp, heroBannerHeight(isTv = false, screenHeightDp = 640))
        assertEquals(400.dp, heroBannerHeight(isTv = false, screenHeightDp = 800))
        assertEquals(400.dp, heroBannerHeight(isTv = false, screenHeightDp = 1000))
        assertEquals(230.dp, heroBannerHeight(isTv = false, screenHeightDp = 400))
    }

    @Test
    fun tvHeroStaysCappedForLowRamTvs() {
        assertEquals(262.dp, heroBannerHeight(isTv = true, screenHeightDp = 400))
        assertEquals(270.dp, heroBannerHeight(isTv = true, screenHeightDp = 540))
        assertEquals(290.dp, heroBannerHeight(isTv = true, screenHeightDp = 800))
    }
}
