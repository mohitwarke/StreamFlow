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

data class TmdbFetchResult(
    val items: List<StreamContent>,
    val errorMessage: String? = null,
)

/**
 * Lightweight, zero-extra-dependency TMDB v3 metadata client using HttpURLConnection + org.json.
 * Supports both TMDB v3 API keys and v4 Bearer Read Access Tokens.
 * Uses bounded w342 poster & w780 backdrop sizes so 2 GB RAM Android TVs stay smooth at 60 FPS.
 * API keys are supplied at runtime from local DataStore and never hardcoded in source control.
 */
object TmdbCatalogClient {

    private const val API_BASE = "https://api.themoviedb.org/3"
    private const val POSTER_BASE = "https://image.tmdb.org/t/p/w342"
    private const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w780"
    private const val MAX_ITEMS_PER_ROW = 16

    suspend fun fetchDiscoverRows(apiKey: String): TmdbFetchResult {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return TmdbFetchResult(emptyList())

        val results = mutableListOf<StreamContent>()
        var firstError: String? = null

        val endpoints = listOf(
            Triple("$API_BASE/trending/all/day?language=en-US", "Trending Today", null),
            Triple("$API_BASE/movie/popular?language=en-US&page=1", "Popular Movies", ContentType.MOVIE),
            Triple("$API_BASE/movie/top_rated?language=en-US&page=1", "Top Rated Movies", ContentType.MOVIE),
            Triple("$API_BASE/tv/popular?language=en-US&page=1", "Popular TV Shows", ContentType.SERIES),
        )

        for ((endpoint, category, forcedType) in endpoints) {
            val response = fetchEndpoint(endpoint, cleanKey, category, forcedType)
            results.addAll(response.items)
            if (response.errorMessage != null && firstError == null) {
                firstError = response.errorMessage
                // If auth failed (401) or host unreachable, don't stall waiting on 3 more identical timeouts.
                if (results.isEmpty()) break
            }
        }

        return TmdbFetchResult(
            items = results,
            errorMessage = if (results.isEmpty()) firstError else null,
        )
    }

    suspend fun searchMulti(apiKey: String, query: String): List<StreamContent> {
        val cleanKey = apiKey.trim()
        val cleanQuery = query.trim()
        if (cleanKey.isEmpty() || cleanQuery.length < 2) return emptyList()
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        return fetchEndpoint(
            baseUrl = "$API_BASE/search/multi?language=en-US&include_adult=false&query=$encoded",
            apiKey = cleanKey,
            category = "TMDB Search Results",
            forcedType = null,
        ).items
    }

    suspend fun fetchYoutubeTrailerUrl(
        apiKey: String,
        tmdbId: Int,
        contentType: ContentType,
    ): String? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return null
        val typeSegment = if (contentType == ContentType.SERIES) "tv" else "movie"
        val (json, _) = getJson("$API_BASE/$typeSegment/$tmdbId/videos?language=en-US", cleanKey)
        return json?.let { parseYoutubeTrailerUrl(it) }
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
        baseUrl: String,
        apiKey: String,
        category: String,
        forcedType: ContentType?,
    ): TmdbFetchResult {
        val (json, error) = getJson(baseUrl, apiKey)
        if (json == null) return TmdbFetchResult(emptyList(), error)
        return TmdbFetchResult(parseResultsJson(json, category, forcedType), null)
    }

    private suspend fun getJson(baseUrl: String, apiKey: String): Pair<String?, String?> =
        withContext(Dispatchers.IO) {
            val isBearerToken = apiKey.startsWith("eyJ") || apiKey.length > 40
            val finalUrl = if (isBearerToken) {
                baseUrl
            } else {
                val sep = if (baseUrl.contains('?')) "&" else "?"
                "$baseUrl${sep}api_key=${URLEncoder.encode(apiKey, "UTF-8")}"
            }

            var connection: HttpURLConnection? = null
            try {
                connection = (URL(finalUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "StreamFlow/1.0")
                    if (isBearerToken) {
                        setRequestProperty("Authorization", "Bearer $apiKey")
                    }
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val hint = when (code) {
                        401 -> "TMDB rejected API key (HTTP 401). Check your key in TMDB Key settings."
                        else -> "TMDB returned HTTP $code."
                    }
                    return@withContext null to hint
                }
                val body = BufferedReader(InputStreamReader(connection.inputStream)).use { reader ->
                    reader.readText()
                }
                body to null
            } catch (e: Exception) {
                val reason = e.javaClass.simpleName
                null to "Could not reach api.themoviedb.org ($reason). Some ISPs block TMDB DNS — try setting Private DNS to dns.google or 1.1.1.1."
            } finally {
                connection?.disconnect()
            }
        }
}
