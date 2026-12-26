package com.streamflow.app.data.model

import com.streamflow.app.core.common.UrlValidator

enum class WebsiteCategory(val label: String) {
    STREAMING("Streaming Sites"),
    OFFICIAL("Official"),
    LIVE_TV("Live TV"),
    ANIME("Anime"),
    CUSTOM("Custom"),
}

data class WebsiteItem(
    val id: String,
    val name: String,
    val url: String,
    val category: WebsiteCategory = WebsiteCategory.STREAMING,
    val isFavorite: Boolean = false,
    val lastVisitedAt: Long? = null,
    val accentColorHex: Long = 0xFF1E3A5F,
    val faviconUrl: String? = UrlValidator.buildFaviconUrl(url),
    val isPreloaded: Boolean = false,
    val preferredUserAgent: UserAgentMode? = null,
    val renderMode: WebsiteRenderMode = WebsiteRenderMode.LITE_WEB,
) {
    val displayHost: String
        get() = UrlValidator.extractDisplayHost(url)

    val monogram: String
        get() = name.trim()
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "?" }
}
