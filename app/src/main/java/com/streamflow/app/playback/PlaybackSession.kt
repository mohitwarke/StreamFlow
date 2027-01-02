package com.streamflow.app.playback

import com.streamflow.app.browser.DetectedMediaStream
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent

data class DirectPlaybackLaunch(
    val content: StreamContent,
    val stream: DetectedMediaStream,
    val candidates: List<ResolvedStreamCandidate> = emptyList(),
    val initialCandidateIndex: Int = 0,
    val resumePositionMs: Long = 0L,
    val mediaKey: String = content.canonicalProgressKey(),
    val displayTitle: String = content.title,
    val seasonNumber: Int? = content.seasonNumber,
    val episodeNumber: Int? = content.episodeNumber,
)

fun StreamContent.canonicalProgressKey(season: Int? = seasonNumber, episode: Int? = episodeNumber): String {
    val baseId = tmdbId?.takeIf { it > 0 }?.let { "${contentType.name.lowercase()}-$it" }
        ?: imdbId?.takeIf { it.isNotBlank() }
        ?: id
    val epSuffix = if (season != null && episode != null && (contentType.name == "SERIES" || contentType.name == "EPISODE")) {
        "/s${season}e${episode}"
    } else {
        ""
    }
    return "streamflow://native/$baseId$epSuffix"
}

private const val NATIVE_PROGRESS_PREFIX = "streamflow://native/"
private val EpisodeSuffixRegex = Regex("""^s(\d+)e(\d+)$""", RegexOption.IGNORE_CASE)
private val ImdbIdRegex = Regex("""^tt\d{5,}$""", RegexOption.IGNORE_CASE)

/**
 * Reconstructs a [StreamContent] with real TMDB/IMDb IDs and season/episode from a canonical
 * Continue Watching `mediaKey` (`streamflow://native/...`), enabling fresh source resolution
 * and live background failover when resuming saved movies/episodes without a Room migration.
 */
fun parseNativeProgressKey(
    mediaKey: String,
    title: String,
    fallbackStreamUrl: String? = null,
): StreamContent? {
    if (!mediaKey.startsWith(NATIVE_PROGRESS_PREFIX, ignoreCase = true)) return null
    val remainder = mediaKey.substring(NATIVE_PROGRESS_PREFIX.length).trim()
    if (remainder.isEmpty()) return null

    val segments = remainder.split('/').filter { it.isNotBlank() }
    val base = segments.firstOrNull() ?: return null
    val epMatch = segments.getOrNull(1)?.let { EpisodeSuffixRegex.matchEntire(it) }
    val season = epMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
    val episode = epMatch?.groupValues?.getOrNull(2)?.toIntOrNull()

    val cleanTitle = title.substringBefore(" • S").trim().ifEmpty { title }

    val typedMatch = Regex("""^(movie|series|episode|live_channel)-(\d+)$""", RegexOption.IGNORE_CASE)
        .matchEntire(base)
    if (typedMatch != null) {
        val typeName = typedMatch.groupValues[1].uppercase()
        val contentType = ContentType.entries.find { it.name == typeName } ?: ContentType.MOVIE
        val tmdbId = typedMatch.groupValues[2].toIntOrNull()
        return StreamContent(
            id = "tmdb-${typeName.lowercase()}-$tmdbId",
            title = cleanTitle,
            contentType = contentType,
            sourceId = "continue",
            sourceName = "Continue Watching",
            tmdbId = tmdbId,
            streamUrl = fallbackStreamUrl,
            seasonNumber = season,
            episodeNumber = episode,
        )
    }

    if (ImdbIdRegex.matches(base)) {
        return StreamContent(
            id = base,
            title = cleanTitle,
            contentType = if (season != null && episode != null) ContentType.SERIES else ContentType.MOVIE,
            sourceId = "continue",
            sourceName = "Continue Watching",
            imdbId = base,
            streamUrl = fallbackStreamUrl,
            seasonNumber = season,
            episodeNumber = episode,
        )
    }

    return StreamContent(
        id = base,
        title = cleanTitle,
        contentType = if (season != null && episode != null) ContentType.SERIES else ContentType.MOVIE,
        sourceId = "continue",
        sourceName = "Continue Watching",
        streamUrl = fallbackStreamUrl,
        seasonNumber = season,
        episodeNumber = episode,
    )
}
