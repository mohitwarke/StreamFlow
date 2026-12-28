package com.streamflow.app.playback

import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Unified candidate scoring with Multi-Audio preference followed by 4K > 1080p > 720p > SD.
 */
object StreamScoring {
    private val MULTI_AUDIO_REGEX = Regex(
        """\b(multi[-_\s]?audio|dual[-_\s]?audio|dual|multi|multi[-_\s]?lang|multi[-_\s]?dub)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val MULTI_LANG_PAIR_REGEX = Regex(
        """\b(hin|hindi|eng|english|tam|tamil|tel|telugu|mal|malayalam|kan|kannada|jpn|japanese|kor|korean|spa|spanish|fre|french|ger|german|en|hi)\s*[+/|,&]\s*(hin|hindi|eng|english|tam|tamil|tel|telugu|mal|malayalam|kan|kannada|jpn|japanese|kor|korean|spa|spanish|fre|french|ger|german|en|hi)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun detectMultiAudio(vararg texts: String?): Boolean {
        return texts.any { raw ->
            val t = raw?.trim().orEmpty()
            t.isNotEmpty() && (MULTI_AUDIO_REGEX.containsMatchIn(t) || MULTI_LANG_PAIR_REGEX.containsMatchIn(t))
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
        when {
            candidate.subtitleTracks.isNotEmpty() -> tags.add("CC (${candidate.subtitleTracks.size})")
            Regex("""\b(esub|esubs|subtitles?|softsub)\b""", RegexOption.IGNORE_CASE).containsMatchIn(blob) -> tags.add("Subtitles")
        }
        candidate.formatLabel?.takeIf { it.isNotBlank() }?.let(tags::add)
        return tags.distinct()
    }
}

/**
 * Lightweight HTTP reachability check + session health memory so auto-play skips dead 403/404 links.
 */
object SourceHealthProbe {
    private const val PROBE_TIMEOUT_MS = 2_000
    private const val MAX_PROBED_CANDIDATES = 8
    private const val FAILED_COOLDOWN_MS = 5 * 60_000L

    private val failedUrls = ConcurrentHashMap<String, Long>()
    private val healthyUrls = ConcurrentHashMap<String, Long>()

    fun markFailed(url: String) {
        healthyUrls.remove(url)
        failedUrls[url] = System.currentTimeMillis()
    }

    fun markHealthy(url: String) {
        failedUrls.remove(url)
        healthyUrls[url] = System.currentTimeMillis()
    }

    fun isKnownHealthy(url: String): Boolean {
        val ts = healthyUrls[url] ?: return false
        if (System.currentTimeMillis() - ts > FAILED_COOLDOWN_MS) {
            healthyUrls.remove(url)
            return false
        }
        return true
    }

    fun isRecentlyFailed(url: String): Boolean {
        val ts = failedUrls[url] ?: return false
        if (System.currentTimeMillis() - ts > FAILED_COOLDOWN_MS) {
            failedUrls.remove(url)
            return false
        }
        return true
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
            compareBy<ResolvedStreamCandidate> { isRecentlyFailed(it.url) }
                .thenByDescending { it.hasMultiAudio }
                .thenByDescending { it.priorityScore },
        )

        val headSlice = sorted.take(MAX_PROBED_CANDIDATES)
        val tailSlice = sorted.drop(MAX_PROBED_CANDIDATES)
        val semaphore = Semaphore(3)

        val probed = headSlice.map { candidate ->
            async {
                semaphore.withPermit {
                    candidate to probeSingle(candidate)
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

    private enum class ProbeStatus { ALIVE, UNKNOWN, DEAD }

    private suspend fun probeSingle(candidate: ResolvedStreamCandidate): ProbeStatus = withContext(Dispatchers.IO) {
        try {
            val headResult = executeProbe(candidate, method = "HEAD")
            when (headResult) {
                ProbeStatus.ALIVE -> {
                    markHealthy(candidate.url)
                    ProbeStatus.ALIVE
                }
                ProbeStatus.DEAD -> {
                    markFailed(candidate.url)
                    ProbeStatus.DEAD
                }
                ProbeStatus.UNKNOWN -> {
                    // Many streaming CDNs reject HEAD (405/501) but support 1-byte Range GET.
                    val rangeResult = executeProbe(candidate, method = "GET")
                    if (rangeResult == ProbeStatus.ALIVE) {
                        markHealthy(candidate.url)
                    } else if (rangeResult == ProbeStatus.DEAD) {
                        markFailed(candidate.url)
                    }
                    rangeResult
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ProbeStatus.UNKNOWN
        }
    }

    private fun executeProbe(candidate: ResolvedStreamCandidate, method: String): ProbeStatus {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(candidate.url).openConnection() as? HttpURLConnection) ?: return ProbeStatus.UNKNOWN
            conn.instanceFollowRedirects = true
            conn.connectTimeout = PROBE_TIMEOUT_MS
            conn.readTimeout = PROBE_TIMEOUT_MS
            conn.requestMethod = method
            if (method == "GET") {
                conn.setRequestProperty("Range", "bytes=0-1")
            }
            candidate.userAgent?.takeIf { it.isNotBlank() }?.let { conn.setRequestProperty("User-Agent", it) }
            candidate.refererUrl?.takeIf { it.isNotBlank() }?.let { conn.setRequestProperty("Referer", it) }
            candidate.originUrl?.takeIf { it.isNotBlank() }?.let { conn.setRequestProperty("Origin", it) }
            candidate.cookieHeader?.takeIf { it.isNotBlank() }?.let { conn.setRequestProperty("Cookie", it) }
            candidate.extraHeaders.forEach { (k, v) -> conn.setRequestProperty(k, v) }

            val code = conn.responseCode
            val contentType = conn.contentType?.lowercase().orEmpty()
            when {
                code in 200..299 || code == 304 -> {
                    if (contentType.contains("text/html")) ProbeStatus.DEAD else ProbeStatus.ALIVE
                }
                code == 405 || code == 501 -> ProbeStatus.UNKNOWN
                code == 401 || code == 403 || code == 404 || code == 410 || code >= 500 -> ProbeStatus.DEAD
                else -> ProbeStatus.UNKNOWN
            }
        } catch (_: Exception) {
            ProbeStatus.UNKNOWN
        } finally {
            conn?.disconnect()
        }
    }
}
