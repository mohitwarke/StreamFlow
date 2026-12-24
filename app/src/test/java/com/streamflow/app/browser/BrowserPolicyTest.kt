package com.streamflow.app.browser

import com.streamflow.app.data.model.UserAgentMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserPolicyTest {

    @Test
    fun allowsHttpAndHttpsNavigationOnly() {
        assertTrue(BrowserPolicy.isNavigationAllowed("https://cinejoy.pk/"))
        assertTrue(BrowserPolicy.isNavigationAllowed("http://example.com/watch"))

        assertFalse(BrowserPolicy.isNavigationAllowed("intent://scan/#Intent;scheme=zxing;end"))
        assertFalse(BrowserPolicy.isNavigationAllowed("market://details?id=com.example"))
        assertFalse(BrowserPolicy.isNavigationAllowed("javascript:alert(1)"))
        assertFalse(BrowserPolicy.isNavigationAllowed("file:///sdcard/index.html"))
        assertFalse(BrowserPolicy.isNavigationAllowed(""))
        assertFalse(BrowserPolicy.isNavigationAllowed(null))
    }

    @Test
    fun allowsProtectedMediaOnlyOnHttpsOrigins() {
        assertTrue(BrowserPolicy.isProtectedMediaOriginAllowed("https://cinejoy.pk"))
        assertFalse(BrowserPolicy.isProtectedMediaOriginAllowed("http://cinejoy.pk"))
        assertFalse(BrowserPolicy.isProtectedMediaOriginAllowed("file:///local"))
        assertFalse(BrowserPolicy.isProtectedMediaOriginAllowed(null))
    }

    @Test
    fun resolvesDesktopAndMobileUserAgents() {
        assertEquals(BrowserPolicy.DESKTOP_USER_AGENT, BrowserPolicy.userAgentFor(UserAgentMode.DESKTOP))
        assertEquals(BrowserPolicy.MOBILE_USER_AGENT, BrowserPolicy.userAgentFor(UserAgentMode.MOBILE))
    }
}
