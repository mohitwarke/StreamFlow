package com.streamflow.app.integrations.embeds

import com.streamflow.app.data.model.WebsiteRenderMode
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent

/**
 * Single source of truth for embed player sources.
 * To add a new embed provider in the future, append an [EmbedProvider] entry here.
 */
object EmbedProviderRegistry {

    val providers: List<EmbedProvider> = listOf(
        EmbedProvider(
            id = "vidsrc",
            name = "VIDsrc",
            movieTemplate = "https://vidsrc.mov/embed/movie/{id}",
            tvTemplate = "https://vidsrc.mov/embed/tv/{id}/{s}/{e}",
            supportedIds = setOf(ExternalIdType.IMDB, ExternalIdType.TMDB),
            subtitleStyle = SubtitleParamStyle.VIDSRC_JSON,
            renderMode = WebsiteRenderMode.LITE_WEB,
        ),
        EmbedProvider(
            id = "superembed-vip",
            name = "SuperEmbed VIP",
            movieTemplate = "https://multiembed.mov/directstream.php?video_id={id}{tmdbFlag}",
            tvTemplate = "https://multiembed.mov/directstream.php?video_id={id}{tmdbFlag}&s={s}&e={e}",
            supportedIds = setOf(ExternalIdType.IMDB, ExternalIdType.TMDB),
            tmdbFlagParam = "&tmdb=1",
            subtitleStyle = SubtitleParamStyle.SUPEREMBED_PAIR,
            availabilityCheckTemplate = "https://multiembed.mov/directstream.php?video_id={id}{tmdbFlag}&check=1",
            renderMode = WebsiteRenderMode.LITE_WEB,
        ),
        EmbedProvider(
            id = "superembed-std",
            name = "SuperEmbed",
            movieTemplate = "https://multiembed.mov/?video_id={id}{tmdbFlag}",
            tvTemplate = "https://multiembed.mov/?video_id={id}{tmdbFlag}&s={s}&e={e}",
            supportedIds = setOf(ExternalIdType.IMDB, ExternalIdType.TMDB),
            tmdbFlagParam = "&tmdb=1",
            subtitleStyle = SubtitleParamStyle.NONE,
            renderMode = WebsiteRenderMode.LITE_WEB,
        ),
    )

    fun enabledProviders(): List<EmbedProvider> = providers.filter { it.enabled }

    fun forContent(content: StreamContent): List<EmbedProvider> {
        if (content.contentType == ContentType.LIVE_CHANNEL) return emptyList()
        val hasImdb = !content.imdbId.isNullOrBlank()
        val hasTmdb = content.tmdbId != null && content.tmdbId > 0
        if (!hasImdb && !hasTmdb) return emptyList()
        return enabledProviders().filter { provider ->
            (hasImdb && ExternalIdType.IMDB in provider.supportedIds) ||
                (hasTmdb && ExternalIdType.TMDB in provider.supportedIds)
        }
    }
}
