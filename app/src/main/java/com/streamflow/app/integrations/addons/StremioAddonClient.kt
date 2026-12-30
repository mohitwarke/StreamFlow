package com.streamflow.app.integrations.addons

import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.ImdbIdParser
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.scrapers.ScraperHttp
import com.streamflow.app.playback.ProviderOutcome
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request

class AddonHttpException(val statusCode: Int, message: String) : IllegalStateException(message)

/**
 * Lightweight, cancellable OkHttp client for user-supplied Stremio-compatible addons.
 * Shares ScraperHttp's OkHttp connection pool and adds TTL eviction on manifest cache.
 */
class StremioAddonClient(
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    private data class CachedManifest(val manifest: AddonManifest, val expiresAtMs: Long)

    private data class BoundedResponse(
        val body: String? = null,
        val statusCode: Int? = null,
        val error: String? = null,
    )

    private val httpClient by lazy {
        ScraperHttp.sharedBaseClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val manifestCache = object : LinkedHashMap<String, CachedManifest>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedManifest>?): Boolean {
            return size > MAX_MANIFEST_CACHE
        }
    }

    private val manifestLockStripes = Array(8) { Mutex() }

    suspend fun fetchManifest(rawManifestUrl: String, forceRefresh: Boolean = false): Result<AddonManifest> {
        val normalized = AddonJsonParser.normalizeManifestUrl(rawManifestUrl)
            ?: return Result.failure(IllegalArgumentException("Enter a valid http:// or https:// addon manifest URL."))

        if (!forceRefresh) {
            synchronized(manifestCache) {
                val cached = manifestCache[normalized]
                if (cached != null && clock() < cached.expiresAtMs) {
                    return Result.success(cached.manifest)
                }
                if (cached != null) manifestCache.remove(normalized)
            }
        }

        val lock = manifestLockStripes[(normalized.hashCode() and 0x7fffffff) % manifestLockStripes.size]
        return lock.withLock {
            if (!forceRefresh) {
                synchronized(manifestCache) {
                    val cached = manifestCache[normalized]
                    if (cached != null && clock() < cached.expiresAtMs) {
                        return@withLock Result.success(cached.manifest)
                    }
                }
            }
            val res = getBounded(normalized)
            if (res.body == null) {
                val msg = res.error ?: "Unable to fetch addon manifest"
                val err = if (res.statusCode != null) AddonHttpException(res.statusCode, msg) else IllegalStateException(msg)
                return@withLock Result.failure(err)
            }
            val manifest = withContext(Dispatchers.Default) {
                AddonJsonParser.parseManifest(res.body, normalized)
            } ?: return@withLock Result.failure(IllegalArgumentException("URL did not return a valid Stremio addon manifest.json."))

            synchronized(manifestCache) {
                manifestCache[normalized] = CachedManifest(manifest, clock() + MANIFEST_TTL_MS)
            }
            Result.success(manifest)
        }
    }

    suspend fun fetchCatalog(
        manifest: AddonManifest,
        descriptor: AddonCatalogDescriptor,
    ): List<StreamContent> {
        if (!manifest.supportsCatalog) return emptyList()
        val encodedType = URLEncoder.encode(descriptor.type, "UTF-8")
        val encodedId = URLEncoder.encode(descriptor.id, "UTF-8")
        val url = "${manifest.baseUrl}/catalog/$encodedType/$encodedId.json"
        val res = getBounded(url)
        val body = res.body ?: return emptyList()
        return withContext(Dispatchers.Default) {
            AddonJsonParser.parseCatalogResponse(
                rawJson = body,
                addonId = manifest.id,
                addonName = manifest.name,
                category = "${manifest.name} · ${descriptor.name}",
            )
        }
    }

    suspend fun fetchStreams(
        manifest: AddonManifest,
        content: StreamContent,
        season: Int = 1,
        episode: Int = 1,
    ): List<ResolvedStreamCandidate> =
        (fetchStreamsOutcome(manifest, content, season, episode) as? ProviderOutcome.Success)?.candidates.orEmpty()

    suspend fun fetchStreamsOutcome(
        manifest: AddonManifest,
        content: StreamContent,
        season: Int = 1,
        episode: Int = 1,
    ): ProviderOutcome {
        if (!manifest.supportsStream) return ProviderOutcome.Skipped("addon-no-stream")
        val isSeries = content.contentType == ContentType.SERIES || content.contentType == ContentType.EPISODE
        if (!manifest.supportsContentType(isSeries)) return ProviderOutcome.Skipped("unsupported-type")

        val mediaTypeSegment = if (isSeries) "series" else "movie"
        val lookupId = buildLookupId(manifest, content, isSeries, season, episode)
            ?: return ProviderOutcome.Skipped("missing-id")
        val url = "${manifest.baseUrl}/stream/$mediaTypeSegment/$lookupId.json"
        val res = getBounded(url)
        if (res.statusCode != null) return ProviderOutcome.HttpError(res.statusCode, res.error)
        val body = res.body ?: return ProviderOutcome.NetworkError(res.error)
        val list = withContext(Dispatchers.Default) {
            AddonJsonParser.parseStreamResponse(body, manifest.id, manifest.name)
        }
        return if (list.isEmpty()) ProviderOutcome.Empty else ProviderOutcome.Success(list)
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

    private suspend fun getBounded(urlString: String): BoundedResponse {
        val request = try {
            Request.Builder()
                .url(urlString)
                .header("Accept", "application/json")
                .header("User-Agent", "StreamFlow/1.0")
                .build()
        } catch (e: Exception) {
            return BoundedResponse(error = "Invalid addon URL (${e.javaClass.simpleName})")
        }
        val call = httpClient.newCall(request)
        return try {
            val response = kotlinx.coroutines.suspendCancellableCoroutine<okhttp3.Response> { cont ->
                cont.invokeOnCancellation { runCatching { call.cancel() } }
                call.enqueue(object : okhttp3.Callback {
                    override fun onFailure(call: okhttp3.Call, e: IOException) {
                        if (cont.isActive) cont.resumeWith(Result.failure(e))
                    }

                    override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                        if (cont.isActive) cont.resumeWith(Result.success(response)) else response.close()
                    }
                })
            }
            response.use { res ->
                if (!res.isSuccessful) {
                    return BoundedResponse(
                        statusCode = res.code,
                        error = "Addon returned HTTP ${res.code}",
                    )
                }
                @OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)
                val cancelHandle = kotlin.coroutines.coroutineContext[Job]?.invokeOnCompletion(
                    onCancelling = true,
                    invokeImmediately = true,
                ) { cause ->
                    if (cause != null) runCatching { call.cancel() }
                }
                try {
                    val body = kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
                        val source = res.body.source()
                        val buffer = okio.Buffer()
                        var total = 0L
                        val limit = MAX_RESPONSE_BYTES.toLong()
                        while (total < limit) {
                            val read = source.read(buffer, minOf(4096L, limit - total))
                            if (read < 0L) break
                            total += read
                        }
                        // Decode straight from the bounded buffer (no intermediate ByteArray copy).
                        buffer.readUtf8()
                    }
                    BoundedResponse(body = body)
                } finally {
                    cancelHandle?.dispose()
                }
            }
        } catch (e: CancellationException) {
            runCatching { call.cancel() }
            throw e
        } catch (e: IOException) {
            coroutineContext.ensureActive()
            BoundedResponse(error = "Addon unreachable (${e.javaClass.simpleName})")
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            BoundedResponse(error = "Addon read error (${e.javaClass.simpleName})")
        }
    }

    fun clearManifestCache() {
        synchronized(manifestCache) {
            manifestCache.clear()
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 3_500L
        private const val READ_TIMEOUT_MS = 4_000L
        private const val CALL_TIMEOUT_MS = 6_000L
        private const val MANIFEST_TTL_MS = 15 * 60_000L
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private const val MAX_MANIFEST_CACHE = 24
    }
}
