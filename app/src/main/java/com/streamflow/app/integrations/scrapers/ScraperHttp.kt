package com.streamflow.app.integrations.scrapers

import com.streamflow.app.BuildConfig
import com.streamflow.app.playback.SourceHealthProbe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A fully / partially read HTTP answer. [body] holds at most the requested number of bytes. */
class ScraperResponse(val code: Int, val headers: Headers, val body: ByteArray, val finalUrl: String = "") {
    val ok: Boolean get() = code in 200..299

    /** Decoded lazily once so repeated reads of the same page do not reallocate a full copy. */
    val text: String by lazy(LazyThreadSafetyMode.NONE) { String(body, Charsets.UTF_8) }

    fun header(name: String): String = headers[name].orEmpty()
}

data class TmdbBrief(val title: String, val year: String, val imdbId: String)

/** Per-resolution coroutine context element tracking transient HTTP/network failures for typed outcomes. */
class ScrapeErrorTracker : AbstractCoroutineContextElement(ScrapeErrorTracker) {
    companion object Key : CoroutineContext.Key<ScrapeErrorTracker>

    @Volatile var lastTransientHttpCode: Int? = null
    @Volatile var lastNetworkError: String? = null
}

/**
 * Shared HTTP layer for the native scrapers (adapted from upstream GPLv3 code; see THIRD_PARTY_NOTICES.md).
 * Every response is bounded by [maxBytes] and every call carries its own timeout, which keeps
 * 2 GB RAM Android TV devices safe from large downloads.
 */
class ScraperHttp(baseClient: OkHttpClient = defaultClient()) {

    private val client: OkHttpClient = baseClient.newBuilder()
        .cache(null)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .also { it.interceptors().clear() }
        .build()

    suspend fun fetch(
        url: String,
        headers: Map<String, String> = emptyMap(),
        method: String = "GET",
        body: String? = null,
        timeoutMs: Long = 10_000,
        maxBytes: Int = 4 * 1024 * 1024,
    ): ScraperResponse? {
        return try {
            val builder = Request.Builder().url(url)
            headers.forEach { (k, v) -> builder.header(k, v) }
            when (method.uppercase()) {
                "POST", "PUT", "PATCH" -> {
                    val ct = headers.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
                    val requestBody = (body ?: "").toRequestBody(ct?.toMediaTypeOrNull())
                    when (method.uppercase()) {
                        "PUT" -> builder.put(requestBody)
                        "PATCH" -> builder.patch(requestBody)
                        else -> builder.post(requestBody)
                    }
                }
                "DELETE" -> builder.delete()
                else -> builder.get()
            }
            val call = client.newCall(builder.build())
            call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
            val response = call.await()
            val tracker = coroutineContext[ScrapeErrorTracker]
            @OptIn(InternalCoroutinesApi::class)
            val cancelHandle = coroutineContext[Job]?.invokeOnCompletion(
                onCancelling = true,
                invokeImmediately = true,
            ) { cause ->
                if (cause != null) runCatching { call.cancel() }
            }
            try {
                response.use { r ->
                    if (r.code == 429 || r.code >= 500) {
                        tracker?.lastTransientHttpCode = r.code
                    }
                    val bytes = runInterruptible(Dispatchers.IO) {
                        val source = r.body.source()
                        val buffer = okio.Buffer()
                        var total = 0L
                        val limit = maxBytes.toLong()
                        while (total < limit) {
                            val read = source.read(buffer, minOf(8192L, limit - total))
                            if (read < 0L) break
                            total += read
                        }
                        buffer.readByteArray()
                    }
                    ScraperResponse(r.code, r.headers, bytes, r.request.url.toString())
                }
            } finally {
                cancelHandle?.dispose()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            coroutineContext[ScrapeErrorTracker]?.lastNetworkError = e.message ?: e.javaClass.simpleName
            null
        }
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { cancel() } }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
    }

    suspend fun json(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = 10_000,
    ): JSONObject? {
        val r = fetch(url, headers, timeoutMs = timeoutMs) ?: return null
        if (!r.ok) return null
        return runCatching { JSONObject(r.text) }.getOrNull()
    }

    // ---- TMDB via official api.themoviedb.org (striped single-flight + bounded LRU + negative cache) ----

    private data class TmdbEntry(val expiresAt: Long, val data: JSONObject?)
    private data class AnimeEntry(val expiresAt: Long, val isAnime: Boolean)
    private data class ProbeEntry(val expiresAt: Long, val ok: Boolean)
    enum class VideoProbeOutcome { ALIVE, DEAD, TRANSIENT }

    // Fixed striped lock arrays eliminate unbounded lock-map growth and in-use mutex eviction races.
    private val tmdbLockStripes = Array(LOCK_STRIPES) { Mutex() }
    private val animeLockStripes = Array(LOCK_STRIPES) { Mutex() }
    private fun lockFor(stripes: Array<Mutex>, key: String): Mutex =
        stripes[(key.hashCode() and 0x7fffffff) % stripes.size]

    private val tmdbCacheLock = Any()
    private val tmdbCache = object : LinkedHashMap<String, TmdbEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TmdbEntry>?): Boolean =
            size > MAX_TMDB_CACHE_ENTRIES
    }

    suspend fun tmdbDetails(type: String, id: String): JSONObject? {
        if (!TMDB_ID_REGEX.matches(id)) return null
        val apiKey = tmdbApiKeyProvider().trim()
        if (apiKey.isEmpty()) return null
        val key = "$type:$id"
        val now = System.currentTimeMillis()
        synchronized(tmdbCacheLock) {
            val cached = tmdbCache[key]
            if (cached != null && now < cached.expiresAt) return cached.data
            if (cached != null) tmdbCache.remove(key)
        }
        return lockFor(tmdbLockStripes, key).withLock {
            val nowLocked = System.currentTimeMillis()
            synchronized(tmdbCacheLock) {
                val cached = tmdbCache[key]
                if (cached != null && nowLocked < cached.expiresAt) return@withLock cached.data
            }
            val path = if (type == "movie") "movie" else "tv"
            val isBearer = apiKey.startsWith("eyJ") || apiKey.length > 40
            val url = if (isBearer) {
                "https://api.themoviedb.org/3/$path/$id?append_to_response=external_ids&language=en-US"
            } else {
                val encodedKey = java.net.URLEncoder.encode(apiKey, "UTF-8")
                "https://api.themoviedb.org/3/$path/$id?api_key=$encodedKey&append_to_response=external_ids&language=en-US"
            }
            val headers = buildMap {
                put("Accept", "application/json")
                put("User-Agent", "StreamFlow/1.0")
                if (isBearer) put("Authorization", "Bearer $apiKey")
            }
            var data: JSONObject? = null
            for (attempt in 0 until 2) {
                data = json(url, headers, timeoutMs = 6_000)
                if (data != null) break
            }
            val ttl = if (data != null) TMDB_POSITIVE_TTL_MS else TMDB_NEGATIVE_TTL_MS
            synchronized(tmdbCacheLock) {
                tmdbCache[key] = TmdbEntry(System.currentTimeMillis() + ttl, data)
            }
            data
        }
    }

    suspend fun tmdbBrief(type: String, id: String): TmdbBrief {
        val d = tmdbDetails(type, id) ?: return TmdbBrief("", "", "")
        val title = d.str("title") ?: d.str("name") ?: ""
        val date = d.str("release_date") ?: d.str("first_air_date") ?: ""
        val imdb = d.optJSONObject("external_ids")?.str("imdb_id") ?: d.str("imdb_id") ?: ""
        return TmdbBrief(title, date.take(4), imdb)
    }

    // ---- anime detection (arm.haglund.dev), bounded LRU + negative cache -------------------------

    private val animeCacheLock = Any()
    private val animeCache = object : LinkedHashMap<String, AnimeEntry>(96, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AnimeEntry>?): Boolean =
            size > MAX_ANIME_CACHE_ENTRIES
    }

    suspend fun isAnimeTmdb(id: String, isMovie: Boolean): Boolean =
        isAnimeTmdbOrNull(id, isMovie) == true

    /**
     * Returns `true` / `false` for confirmed anime / non-anime lookups, or `null` when
     * the lookup fails due to network error, timeout, or HTTP 429/5xx (never negative-cached).
     */
    suspend fun isAnimeTmdbOrNull(id: String, isMovie: Boolean): Boolean? {
        if (!TMDB_ID_REGEX.matches(id)) return false
        val key = (if (isMovie) "movie:" else "tv:") + id
        val now = System.currentTimeMillis()
        synchronized(animeCacheLock) {
            val cached = animeCache[key]
            if (cached != null && now < cached.expiresAt) return cached.isAnime
            if (cached != null) animeCache.remove(key)
        }
        return lockFor(animeLockStripes, key).withLock {
            val nowLocked = System.currentTimeMillis()
            synchronized(animeCacheLock) {
                val cached = animeCache[key]
                if (cached != null && nowLocked < cached.expiresAt) return@withLock cached.isAnime
            }
            val r = fetch(
                "https://arm.haglund.dev/api/v2/themoviedb?id=$id",
                timeoutMs = 3_000,
                maxBytes = 256 * 1024,
            )
            if (r == null) return@withLock null
            if (r.code == 404) {
                synchronized(animeCacheLock) {
                    animeCache[key] = AnimeEntry(System.currentTimeMillis() + ANIME_NEGATIVE_TTL_MS, false)
                }
                return@withLock false
            }
            if (!r.ok) return@withLock null
            val v = runCatching {
                val entries = JSONArray(r.text)
                (0 until entries.length()).any { i ->
                    entries.optJSONObject(i)?.let { it.isNull("themoviedb-season") == isMovie } ?: false
                }
            }.getOrNull() ?: return@withLock null
            synchronized(animeCacheLock) {
                animeCache[key] = AnimeEntry(System.currentTimeMillis() + ANIME_POSITIVE_TTL_MS, v)
            }
            v
        }
    }

    // ---- shared format-aware playability probe (HLS / DASH / MKV / MP4) --------------------------

    private val probeCacheLock = Any()
    private val probeCache = object : LinkedHashMap<String, ProbeEntry>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ProbeEntry>?): Boolean =
            size > MAX_PROBE_CACHE_ENTRIES
    }

    suspend fun isVideo(url: String, headers: Map<String, String> = emptyMap(), timeoutMs: Long = 7_000): Boolean =
        probeVideoStatus(url, headers, timeoutMs) == VideoProbeOutcome.ALIVE

    suspend fun probeVideoStatus(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = 7_000,
    ): VideoProbeOutcome {
        val host = hostOf(url)
        val now = System.currentTimeMillis()
        if (host.isNotBlank() && (deadHosts[host] ?: 0L) > now) return VideoProbeOutcome.DEAD
        if (SourceHealthProbe.isRecentlyFailed(url, headers)) return VideoProbeOutcome.DEAD
        if (SourceHealthProbe.isKnownHealthy(url, headers)) return VideoProbeOutcome.ALIVE
        val headerSig = if (headers.isEmpty()) 0 else headers.entries.sortedBy { it.key.lowercase() }
            .joinToString("|") { "${it.key.lowercase()}=${it.value}" }.hashCode()
        val cacheKey = "$url#$headerSig"
        synchronized(probeCacheLock) {
            val cached = probeCache[cacheKey]
            if (cached != null && now < cached.expiresAt) {
                return if (cached.ok) VideoProbeOutcome.ALIVE else VideoProbeOutcome.DEAD
            }
            if (cached != null) probeCache.remove(cacheKey)
        }
        val outcome = probeVideoUncached(url, headers, timeoutMs)
        when (outcome) {
            VideoProbeOutcome.ALIVE -> {
                synchronized(probeCacheLock) {
                    probeCache[cacheKey] = ProbeEntry(System.currentTimeMillis() + PROBE_POSITIVE_TTL_MS, true)
                }
                SourceHealthProbe.markHealthy(url, headers)
            }
            VideoProbeOutcome.DEAD -> {
                synchronized(probeCacheLock) {
                    probeCache[cacheKey] = ProbeEntry(System.currentTimeMillis() + PROBE_NEGATIVE_TTL_MS, false)
                }
                SourceHealthProbe.markFailed(url, headers)
            }
            // Never negatively cache transient 429/5xx or network timeouts.
            VideoProbeOutcome.TRANSIENT -> Unit
        }
        return outcome
    }

    private suspend fun probeVideoUncached(url: String, headers: Map<String, String>, timeoutMs: Long): VideoProbeOutcome {
        val h = headers.toMutableMap().also { it["Range"] = "bytes=0-127" }
        val head = fetch(url, h, timeoutMs = timeoutMs, maxBytes = 128) ?: return VideoProbeOutcome.TRANSIENT
        if (head.code == 429 || head.code >= 500) return VideoProbeOutcome.TRANSIENT
        if (head.code == 404 || head.code == 410) return VideoProbeOutcome.DEAD
        if (!head.ok) return VideoProbeOutcome.TRANSIENT
        val ct = head.header("content-type")
        if (Regex("text/html|application/json", RegexOption.IGNORE_CASE).containsMatchIn(ct)) {
            return VideoProbeOutcome.DEAD
        }
        return if (looksLikeVideoOrManifest(url, head.body, ct)) VideoProbeOutcome.ALIVE else VideoProbeOutcome.DEAD
    }

    private fun looksLikeVideoOrManifest(url: String, b: ByteArray, contentType: String): Boolean {
        val mkv = b.size >= 4 && b[0] == 0x1a.toByte() && b[1] == 0x45.toByte() && b[2] == 0xdf.toByte() && b[3] == 0xa3.toByte()
        val mp4 = b.size >= 8 && b[4] == 0x66.toByte() && b[5] == 0x74.toByte() && b[6] == 0x79.toByte() && b[7] == 0x70.toByte()
        val ct = contentType.lowercase()
        val lowerUrl = url.substringBefore('?').lowercase()
        val isManifestCt = ct.contains("mpegurl") || ct.contains("dash+xml") || ct.contains("x-mpegurl")
        val isManifestUrl = lowerUrl.endsWith(".m3u8") || lowerUrl.endsWith(".mpd")
        val textHead = if (!mkv && !mp4 && b.isNotEmpty()) String(b, 0, minOf(b.size, 32), Charsets.UTF_8).trimStart() else ""
        val isManifestBody = textHead.startsWith("#EXTM3U") || textHead.startsWith("<?xml") || textHead.startsWith("<MPD")
        return mkv || mp4 || ct.startsWith("video/") || isManifestCt || (isManifestUrl && isManifestBody)
    }

    companion object {
        const val SAFARI_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15"
        private const val LOCK_STRIPES = 16
        private val TMDB_ID_REGEX = Regex("^\\d+$")
        private const val MAX_TMDB_CACHE_ENTRIES = 64
        private const val TMDB_POSITIVE_TTL_MS = 10 * 60_000L
        private const val TMDB_NEGATIVE_TTL_MS = 60_000L
        private const val MAX_ANIME_CACHE_ENTRIES = 96
        private const val ANIME_POSITIVE_TTL_MS = 24 * 3_600_000L
        private const val ANIME_NEGATIVE_TTL_MS = 60_000L
        private const val MAX_PROBE_CACHE_ENTRIES = 128
        private const val PROBE_POSITIVE_TTL_MS = 10 * 60_000L
        private const val PROBE_NEGATIVE_TTL_MS = 60_000L

        val deadHosts = ConcurrentHashMap<String, Long>()

        fun hostOf(url: String): String = Regex("^https?://([^/]+)", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.get(1).orEmpty()

        /**
         * Shared base OkHttp client: every derived client built with [OkHttpClient.newBuilder]
         * reuses the same connection pool and dispatcher, avoiding a thread/connection pool per caller.
         */
        val sharedBaseClient: OkHttpClient by lazy {
            val dispatcher = Dispatcher().apply {
                maxRequests = 64
                maxRequestsPerHost = 12
            }
            OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        }

        fun defaultClient(): OkHttpClient = sharedBaseClient

        @Volatile
        var tmdbApiKeyProvider: () -> String = { BuildConfig.TMDB_API_KEY }

        val shared: ScraperHttp by lazy { ScraperHttp() }
    }
}
