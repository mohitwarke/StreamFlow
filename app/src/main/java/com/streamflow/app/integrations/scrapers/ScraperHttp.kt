package com.streamflow.app.integrations.scrapers

import com.streamflow.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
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
    val text: String get() = String(body, Charsets.UTF_8)
    fun header(name: String): String = headers[name].orEmpty()
}

data class TmdbBrief(val title: String, val year: String, val imdbId: String)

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
            response.use { r ->
                val bytes = withContext(Dispatchers.IO) {
                    val source = r.body.source()
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    val stream = source.inputStream()
                    while (total < maxBytes) {
                        val n = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
                        if (n < 0) break
                        out.write(buf, 0, n)
                        total += n
                    }
                    out.toByteArray()
                }
                ScraperResponse(r.code, r.headers, bytes, r.request.url.toString())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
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

    // ---- TMDB via official api.themoviedb.org (shared + cached) -------------------------------

    private data class TmdbEntry(val at: Long, val data: JSONObject?)

    private val tmdbCache = ConcurrentHashMap<String, TmdbEntry>()
    private val tmdbLock = Mutex()

    suspend fun tmdbDetails(type: String, id: String): JSONObject? {
        val apiKey = tmdbApiKeyProvider().trim()
        if (apiKey.isEmpty()) return null
        val key = "$type:$id"
        tmdbCache[key]?.let { if (System.currentTimeMillis() - it.at < 600_000 && it.data != null) return it.data }
        return tmdbLock.withLock {
            tmdbCache[key]?.let { if (System.currentTimeMillis() - it.at < 600_000 && it.data != null) return@withLock it.data }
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
            if (data != null) tmdbCache[key] = TmdbEntry(System.currentTimeMillis(), data)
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

    // ---- anime detection (arm.haglund.dev), cached --------------------------------------------

    private val animeCache = ConcurrentHashMap<String, Boolean>()
    private val animeLocks = ConcurrentHashMap<String, Mutex>()

    suspend fun isAnimeTmdb(id: String, isMovie: Boolean): Boolean {
        val key = (if (isMovie) "movie:" else "tv:") + id
        animeCache[key]?.let { return it }
        return animeLocks.computeIfAbsent(key) { Mutex() }.withLock {
            animeCache[key]?.let { return@withLock it }
            val r = fetch(
                "https://arm.haglund.dev/api/v2/themoviedb?id=$id",
                timeoutMs = 3_000,
                maxBytes = 256 * 1024,
            )
            if (r == null || !r.ok) return@withLock false
            val v = runCatching {
                val entries = JSONArray(r.text)
                (0 until entries.length()).any { i ->
                    entries.optJSONObject(i)?.let { it.isNull("themoviedb-season") == isMovie } ?: false
                }
            }.getOrDefault(false)
            animeCache[key] = v
            v
        }
    }

    // ---- shared playability probe for direct MKV / MP4 links -----------------------------------

    private val probeCache = ConcurrentHashMap<String, Pair<Long, Boolean>>()

    suspend fun isVideo(url: String, headers: Map<String, String> = emptyMap(), timeoutMs: Long = 7_000): Boolean {
        probeCache[url]?.let { if (System.currentTimeMillis() - it.first < 600_000) return it.second }
        val ok = isVideoUncached(url, headers, timeoutMs)
        if (ok) probeCache[url] = System.currentTimeMillis() to true
        return ok
    }

    private suspend fun isVideoUncached(url: String, headers: Map<String, String>, timeoutMs: Long): Boolean {
        val h = headers.toMutableMap().also { it["Range"] = "bytes=0-63" }
        val head = fetch(url, h, timeoutMs = timeoutMs, maxBytes = 64) ?: return false
        val ct = head.header("content-type")
        if (!head.ok || Regex("text/html|application/json", RegexOption.IGNORE_CASE).containsMatchIn(ct)) return false
        return looksLikeVideo(head.body, ct)
    }

    private fun looksLikeVideo(b: ByteArray, contentType: String): Boolean {
        val mkv = b.size >= 4 && b[0] == 0x1a.toByte() && b[1] == 0x45.toByte() && b[2] == 0xdf.toByte() && b[3] == 0xa3.toByte()
        val mp4 = b.size >= 8 && b[4] == 0x66.toByte() && b[5] == 0x74.toByte() && b[6] == 0x79.toByte() && b[7] == 0x70.toByte()
        return mkv || mp4 || contentType.startsWith("video/", ignoreCase = true)
    }

    companion object {
        const val SAFARI_UA =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15"

        val deadHosts = ConcurrentHashMap<String, Long>()

        fun hostOf(url: String): String = Regex("^https?://([^/]+)", RegexOption.IGNORE_CASE)
            .find(url)?.groupValues?.get(1).orEmpty()

        /**
         * Shared base OkHttp client: every derived client built with [OkHttpClient.newBuilder]
         * reuses the same connection pool and dispatcher, avoiding a thread/connection pool per caller.
         */
        val sharedBaseClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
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
