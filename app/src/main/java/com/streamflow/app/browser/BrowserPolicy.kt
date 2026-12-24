package com.streamflow.app.browser

import com.streamflow.app.data.model.UserAgentMode
import java.net.URI

object BrowserPolicy {

    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

    const val MOBILE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

    fun userAgentFor(mode: UserAgentMode): String = when (mode) {
        UserAgentMode.DESKTOP -> DESKTOP_USER_AGENT
        UserAgentMode.MOBILE -> MOBILE_USER_AGENT
    }

    /**
     * Restricts WebView navigation to HTTP and HTTPS schemes only.
     * Blocks intent://, market://, javascript:, file://, data:, and unknown external schemes.
     */
    fun isNavigationAllowed(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return try {
            val scheme = URI(rawUrl.trim()).scheme?.lowercase()
            scheme == "http" || scheme == "https"
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Protected media (EME/DRM) permission is granted only on HTTPS origins.
     */
    fun isProtectedMediaOriginAllowed(originUrl: String?): Boolean {
        if (originUrl.isNullOrBlank()) return false
        return try {
            URI(originUrl.trim()).scheme?.lowercase() == "https"
        } catch (_: Exception) {
            false
        }
    }
}
