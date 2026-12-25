package com.streamflow.app.integrations.providers

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Lightweight, zero-extra-dependency TMDB v3 metadata client using HttpURLConnection + org.json.
 * Uses bounded w342 poster & w780 backdrop sizes so 2 GB RAM Android TVs stay smooth at 60 FPS.
 * API keys are supplied at runtime from local DataStore and never hardcoded in source control.
 */
object TmdbCatalogClient {

    private const val API_BASE = "https://api.themoviedb.org/3"
    private const val POSTER_BASE = "https://image.tmdb.org/t/p/w342"
    private const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w780"
    private const val MAX_ITEMS_PER_ROW = 16

    suspend fun fetchDiscoverRows(apiKey: String): List<StreamContent> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return emptyList()

        val results = mutableListOf<StreamContent>()
        fetchEndpoint(
            url = "$API_BASE/trending/all/day?api_key=$cleanKey&language=en-US",
            category = "Trending Today",
            forcedType = null,
        ).let { results.addAll(it) }

        fetchEndpoint(
            url = "$API_BASE/movie/popular?api_key=$cleanKey&language=en-US&page=1",
            category = "Popular Movies",
            forcedType = ContentType.MOVIE,
        ).let { results.addAll(it) }

        fetchEndpoint(
            url = "$API_BASE/movie/top_rated?api_key=$cleanKey&language=en-US&page=1",
            category = "Top Rated Movies",
            forcedType = ContentType.MOVIE,
        ).let { results.addAll(it) }

        fetchEndpoint(
            url = "$API_BASE/tv/popular?api_key=$cleanKey&language=en-US&page=1",
            category = "Popular TV Shows",
            forcedType = ContentType.SERIES,
        ).let { results.addAll(it) }

        return results
    }

    suspend fun searchMulti(apiKey: String, query: String): List<StreamContent> {
        val cleanKey = apiKey.trim()
        val cleanQuery = query.trim()
        if (cleanKey.isEmpty() || cleanQuery.length < 2) return emptyList()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        return fetchEndpoint(
            url = "$API_BASE/search/multi?api_key=$cleanKey&language=en-US&include_adult=false&query=$encoded",
            category = "TMDB Search Results",
            forcedType = null,
        )
    }

    suspend fun fetchYoutubeTrailerUrl(
        apiKey: String,
        tmdbId: Int,
        contentType: ContentType,
    ): String? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return null
        val typeSegment = if (contentType == ContentType.SERIES) "tv" else "movie"
        val json = getJson("$API_BASE/$typeSegment/$tmdbId/videos?api_key=$cleanKey&language=en-US")
            ?: return null
        return parseYoutubeTrailerUrl(json)
    }

    internal fun parseResultsJson(
        rawJson: String,
        category: String,
        forcedType: ContentType?,
    ): List<StreamContent> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("results") ?: return emptyList()

        val items = mutableListOf<StreamContent>()
        val count = minOf(array.length(), MAX_ITEMS_PER_ROW)
        for (i in 0 until count) {
            val obj = array.optJSONObject(i) ?: continue
            val mediaType = obj.optString("media_type", "")
            if (forcedType == null && mediaType == "person") continue

            val resolvedType = forcedType ?: when (mediaType) {
                "tv" -> ContentType.SERIES
                else -> ContentType.MOVIE
            }

            val idNum = obj.optInt("id", -1)
            if (idNum <= 0) continue

            val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
            if (title.isEmpty()) continue

            val posterPath = obj.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }
            val backdropPath = obj.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" }
            val overview = obj.optString("overview").takeIf { it.isNotBlank() }
            val dateStr = obj.optString("release_date").ifBlank { obj.optString("first_air_date") }
            val year = dateStr.take(4).toIntOrNull()
            val voteAvg = obj.optDouble("vote_average", 0.0).takeIf { it > 0.0 }

            items.add(
                StreamContent(
                    id = "tmdb-${resolvedType.name.lowercase()}-$idNum",
                    title = title,
                    posterUrl = posterPath?.let { "$POSTER_BASE$it" },
                    backdropUrl = backdropPath?.let { "$BACKDROP_BASE$it" },
                    description = overview,
                    contentType = resolvedType,
                    sourceId = "tmdb",
                    sourceName = "TMDB",
                    category = category,
                    releaseYear = year,
                    rating = voteAvg,
                    tmdbId = idNum,
                    streamUrl = null,
                ),
            )
        }
        return items
    }

    internal fun parseYoutubeTrailerUrl(rawJson: String): String? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val array = root.optJSONArray("results") ?: return null
        var fallbackKey: String? = null
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (!obj.optString("site").equals("YouTube", ignoreCase = true)) continue
            val key = obj.optString("key").takeIf { it.isNotBlank() } ?: continue
            val type = obj.optString("type")
            if (type.equals("Trailer", ignoreCase = true)) {
                return "https://www.youtube.com/watch?v=$key"
            }
            if (fallbackKey == null && type.equals("Teaser", ignoreCase = true)) {
                fallbackKey = key
            }
        }
        return fallbackKey?.let { "https://www.youtube.com/watch?v=$it" }
    }

    private suspend fun fetchEndpoint(
        url: String,
        category: String,
        forcedType: ContentType?,
    ): List<StreamContent> {
        val json = getJson(url) ?: return emptyList()
        return parseResultsJson(json, category, forcedType)
    }

    private suspend fun getJson(urlString: String): String? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
            }
            if (connection.responseCode !in 200..299) return@withContext null
            BufferedReader(InputStreamReader(connection.inputStream)).use { reader ->
                reader.readText()
            }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
