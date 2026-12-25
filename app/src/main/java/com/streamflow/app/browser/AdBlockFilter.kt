package com.streamflow.app.browser

import java.net.URI

/**
 * Lightweight, zero-allocation-friendly host filter for common ad, popunder, and tracker networks.
 * Reduces CPU, RAM, and network load on low-memory Android TV devices without breaking video streams.
 */
object AdBlockFilter {

    private val BLOCKED_DOMAINS = hashSetOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "googletagmanager.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "adnxs.com",
        "adsrvr.org",
        "amazon-adsystem.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "criteo.net",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "casalemedia.com",
        "moatads.com",
        "scorecardresearch.com",
        "quantserve.com",
        "hotjar.com",
        "facebook.net",
        "connect.facebook.net",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com",
        "juicyads.com",
        "trafficjunky.net",
        "adsterra.com",
        "highperformanceformat.com",
        "profitableratecpm.com",
        "effectivegatecpm.com",
        "acscdn.com",
        "histats.com",
        "mc.yandex.ru",
        "clarity.ms",
        "intercom.io",
        "crisp.chat",
        "tawk.to",
        "sentry.io",
        "newrelic.com",
        "segment.io",
        "mixpanel.com",
        "amplitude.com",
        "onesignal.com",
        "disqus.com",
    )

    fun shouldBlock(requestUrl: String?): Boolean {
        if (requestUrl.isNullOrBlank()) return false
        val host = extractHost(requestUrl) ?: return false
        if (host in BLOCKED_DOMAINS) return true

        var dotIndex = host.indexOf('.')
        while (dotIndex >= 0 && dotIndex + 1 < host.length) {
            val parent = host.substring(dotIndex + 1)
            if (parent in BLOCKED_DOMAINS) return true
            dotIndex = host.indexOf('.', dotIndex + 1)
        }
        return false
    }

    private val FONT_HOSTS = hashSetOf(
        "fonts.googleapis.com",
        "fonts.gstatic.com",
        "use.typekit.net",
    )

    private val BLOAT_EXTENSIONS = listOf(".woff2", ".woff", ".ttf", ".otf", ".eot", ".gif")

    /**
     * In Lite Web Mode on low-RAM TVs, blocks heavy third-party webfont files and animated GIF banners
     * so text renders immediately with system fonts and Mali-470 MP GPU repaints drop sharply.
     */
    fun shouldBlockLiteWebBloat(requestUrl: String?): Boolean {
        if (requestUrl.isNullOrBlank()) return false
        val uri = try {
            URI(requestUrl.trim())
        } catch (_: Exception) {
            return false
        }
        val host = uri.host?.lowercase()
        if (host != null && host in FONT_HOSTS) return true
        val path = uri.path?.lowercase().orEmpty()
        return BLOAT_EXTENSIONS.any { ext -> path.endsWith(ext) }
    }

    private fun extractHost(url: String): String? {
        return try {
            URI(url).host?.lowercase()
        } catch (_: Exception) {
            null
        }
    }
}
