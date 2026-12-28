package com.streamflow.app.integrations.addons

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.ImdbIdParser
import com.streamflow.app.integrations.core.StreamContent
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lightweight, memory-bounded HTTP client for user-supplied Stremio-compatible addons.
 * Zero extra dependencies (HttpURLConnection + org.json), safe for 2 GB RAM Android 9 TVs.
 */
class StremioAddonClient {

    private val manifestCache = object : LinkedHashMap<String, AddonManifest>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AddonManifest>?): Boolean {
            return size > MAX_MANIFEST_CACHE
        }
    }

    suspend fun fetchManifest(rawManifestUrl: String, forceRefresh: Boolean = false): Result<AddonManifest> {
        val normalized = AddonJsonParser.normalizeManifestUrl(rawManifestUrl)
            ?: return Result.failure(IllegalArgumentException("Enter a valid http:// or https:// addon manifest URL."))

        if (!forceRefresh) {
            synchronized(manifestCache) {
                manifestCache[normalized]?.let { return Result.success(it) }
            }
        }

        val (body, error) = getBounded(normalized)
        if (body == null) {
            return Result.failure(IllegalStateException(error ?: "Unable to fetch addon manifest"))
        }
        val manifest = AddonJsonParser.parseManifest(body, normalized)
            ?: return Result.failure(IllegalArgumentException("URL did not return a valid Stremio addon manifest.json."))

        synchronized(manifestCache) {
            manifestCache[normalized] = manifest
        }
        return Result.success(manifest)
    }

    suspend fun fetchCatalog(
        manifest: AddonManifest,
        descriptor: AddonCatalogDescriptor,
    ): List<StreamContent> {
        if (!manifest.supportsCatalog) return emptyList()
        val encodedType = URLEncoder.encode(descriptor.type, "UTF-8")
        val encodedId = URLEncoder.encode(descriptor.id, "UTF-8")
        val url = "${manifest.baseUrl}/catalog/$encodedType/$encodedId.json"
        val (body, _) = getBounded(url)
        if (body == null) return emptyList()
        return AddonJsonParser.parseCatalogResponse(
            rawJson = body,
            addonId = manifest.id,
            addonName = manifest.name,
            category = "${manifest.name} · ${descriptor.name}",
        )
    }

    suspend fun fetchStreams(
        manifest: AddonManifest,
        content: StreamContent,
        season: Int = 1,
        episode: Int = 1,
    ): List<ResolvedStreamCandidate> {
        if (!manifest.supportsStream) return emptyList()
        val isSeries = content.contentType == ContentType.SERIES || content.contentType == ContentType.EPISODE
        if (!manifest.supportsContentType(isSeries)) return emptyList()

        val mediaTypeSegment = if (isSeries) "series" else "movie"
        val lookupId = buildLookupId(manifest, content, isSeries, season, episode) ?: return emptyList()
        val url = "${manifest.baseUrl}/stream/$mediaTypeSegment/$lookupId.json"
        val (body, _) = getBounded(url)
        if (body == null) return emptyList()
        return AddonJsonParser.parseStreamResponse(body, manifest.id, manifest.name)
    }

    internal fun buildLookupId(
        manifest: AddonManifest,
        content: StreamContent,
        isSeries: Boolean,
        season: Int,
        episode: Int,
    ): String? {
        val imdb = ImdbIdParser.normalize(content.imdbId)
        val tmdb = content.tmdbId?.takeIf { it > 0 }
        val baseId = when {
            imdb != null && manifest.supportsPrefix("tt") -> imdb
            tmdb != null && manifest.supportsPrefix("tmdb:") -> "tmdb:$tmdb"
            imdb != null -> imdb
            tmdb != null -> "tmdb:$tmdb"
            else -> return null
        }
        return if (isSeries) {
            "$baseId:${season.coerceAtLeast(1)}:${episode.coerceAtLeast(1)}"
        } else {
            baseId
        }
    }

    private suspend fun getBounded(urlString: String): Pair<String?, String?> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "StreamFlow/1.0")
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext null to "Addon returned HTTP $code"
            }
            val sb = StringBuilder()
            BufferedReader(InputStreamReader(connection.inputStream)).use { reader ->
                val buffer = CharArray(4096)
                var total = 0
                while (total < MAX_RESPONSE_CHARS) {
                    val count = reader.read(buffer)
                    if (count <= 0) break
                    val take = minOf(count, MAX_RESPONSE_CHARS - total)
                    sb.append(buffer, 0, take)
                    total += take
                }
            }
            sb.toString() to null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null to "Addon unreachable (${e.javaClass.simpleName})"
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 6_000
        private const val READ_TIMEOUT_MS = 8_000
        private const val MAX_RESPONSE_CHARS = 512_000
        private const val MAX_MANIFEST_CACHE = 24
    }
}
