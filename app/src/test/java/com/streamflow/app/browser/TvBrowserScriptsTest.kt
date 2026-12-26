package com.streamflow.app.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvBrowserScriptsTest {

    @Test
    fun perfCssNeverSetsGlobalTransformNone() {
        val css = TvPerfCssBuilder.buildStyleRules(
            tvPerformanceMode = true,
            aggressiveGpuSaver = false,
            lowRenderMode = true,
        )
        assertFalse(css.contains("transform: none"))
        assertTrue(css.contains("backdrop-filter: none"))
    }

    @Test
    fun aggressiveGpuSaverDisablesRingTransition() {
        val css = TvPerfCssBuilder.buildStyleRules(
            tvPerformanceMode = true,
            aggressiveGpuSaver = true,
            lowRenderMode = false,
        )
        assertTrue(css.contains("transition: none !important;"))
    }

    @Test
    fun popupDismisserRespectsDisabledFlag() {
        val disabled = TvPopupDismisserScript.buildScript(enabled = false)
        assertTrue(disabled.contains("return 0;"))
        assertFalse(disabled.contains("POPUP_SELECTORS"))
    }

    @Test
    fun popupDismisserHidesInsteadOfRemovingDomNodes() {
        val enabled = TvPopupDismisserScript.buildScript(enabled = true)
        assertTrue(enabled.contains("display', 'none', 'important'"))
        assertFalse(enabled.contains("n.remove()"))
    }

    @Test
    fun spatialNavigationScriptIncludesTieredSearchAndCache() {
        val js = TvSpatialNavigationScript.buildInjectionScript(
            tvPerformanceMode = true,
            aggressiveGpuSaver = false,
            lowRenderMode = false,
            blockPopups = true,
        )
        assertTrue(js.contains("function classifyTier("))
        assertTrue(js.contains("function findTieredBest("))
        assertTrue(js.contains("function getCandidates("))
        assertTrue(js.contains("invalidateCache"))
        assertTrue(js.contains("PLAY_TEXT_RE"))
        assertTrue(js.contains("PointerEvent"))
        assertTrue(js.contains("fcs.position !== 'fixed'"))
    }

    @Test
    fun popupDismisserBlocksNotificationsAndProtectsMediaModals() {
        val enabled = TvPopupDismisserScript.buildScript(enabled = true)
        assertTrue(enabled.contains("Notification.requestPermission"))
        assertTrue(enabled.contains("iframe[src]"))
        assertTrue(enabled.contains("play-btn"))
    }
}
