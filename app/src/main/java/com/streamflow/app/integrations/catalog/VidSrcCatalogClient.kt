package com.streamflow.app.integrations.catalog

import com.streamflow.app.integrations.core.ContentIdentityMatcher
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.providers.TmdbCatalogClient
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class VidSrcCatalogClient(
    private val tmdbApiKeyProvider: () -> String = { "" },
) : CatalogFeedProvider {

    override val providerId: String = "vidsrc"
    override val displayName: String = "VIDsrc"

    private val feedCache = object : LinkedHashMap<String, CatalogFeedResult>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CatalogFeedResult>?): Boolean {
            return size > MAX_CACHED_PAGES
        }
    }

    override suspend fun fetchFeed(feedType: CatalogFeedType, page: Int): CatalogFeedResult {
        val safePage = page.coerceAtLeast(1)
        val cacheKey = "${feedType.name}:$safePage"
        synchronized(feedCache) {
            feedCache[cacheKey]?.let { return it }
        }

        val url = buildFeedUrl(feedType, safePage)
        val (json, error) = getJson(url)
        if (json == null) {
            return CatalogFeedResult(
                items = emptyList(),
                page = safePage,
                hasNextPage = false,
                sourceId = providerId,
                errorMessage = error,
            )
        }

        val parsed = VidSrcJsonParser.parse(json, feedType, safePage)
        val enrichedItems = enrichWithTmdbIfConfigured(parsed.items)
        val finalResult = parsed.copy(items = enrichedItems)

        if (finalResult.items.isNotEmpty()) {
            synchronized(feedCache) {
                feedCache[cacheKey] = finalResult
            }
        }
        return finalResult
    }

    fun clearCache() {
        synchronized(feedCache) { feedCache.clear() }
    }

    internal fun buildFeedUrl(feedType: CatalogFeedType, page: Int): String {
        val safePage = page.coerceAtLeast(1)
        val basePath = when (feedType) {
            CatalogFeedType.LATEST_MOVIES -> "$BASE_URL/vapi/movie/new"
            CatalogFeedType.RECENTLY_ADDED_MOVIES -> "$BASE_URL/vapi/movie/add"
            CatalogFeedType.LATEST_TV -> "$BASE_URL/vapi/tv/new"
            CatalogFeedType.RECENTLY_ADDED_TV -> "$BASE_URL/vapi/tv/add"
            CatalogFeedType.LATEST_EPISODES -> "$BASE_URL/vapi/episode/latest"
        }
        return if (safePage == 1) basePath else "$basePath/$safePage"
    }

    private suspend fun enrichWithTmdbIfConfigured(items: List<StreamContent>): List<StreamContent> {
        val apiKey = tmdbApiKeyProvider().trim()
        if (apiKey.isEmpty() || items.isEmpty()) return items

        // Cap per-page TMDB enrichment to keep startup fast and RAM bounded on 2 GB TVs.
        val enriched = mutableListOf<StreamContent>()
        for ((index, item) in items.withIndex()) {
            if (index >= MAX_TMDB_ENRICH_PER_PAGE) {
                enriched.add(item)
                continue
            }
            val tmdbMatch = when {
                item.tmdbId != null && item.tmdbId > 0 -> {
                    val details = if (item.contentType == ContentType.MOVIE) {
                        TmdbCatalogClient.fetchMovieDetails(apiKey, item.tmdbId)
                    } else {
                        TmdbCatalogClient.fetchTvDetails(apiKey, item.tmdbId)
                    }
                    details?.let {
                        StreamContent(
                            id = item.id,
                            title = it.title,
                            posterUrl = it.posterUrl,
                            backdropUrl = it.backdropUrl,
                            description = it.overview ?: item.description,
                            contentType = item.contentType,
                            sourceId = item.sourceId,
                            sourceName = item.sourceName,
                            category = item.category,
                            releaseYear = it.releaseYear,
                            rating = it.voteAverage,
                            tmdbId = it.tmdbId,
                            imdbId = item.imdbId ?: it.imdbId,
                            seasonNumber = item.seasonNumber,
                            episodeNumber = item.episodeNumber,
                            runtimeMinutes = it.runtimeMinutes,
                            genres = it.genres,
                        )
                    }
                }
                !item.imdbId.isNullOrBlank() -> TmdbCatalogClient.findByImdbId(apiKey, item.imdbId)
                else -> null
            }

            if (tmdbMatch != null) {
                enriched.add(
                    ContentIdentityMatcher.merge(tmdbMatch, item).copy(
                        id = item.id,
                        contentType = item.contentType,
                        sourceId = item.sourceId,
                        sourceName = item.sourceName,
                        category = item.category,
                        seasonNumber = item.seasonNumber,
                        episodeNumber = item.episodeNumber,
                    ),
                )
            } else {
                enriched.add(item)
            }
        }
        return enriched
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
                return@withContext null to "VidSrc feed returned HTTP $code"
            }
            val body = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
            body to null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null to "VidSrc feed unavailable (${e.javaClass.simpleName})"
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val BASE_URL = "https://vidsrc.mov"
        private const val MAX_CACHED_PAGES = 12
        private const val MAX_TMDB_ENRICH_PER_PAGE = 8
    }
}
