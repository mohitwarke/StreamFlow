package com.streamflow.app.playback

import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.integrations.scrapers.AudioKind
import com.streamflow.app.integrations.scrapers.ScraperHttp
import com.streamflow.app.integrations.scrapers.ScraperLanguage
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response

/**
 * Unified candidate scoring with Multi-Audio preference followed by 4K > 1080p > 720p > SD.
 */
object StreamScoring {
    fun detectMultiAudio(vararg texts: String?): Boolean {
        return texts.any { raw ->
            val t = raw?.trim().orEmpty()
            if (t.isEmpty()) return@any false
            val info = ScraperLanguage.detect(t)
            info.kind == AudioKind.DUAL ||
                info.kind == AudioKind.MULTI ||
                info.languages.size >= 2
        }
    }

    fun score(qualityLabel: String?, format: StreamFormat, hasMultiAudio: Boolean): Int {
        val multiAudioBonus = if (hasMultiAudio) 100 else 0
        val qualityScore = when (qualityLabel?.uppercase()) {
            "4K", "2160P", "UHD" -> 60
            "1440P", "2K" -> 52
            "1080P", "FHD", "FULL HD" -> 45
            "720P", "HD" -> 32
            "480P", "SD" -> 18
            "360P" -> 8
            else -> 15
        }
        val formatScore = when (format) {
            StreamFormat.HLS -> 15
            StreamFormat.DASH -> 14
            StreamFormat.MP4 -> 12
            StreamFormat.WEBM -> 10
            StreamFormat.MKV -> 8
            else -> 0
        }
        return multiAudioBonus + qualityScore + formatScore
    }

    /** Extracts scannable capability tags (video HDR/codec, audio, subtitles) for source pickers. */
    fun capabilityTags(candidate: ResolvedStreamCandidate): List<String> {
        val blob = listOfNotNull(candidate.title, candidate.subtitle, candidate.language, candidate.url)
            .joinToString(" ")
        val tags = mutableListOf<String>()
        if (candidate.hasMultiAudio) tags.add("Multi-Audio")
        candidate.qualityLabel?.takeIf { it.isNotBlank() }?.let(tags::add)
        when {
            Regex("""\b(dolby[\s._-]?vision|dovi|\bdv\b)\b""", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> tags.add("Dolby Vision")
            Regex("""\bhdr10\+?\b|\bhdr\b""", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> tags.add("HDR")
        }
        when {
            Regex("""\b(hevc|x265|h\.?265)\b""", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> tags.add("HEVC")
            Regex("""\b(x264|h\.?264|avc)\b""", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> tags.add("H.264")
            Regex("""\bav1\b""", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> tags.add("AV1")
        }
        when {
            Regex("""\b(atmos|truehd)\b""", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> tags.add("Atmos")
            Regex("""\b(5\.1|ddp?5\.1|eac3|ac3)\b""", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> tags.add("5.1")
        }
        val ccCount = if (candidate.subtitleCount > 0) {
            candidate.subtitleCount
        } else if (candidate.subtitleTracks.isNotEmpty()) {
            candidate.subtitleTracks.size
        } else {
            0
        }
        if (ccCount > 0) {
            tags.add("CC ($ccCount)")
        }
        if (Regex("""\b(esub|esubs|subtitles?|softsub)\b""", RegexOption.IGNORE_CASE).containsMatchIn(blob)) {
            tags.add("Subtitles")
        }
        candidate.formatLabel?.takeIf { it.isNotBlank() }?.let(tags::add)
        return tags.distinct()
    }
}

/**
 * Lightweight, cancellable OkHttp reachability check + bounded session health memory.
 * - Falls back HEAD -> Range GET on 401/403/405/501 (CDNs often block HEAD with 403).
 * - Keeps 404/410 directly DEAD (avoids double latency on genuinely deleted links).
 * - Treats 429/5xx as transient UNKNOWN rather than permanently dead.
 * - Uses isKnownHealthy() to skip redundant re-probes on verified URLs.
 */
object SourceHealthProbe {
    private const val PROBE_TIMEOUT_MS = 2_000L
    private const val MAX_PROBED_CANDIDATES = 8
    private const val FAILED_COOLDOWN_MS = 5 * 60_000L
    private const val MAX_HEALTH_ENTRIES = 128

    private val probeClient by lazy {
        ScraperHttp.sharedBaseClient.newBuilder()
            .connectTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(PROBE_TIMEOUT_MS + 500L, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val failedUrls = ConcurrentHashMap<String, Long>()
    private val healthyUrls = ConcurrentHashMap<String, Long>()

    private fun pruneIfLarge(map: ConcurrentHashMap<String, Long>, nowMs: Long) {
        if (map.size <= MAX_HEALTH_ENTRIES) return
        map.entries.removeIf { nowMs - it.value > FAILED_COOLDOWN_MS }
        if (map.size > MAX_HEALTH_ENTRIES) {
            val overflow = map.size - MAX_HEALTH_ENTRIES
            map.entries.sortedBy { it.value }.take(overflow).forEach { map.remove(it.key) }
        }
    }

    private fun cacheKey(candidate: ResolvedStreamCandidate): String = cacheKey(
        url = candidate.url,
        referer = candidate.refererUrl,
        cookie = candidate.cookieHeader,
        extraHeaders = candidate.extraHeaders,
        userAgent = candidate.userAgent,
        origin = candidate.originUrl,
    )

    private fun cacheKey(
        url: String,
        referer: String? = null,
        cookie: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        userAgent: String? = null,
        origin: String? = null,
    ): String {
        val hasHeaders = !referer.isNullOrBlank() || !cookie.isNullOrBlank() ||
            !userAgent.isNullOrBlank() || !origin.isNullOrBlank() || extraHeaders.isNotEmpty()
        if (!hasHeaders) return url
        val sig = buildString {
            append(referer.orEmpty()); append('|')
            append(origin.orEmpty()); append('|')
            append(userAgent.orEmpty()); append('|')
            append(cookie.orEmpty()); append('|')
            extraHeaders.entries.sortedBy { it.key.lowercase() }.forEach { append(it.key.lowercase()); append('='); append(it.value); append(';') }
        }.hashCode()
        return "$url#$sig"
    }

    private fun cacheKey(url: String, headers: Map<String, String>): String {
        if (headers.isEmpty()) return url
        var referer: String? = null
        var cookie: String? = null
        var origin: String? = null
        var userAgent: String? = null
        val extra = LinkedHashMap<String, String>()
        for ((k, v) in headers) {
            when {
                k.equals("Referer", ignoreCase = true) -> referer = v
                k.equals("Cookie", ignoreCase = true) -> cookie = v
                k.equals("Origin", ignoreCase = true) -> origin = v
                k.equals("User-Agent", ignoreCase = true) -> userAgent = v
                else -> extra[k] = v
            }
        }
        return cacheKey(
            url = url,
            referer = referer,
            cookie = cookie,
            extraHeaders = extra,
            userAgent = userAgent,
            origin = origin,
        )
    }

    fun markFailed(url: String) = markFailedKey(url)

    fun markFailed(url: String, headers: Map<String, String>) = markFailedKey(cacheKey(url, headers))

    fun markFailed(candidate: ResolvedStreamCandidate) = markFailedKey(cacheKey(candidate))

    private fun markFailedKey(key: String) {
        val now = System.currentTimeMillis()
        healthyUrls.remove(key)
        failedUrls[key] = now
        pruneIfLarge(failedUrls, now)
    }

    fun markHealthy(url: String) = markHealthyKey(url)

    fun markHealthy(url: String, headers: Map<String, String>) = markHealthyKey(cacheKey(url, headers))

    fun markHealthy(candidate: ResolvedStreamCandidate) = markHealthyKey(cacheKey(candidate))

    private fun markHealthyKey(key: String) {
        val now = System.currentTimeMillis()
        failedUrls.remove(key)
        healthyUrls[key] = now
        pruneIfLarge(healthyUrls, now)
    }

    fun isKnownHealthy(candidate: ResolvedStreamCandidate): Boolean =
        isKnownHealthy(cacheKey(candidate))

    fun isKnownHealthy(url: String, headers: Map<String, String>): Boolean =
        isKnownHealthy(cacheKey(url, headers))

    fun isKnownHealthy(url: String): Boolean {
        val ts = healthyUrls[url] ?: return false
        if (System.currentTimeMillis() - ts > FAILED_COOLDOWN_MS) {
            healthyUrls.remove(url)
            return false
        }
        return true
    }

    fun isRecentlyFailed(candidate: ResolvedStreamCandidate): Boolean =
        isRecentlyFailed(cacheKey(candidate))

    fun isRecentlyFailed(url: String, headers: Map<String, String>): Boolean =
        isRecentlyFailed(cacheKey(url, headers))

    fun isRecentlyFailed(url: String): Boolean {
        val ts = failedUrls[url] ?: return false
        if (System.currentTimeMillis() - ts > FAILED_COOLDOWN_MS) {
            failedUrls.remove(url)
            return false
        }
        return true
    }

    /** Clears transient probe cache so a manual source refresh retries previously failed links. */
    fun clearAll() {
        failedUrls.clear()
        healthyUrls.clear()
    }

    /**
     * Quick reachability check for a single saved stream URL (e.g., resuming from Continue Watching).
     * Returns false when confirmed dead/expired (401/403/404/410/HTML); returns true when alive or
     * transiently unknown so playback can still attempt it with live failover attached.
     */
    suspend fun isUrlReachable(url: String): Boolean {
        if (url.isBlank()) return false
        if (isKnownHealthy(url)) return true
        if (isRecentlyFailed(url)) return false
        val status = probeSingle(
            ResolvedStreamCandidate(
                id = "resume-probe",
                sourceId = "resume-probe",
                sourceName = "Resume",
                title = "",
                url = url,
            ),
        )
        return status != ProbeStatus.DEAD
    }

    /**
     * Reorders [candidates] so verified reachable streams come first (preserving rank order),
     * skipping confirmed dead links unless nothing else is reachable.
     */
    suspend fun filterAndOrderPlayable(
        candidates: List<ResolvedStreamCandidate>,
    ): List<ResolvedStreamCandidate> = coroutineScope {
        if (candidates.isEmpty()) return@coroutineScope emptyList()

        val sorted = candidates.sortedWith(
            compareBy<ResolvedStreamCandidate> { isRecentlyFailed(it) }
                .thenByDescending { it.hasMultiAudio }
                .thenByDescending { it.priorityScore },
        )

        val headSlice = sorted.take(MAX_PROBED_CANDIDATES)
        val tailSlice = sorted.drop(MAX_PROBED_CANDIDATES)
        val semaphore = Semaphore(3)

        val probed = headSlice.map { candidate ->
            async {
                when {
                    isKnownHealthy(candidate) -> candidate to ProbeStatus.ALIVE
                    isRecentlyFailed(candidate) -> candidate to ProbeStatus.DEAD
                    else -> semaphore.withPermit { candidate to probeSingle(candidate) }
                }
            }
        }.awaitAll()

        val alive = probed.filter { it.second == ProbeStatus.ALIVE }.map { it.first }
        val unknown = probed.filter { it.second == ProbeStatus.UNKNOWN }.map { it.first }
        val dead = probed.filter { it.second == ProbeStatus.DEAD }.map { it.first }

        // Keep confirmed dead entries only at the very end in case everything failed probe.
        val prioritized = alive + unknown + tailSlice
        prioritized.ifEmpty { dead }
    }

    private enum class ProbeStatus { ALIVE, UNKNOWN, DEAD, RETRY_WITH_GET }

    private suspend fun probeSingle(candidate: ResolvedStreamCandidate): ProbeStatus = withContext(Dispatchers.IO) {
        try {
            val headResult = executeProbe(candidate, method = "HEAD")
            when (headResult) {
                ProbeStatus.ALIVE -> {
                    markHealthy(candidate)
                    ProbeStatus.ALIVE
                }
                ProbeStatus.DEAD -> {
                    markFailed(candidate)
                    ProbeStatus.DEAD
                }
                ProbeStatus.RETRY_WITH_GET -> {
                    val rangeResult = executeProbe(candidate, method = "GET")
                    if (rangeResult == ProbeStatus.ALIVE) {
                        markHealthy(candidate)
                    } else if (rangeResult == ProbeStatus.DEAD) {
                        markFailed(candidate)
                    }
                    if (rangeResult == ProbeStatus.RETRY_WITH_GET) ProbeStatus.UNKNOWN else rangeResult
                }
                ProbeStatus.UNKNOWN -> ProbeStatus.UNKNOWN
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ProbeStatus.UNKNOWN
        }
    }

    private suspend fun executeProbe(candidate: ResolvedStreamCandidate, method: String): ProbeStatus =
        suspendCancellableCoroutine { cont ->
            val reqBuilder = try {
                Request.Builder().url(candidate.url)
            } catch (_: Exception) {
                cont.resume(ProbeStatus.DEAD)
                return@suspendCancellableCoroutine
            }
            if (method == "HEAD") {
                reqBuilder.head()
            } else {
                reqBuilder.get().header("Range", "bytes=0-1")
            }
            candidate.userAgent?.takeIf { it.isNotBlank() }?.let { reqBuilder.header("User-Agent", it) }
            candidate.refererUrl?.takeIf { it.isNotBlank() }?.let { reqBuilder.header("Referer", it) }
            candidate.originUrl?.takeIf { it.isNotBlank() }?.let { reqBuilder.header("Origin", it) }
            candidate.cookieHeader?.takeIf { it.isNotBlank() }?.let { reqBuilder.header("Cookie", it) }
            candidate.extraHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }

            val call = probeClient.newCall(reqBuilder.build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!cont.isCompleted) cont.resume(ProbeStatus.UNKNOWN)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        val code = res.code
                        val contentType = res.header("Content-Type")?.lowercase().orEmpty()
                        val status = when {
                            code in 200..299 || code == 304 -> {
                                if (contentType.contains("text/html")) ProbeStatus.DEAD else ProbeStatus.ALIVE
                            }
                            code == 404 || code == 410 -> ProbeStatus.DEAD
                            method == "HEAD" && (code == 401 || code == 403 || code == 405 || code == 501) ->
                                ProbeStatus.RETRY_WITH_GET
                            code == 401 || code == 403 -> ProbeStatus.DEAD
                            // 429 / 5xx are transient — do not permanently poison the URL.
                            code == 429 || code >= 500 -> ProbeStatus.UNKNOWN
                            else -> ProbeStatus.UNKNOWN
                        }
                        if (!cont.isCompleted) cont.resume(status)
                    }
                }
            })
        }
}
