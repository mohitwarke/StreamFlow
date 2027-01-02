package com.streamflow.app.integrations.scrapers

const val TORRENTIO_SCRAPER_ID = "streamflow-torrentio"

/** Public metadata for the Sources Hub provider manager. */
data class ScraperProviderInfo(
    val id: String,
    val name: String,
    val description: String,
    val budgetMs: Long,
    val isPriority: Boolean = false,
    val isAnimeOnly: Boolean = false,
    val isLastResort: Boolean = false,
    val requiresDebrid: Boolean = false,
    val isAvailable: Boolean = true,
)

/**
 * Native scraper contracts adapted from upstream GPLv3 native providers (see THIRD_PARTY_NOTICES.md).
 * These scrapers only perform plain HTTP requests and HTML/JSON parsing against public sites;
 * they never execute site JavaScript, bypass DRM/authentication, or touch captcha gates.
 */
data class ScrapeRequest(
    val tmdbId: String,
    val mediaType: String,
    val season: Int,
    val episode: Int,
    val title: String = "",
    val year: Int? = null,
    val imdbId: String = "",
    /** Direct Sources Hub probes set this so recent lookup caches cannot mask the live chain. */
    val bypassCache: Boolean = false,
) {
    val isMovie: Boolean get() = mediaType == "movie"
}

data class ScraperSubtitle(
    val id: String,
    val url: String,
    val lang: String,
    val addonName: String? = null,
    val addonLogo: String? = null,
    val isStreamProvided: Boolean = false,
    val headers: Map<String, String>? = null,
    val label: String? = null,
    /** Explicit MIME (e.g. `text/vtt`) for extensionless subtitle URLs that would default to SRT. */
    val mimeType: String? = null,
)

data class ScraperResult(
    val title: String,
    val name: String? = null,
    val url: String,
    val quality: String? = null,
    val size: String? = null,
    val language: String? = null,
    val provider: String? = null,
    val type: String? = null,
    val seeders: Int? = null,
    val peers: Int? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val headers: Map<String, String>? = null,
    val subtitles: List<ScraperSubtitle> = emptyList(),
    val audioDelayMs: Int? = null,
    val audioDelayLanguage: String? = null,
    val subtitleCount: Int = 0,
)

/** One built-in native stream source (plain Kotlin HTTP + coroutines). */
interface NativeScraper {
    /** Stable id, e.g. "native-punkflix". */
    val id: String

    /** Display name used in the UI and diagnostics. */
    val name: String

    val description: String

    /** Hard cap for one run. */
    val budgetMs: Long

    suspend fun getStreams(req: ScrapeRequest): List<ScraperResult>
}
