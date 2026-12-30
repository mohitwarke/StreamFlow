package com.streamflow.app.integrations.imdb

import com.streamflow.app.integrations.core.ContentIdentityMatcher
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.ImdbIdParser
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.providers.TmdbCatalogClient
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Client for IMDb discovery & ID lookup.
 *
 * - When an external IMDb indexing service URL is configured (e.g. a lightweight self-hosted
 *   index built from IMDb datasets), queries `/titles/top`, `/titles/search`, `/titles/{imdbId}`.
 * - When no external indexer is configured, gracefully supports direct IMDb ID lookup via
 *   TMDB `/find/{imdb_id}?external_source=imdb_id` without embedding or downloading large TSV files.
 */
class ImdbCatalogSearchClient(
    private val externalIndexBaseUrl: String? = null,
    private val tmdbApiKeyProvider: () -> String = { "" },
) : ImdbCatalogProvider {

    private val lookupCache = object : LinkedHashMap<String, StreamContent>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, StreamContent>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    override suspend fun getTopRated(page: Int): ImdbCatalogPage {
        val baseUrl = externalIndexBaseUrl?.trim()?.trimEnd('/')
        if (baseUrl.isNullOrEmpty()) {
            return ImdbCatalogPage(
                items = emptyList(),
                page = page,
                hasNextPage = false,
                fromExternalIndexer = false,
                errorMessage = null,
            )
        }
        val (json, err) = getJson("$baseUrl/titles/top?page=${page.coerceAtLeast(1)}")
        if (json == null) {
            return ImdbCatalogPage(emptyList(), page, hasNextPage = false, fromExternalIndexer = true, errorMessage = err)
        }
        val parsed = withContext(Dispatchers.Default) {
            parseIndexerResponse(json, category = "IMDb Top Rated")
        }
        return ImdbCatalogPage(
            items = parsed.first,
            page = page,
            hasNextPage = parsed.second,
            fromExternalIndexer = true,
        )
    }

    override suspend fun search(query: String, page: Int): ImdbCatalogPage {
        val clean = query.trim()
        if (clean.isEmpty()) return ImdbCatalogPage(emptyList(), page)

        // Direct IMDb ID lookup (e.g. tt17048514) works even without an external indexer.
        val normalizedImdb = ImdbIdParser.normalize(clean)
        if (normalizedImdb != null) {
            val found = lookupByImdbId(normalizedImdb)
            return ImdbCatalogPage(
                items = listOfNotNull(found),
                page = 1,
                hasNextPage = false,
                fromExternalIndexer = !externalIndexBaseUrl.isNullOrBlank(),
            )
        }

        val baseUrl = externalIndexBaseUrl?.trim()?.trimEnd('/')
        if (baseUrl.isNullOrEmpty()) {
            return ImdbCatalogPage(emptyList(), page, hasNextPage = false, fromExternalIndexer = false)
        }

        val encoded = URLEncoder.encode(clean, "UTF-8")
        val (json, err) = getJson("$baseUrl/titles/search?q=$encoded&page=${page.coerceAtLeast(1)}")
        if (json == null) {
            return ImdbCatalogPage(emptyList(), page, hasNextPage = false, fromExternalIndexer = true, errorMessage = err)
        }
        val parsed = withContext(Dispatchers.Default) {
            parseIndexerResponse(json, category = "IMDb Search")
        }
        return ImdbCatalogPage(
            items = parsed.first,
            page = page,
            hasNextPage = parsed.second,
            fromExternalIndexer = true,
        )
    }

    override suspend fun lookupByImdbId(imdbId: String): StreamContent? {
        val normalized = ImdbIdParser.normalize(imdbId) ?: return null
        synchronized(lookupCache) {
            lookupCache[normalized]?.let { return it }
        }

        var item: StreamContent? = null
        val baseUrl = externalIndexBaseUrl?.trim()?.trimEnd('/')
        if (!baseUrl.isNullOrEmpty()) {
            val (json, _) = getJson("$baseUrl/titles/$normalized")
            if (json != null) {
                item = withContext(Dispatchers.Default) {
                    parseSingleIndexerRecord(json, category = "IMDb Lookup")
                }
            }
        }

        val tmdbKey = tmdbApiKeyProvider().trim()
        if (tmdbKey.isNotEmpty()) {
            val tmdbMatch = TmdbCatalogClient.findByImdbId(tmdbKey, normalized)
            item = when {
                item != null && tmdbMatch != null -> ContentIdentityMatcher.merge(tmdbMatch, item)
                item != null -> item
                else -> tmdbMatch
            }
        }

        if (item != null) {
            synchronized(lookupCache) {
                lookupCache[normalized] = item
            }
        }
        return item
    }

    override suspend fun enrichWithTmdb(item: StreamContent): StreamContent {
        val tmdbKey = tmdbApiKeyProvider().trim()
        if (tmdbKey.isEmpty()) return item
        val imdb = ImdbIdParser.normalize(item.imdbId)
        if (imdb != null && item.tmdbId == null) {
            val tmdbMatch = TmdbCatalogClient.findByImdbId(tmdbKey, imdb)
            if (tmdbMatch != null) {
                return ContentIdentityMatcher.merge(tmdbMatch, item).copy(
                    id = item.id,
                    sourceId = item.sourceId,
                    sourceName = item.sourceName,
                    category = item.category,
                )
            }
        }
        val tmdbId = item.tmdbId
        if (tmdbId != null && tmdbId > 0 && imdb == null) {
            val ext = TmdbCatalogClient.fetchExternalIds(tmdbKey, tmdbId, item.contentType)
            if (ext?.imdbId != null) {
                return item.copy(imdbId = ext.imdbId)
            }
        }
        return item
    }

    internal fun parseIndexerResponse(rawJson: String, category: String): Pair<List<StreamContent>, Boolean> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList<StreamContent>() to false
        val arr = root.optJSONArray("results") ?: root.optJSONArray("items") ?: return emptyList<StreamContent>() to false
        val hasNext = root.optBoolean("has_next", false) || root.optBoolean("hasNext", false)
        val items = mutableListOf<StreamContent>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            parseJsonObjectToRecord(obj)?.let { items.add(it.toStreamContent(category)) }
        }
        return items to hasNext
    }

    internal fun parseSingleIndexerRecord(rawJson: String, category: String): StreamContent? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        return parseJsonObjectToRecord(root)?.toStreamContent(category)
    }

    private fun parseJsonObjectToRecord(obj: JSONObject): ImdbTitleRecord? {
        val imdbId = ImdbIdParser.normalize(obj.optString("tconst").ifBlank { obj.optString("imdb_id") })
            ?: return null
        val title = obj.optString("primaryTitle").ifBlank { obj.optString("title") }.trim()
        if (title.isEmpty()) return null
        val rawType = obj.optString("titleType").ifBlank { obj.optString("type") }.lowercase()
        val contentType = when {
            rawType.contains("series") || rawType == "tv" -> ContentType.SERIES
            rawType.contains("episode") -> ContentType.EPISODE
            else -> ContentType.MOVIE
        }
        val year = obj.optInt("startYear", -1).takeIf { it > 1800 }
            ?: obj.optInt("year", -1).takeIf { it > 1800 }
        val runtime = obj.optInt("runtimeMinutes", -1).takeIf { it > 0 }
        val rating = obj.optDouble("averageRating", 0.0).takeIf { it > 0.0 }
        val votes = obj.optInt("numVotes", -1).takeIf { it > 0 }
        val tmdbId = obj.optInt("tmdb_id", -1).takeIf { it > 0 }
        val genresArr = obj.optJSONArray("genres")
        val genres = if (genresArr != null) {
            buildList {
                for (i in 0 until genresArr.length()) {
                    genresArr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                }
            }
        } else {
            obj.optString("genres").split(',').map { it.trim() }.filter { it.isNotEmpty() }
        }
        return ImdbTitleRecord(
            imdbId = imdbId,
            primaryTitle = title,
            originalTitle = obj.optString("originalTitle").takeIf { it.isNotBlank() },
            contentType = contentType,
            releaseYear = year,
            runtimeMinutes = runtime,
            genres = genres,
            averageRating = rating,
            numVotes = votes,
            tmdbId = tmdbId,
        )
    }

    private suspend fun getJson(urlString: String): Pair<String?, String?> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "StreamFlow/1.0")
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext null to "IMDb indexer returned HTTP $code"
            }
            val body = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
            body to null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null to "IMDb indexer unavailable (${e.javaClass.simpleName})"
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val MAX_CACHE_ENTRIES = 128
    }
}
