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

    private val IMAGE_EXTENSIONS = listOf(".jpg", ".jpeg", ".png", ".webp", ".avif", ".gif", ".svg")

    private val POSTER_CDN_HOSTS = hashSetOf(
        "image.tmdb.org",
        "media.themoviedb.org",
        "m.media-amazon.com",
        "images-na.ssl-images-amazon.com",
        "s4.anilist.co",
        "cdn.myanimelist.net",
        "artworks.thetvdb.com",
    )

    private val POSTER_PATH_HINTS = listOf("poster", "thumb", "cover", "fanart", "backdrop", "still")

    private val NON_CONTENT_IMAGE_HINTS = listOf(
        "pixel", "spacer", "banner", "promo", "badge", "emoji", "tracker", "beacon", "/ads/", "/ad/",
    )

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

    /**
     * In Low Render Mode, trims decorative cross-origin images (banners, trackers, badges, GIFs)
     * while preserving same-origin assets and known movie/anime poster CDNs so cards never go blank.
     */
    fun shouldBlockLowRenderImage(requestUrl: String?, pageHost: String?): Boolean {
        if (requestUrl.isNullOrBlank()) return false
        val uri = try {
            URI(requestUrl.trim())
        } catch (_: Exception) {
            return false
        }
        val host = uri.host?.lowercase() ?: return false
        val path = uri.path?.lowercase().orEmpty()
        if (IMAGE_EXTENSIONS.none { path.endsWith(it) }) return false

        // Always allow same-origin images (site logos, navigation icons, local posters).
        val normalizedPageHost = pageHost?.lowercase()?.removePrefix("www.")
        val normalizedReqHost = host.removePrefix("www.")
        if (normalizedPageHost != null &&
            (normalizedReqHost == normalizedPageHost || normalizedReqHost.endsWith(".$normalizedPageHost"))
        ) {
            return false
        }

        // Always allow known movie/anime metadata poster CDNs (hashes rarely contain "poster").
        if (POSTER_CDN_HOSTS.any { normalizedReqHost == it || normalizedReqHost.endsWith(".$it") }) {
            return false
        }

        // Allow cross-origin images that clearly look like video/card artwork.
        if (POSTER_PATH_HINTS.any { path.contains(it) }) {
            return false
        }

        // Block animated GIFs and obvious decorative/tracking third-party images.
        return path.endsWith(".gif") || NON_CONTENT_IMAGE_HINTS.any { path.contains(it) }
    }

    private fun extractHost(url: String): String? {
        return try {
            URI(url).host?.lowercase()
        } catch (_: Exception) {
            null
        }
    }
}
