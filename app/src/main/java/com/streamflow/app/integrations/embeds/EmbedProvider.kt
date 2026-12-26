package com.streamflow.app.integrations.embeds

import com.streamflow.app.data.model.WebsiteRenderMode
import com.streamflow.app.integrations.core.ContentType

enum class ExternalIdType {
    IMDB,
    TMDB,
}

enum class SubtitleParamStyle {
    NONE,
    VIDSRC_JSON,
    SUPEREMBED_PAIR,
}

/**
 * Declarative specification for an iframe/embed video player source.
 * Adding a new embed site in the future only requires adding an entry to [EmbedProviderRegistry].
 */
data class EmbedProvider(
    val id: String,
    val name: String,
    val movieTemplate: String,
    val tvTemplate: String,
    val supportedIds: Set<ExternalIdType>,
    val tmdbFlagParam: String? = null,
    val subtitleStyle: SubtitleParamStyle = SubtitleParamStyle.NONE,
    val availabilityCheckTemplate: String? = null,
    val renderMode: WebsiteRenderMode = WebsiteRenderMode.LITE_WEB,
    val enabled: Boolean = true,
)

data class EmbedRequest(
    val contentType: ContentType,
    val tmdbId: Int? = null,
    val imdbId: String? = null,
    val season: Int = 1,
    val episode: Int = 1,
    val subtitleUrl: String? = null,
    val subtitleLabel: String? = null,
)
