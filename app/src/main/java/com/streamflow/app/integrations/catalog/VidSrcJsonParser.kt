package com.streamflow.app.integrations.catalog

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.ImdbIdParser
import com.streamflow.app.integrations.core.StreamContent
import org.json.JSONObject

/**
 * Pure JSON parser for documented VidSrc catalogue feeds:
 * - /vapi/movie/new
 * - /vapi/movie/add
 * - /vapi/tv/new
 * - /vapi/tv/add
 * - /vapi/episode/latest
 *
 * These feeds are catalogue-only and never expose direct HLS/DASH/MP4 playback URLs.
 */
object VidSrcJsonParser {

    private const val MAX_ITEMS_PER_PAGE = 16

    fun parse(
        rawJson: String,
        feedType: CatalogFeedType,
        page: Int = 1,
    ): CatalogFeedResult {
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: return CatalogFeedResult(
                items = emptyList(),
                page = page,
                sourceId = "vidsrc",
                errorMessage = "Invalid VidSrc JSON response",
            )

        val status = root.optInt("status", 200)
        if (status !in 200..299) {
            return CatalogFeedResult(
                items = emptyList(),
                page = page,
                sourceId = "vidsrc",
                errorMessage = "VidSrc returned status $status",
            )
        }

        val array = root.optJSONArray("result") ?: root.optJSONArray("results")
            ?: return CatalogFeedResult(emptyList(), page = page, sourceId = "vidsrc")

        val items = mutableListOf<StreamContent>()
        val limit = minOf(array.length(), MAX_ITEMS_PER_PAGE)
        for (i in 0 until limit) {
            val obj = array.optJSONObject(i) ?: continue
            val imdbId = ImdbIdParser.normalize(obj.optString("imdb_id"))
            val tmdbId = parseTmdbId(obj)
            if (imdbId == null && tmdbId == null) continue

            val contentType = when (feedType) {
                CatalogFeedType.LATEST_MOVIES, CatalogFeedType.RECENTLY_ADDED_MOVIES -> ContentType.MOVIE
                CatalogFeedType.LATEST_TV, CatalogFeedType.RECENTLY_ADDED_TV -> ContentType.SERIES
                CatalogFeedType.LATEST_EPISODES -> ContentType.EPISODE
            }

            val season = obj.optInt("season", -1).takeIf { it > 0 }
            val episode = obj.optInt("episode", -1).takeIf { it > 0 }
            val quality = obj.optString("quality").trim().takeIf { it.isNotEmpty() && it != "null" }
            val rawTitle = obj.optString("title").ifBlank { obj.optString("name") }.trim()
            val fallbackTitle = buildFallbackTitle(contentType, imdbId, tmdbId, season, episode)
            val title = rawTitle.ifEmpty { fallbackTitle }
            val idSuffix = imdbId ?: tmdbId?.toString() ?: "$i"
            val epSuffix = if (contentType == ContentType.EPISODE && season != null && episode != null) {
                "-s${season}e${episode}"
            } else {
                ""
            }

            items.add(
                StreamContent(
                    id = "vidsrc-${feedType.name.lowercase()}-$idSuffix$epSuffix",
                    title = title,
                    description = quality?.let { "Available quality: $it" },
                    contentType = contentType,
                    sourceId = "vidsrc",
                    sourceName = "VIDsrc",
                    category = feedType.displayTitle,
                    tmdbId = tmdbId,
                    imdbId = imdbId,
                    seasonNumber = season,
                    episodeNumber = episode,
                    streamUrl = null,
                ),
            )
        }

        return CatalogFeedResult(
            items = items,
            page = page,
            hasNextPage = array.length() >= MAX_ITEMS_PER_PAGE,
            sourceId = "vidsrc",
        )
    }

    private fun parseTmdbId(obj: JSONObject): Int? {
        val asInt = obj.optInt("tmdb_id", -1)
        if (asInt > 0) return asInt
        val asStr = obj.optString("tmdb_id").trim().toIntOrNull()
        return asStr?.takeIf { it > 0 }
    }

    private fun buildFallbackTitle(
        contentType: ContentType,
        imdbId: String?,
        tmdbId: Int?,
        season: Int?,
        episode: Int?,
    ): String {
        val base = when {
            imdbId != null -> "IMDb $imdbId"
            tmdbId != null -> "TMDB #$tmdbId"
            else -> "Title"
        }
        return if (contentType == ContentType.EPISODE && season != null && episode != null) {
            "$base (S${season}E${episode})"
        } else {
            base
        }
    }
}
