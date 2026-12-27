package com.streamflow.app.integrations.embeds

import com.streamflow.app.browser.BrowserPolicy
import com.streamflow.app.integrations.core.ContentType
import java.net.URLEncoder

/**
 * Pure Kotlin URL resolver for [EmbedProvider] templates.
 * Handles IMDB vs TMDB selection, TV season/episode substitution, subtitle query encoding,
 * and scheme validation without any Android framework dependency.
 */
object EmbedUrlResolver {

    fun resolve(provider: EmbedProvider, request: EmbedRequest): String? {
        if (!provider.enabled || request.contentType == ContentType.LIVE_CHANNEL) return null

        val (idType, rawId) = pickBestId(provider, request) ?: return null
        val tmdbFlag = if (idType == ExternalIdType.TMDB) provider.tmdbFlagParam.orEmpty() else ""

        val template = when (request.contentType) {
            ContentType.MOVIE -> provider.movieTemplate
            ContentType.SERIES, ContentType.EPISODE -> provider.tvTemplate
            ContentType.LIVE_CHANNEL -> return null
        }

        val season = request.season.coerceAtLeast(1)
        val episode = request.episode.coerceAtLeast(1)

        val baseUrl = template
            .replace("{id}", encode(rawId))
            .replace("{tmdbFlag}", tmdbFlag)
            .replace("{s}", season.toString())
            .replace("{e}", episode.toString())

        val finalUrl = appendSubtitles(baseUrl, provider.subtitleStyle, request)
        return finalUrl.takeIf { BrowserPolicy.isNavigationAllowed(it) }
    }

    fun resolveAvailabilityCheckUrl(provider: EmbedProvider, request: EmbedRequest): String? {
        val template = provider.availabilityCheckTemplate ?: return null
        val (idType, rawId) = pickBestId(provider, request) ?: return null
        val tmdbFlag = if (idType == ExternalIdType.TMDB) provider.tmdbFlagParam.orEmpty() else ""
        val url = template
            .replace("{id}", encode(rawId))
            .replace("{tmdbFlag}", tmdbFlag)
        return url.takeIf { BrowserPolicy.isNavigationAllowed(it) }
    }

    private fun pickBestId(provider: EmbedProvider, request: EmbedRequest): Pair<ExternalIdType, String>? {
        val cleanImdb = request.imdbId?.trim()?.takeIf { it.isNotEmpty() }
        val cleanTmdb = request.tmdbId?.takeIf { it > 0 }?.toString()
        return when {
            cleanImdb != null && ExternalIdType.IMDB in provider.supportedIds -> ExternalIdType.IMDB to cleanImdb
            cleanTmdb != null && ExternalIdType.TMDB in provider.supportedIds -> ExternalIdType.TMDB to cleanTmdb
            else -> null
        }
    }

    private fun appendSubtitles(
        baseUrl: String,
        style: SubtitleParamStyle,
        request: EmbedRequest,
    ): String {
        val subUrl = request.subtitleUrl?.trim()?.takeIf { BrowserPolicy.isNavigationAllowed(it) }
            ?: return baseUrl
        val sep = if (baseUrl.contains('?')) '&' else '?'
        return when (style) {
            SubtitleParamStyle.NONE -> baseUrl
            SubtitleParamStyle.VIDSRC_JSON -> "${baseUrl}${sep}sub.info=${encode(subUrl)}"
            SubtitleParamStyle.SUPEREMBED_PAIR -> {
                val label = request.subtitleLabel?.trim().takeIf { !it.isNullOrEmpty() } ?: "Subtitles"
                "${baseUrl}${sep}sub_url=${encode(subUrl)}&sub_label=${encode(label)}"
            }
        }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
