// Adapted from upstream GPLv3 native scrapers (see THIRD_PARTY_NOTICES.md). Plain HTTP/JSON/HTML parsing only.
package com.streamflow.app.integrations.scrapers

import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * VidRock (vidrock.net): a TMDB-keyed JSON API (`/api/movie/{id}` and `/api/tv/{id}/{season}/{episode}`)
 * returns named server lanes with AES-256-GCM-encrypted HLS URLs. The URL is decrypted locally with the
 * client-side stream key; the resulting master/variants/segments need `Referer`/`Origin: https://vidrock.net`.
 * Plain HTTP + local crypto only: no browser, JS execution, external decrypt helper, login, or DRM bypass.
 */
class VidRockScraper(
    private val http: ScraperHttp,
    baseUrl: String = BASE_URL,
) : NativeScraper {
    override val id = "streamflow-vidrock"
    override val name = "StreamFlow · VidRock"
    override val description = "VidRock HLS (multi-server 1080p movies & TV)"
    override val budgetMs = 15_000L

    private val base = baseUrl.trimEnd('/')

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
        try {
            val result = withTimeoutOrNull(budgetMs - 1_000L) { run(req) }
            if (result == null) {
                markScrapeFailure("VidRock timed out", timeout = true)
                emptyList()
            } else {
                result
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    private suspend fun run(req: ScrapeRequest): List<ScraperResult> {
        if (!TMDB_ID_RX.matches(req.tmdbId)) return emptyList()
        val path = if (req.isMovie) {
            "/api/movie/${req.tmdbId}"
        } else {
            "/api/tv/${req.tmdbId}/${req.season.coerceAtLeast(1)}/${req.episode.coerceAtLeast(1)}"
        }
        val api = http.fetch("$base$path", PLAYBACK_HEADERS, timeoutMs = 8_000, maxBytes = 1024 * 1024) ?: return emptyList()
        if (!api.ok) return emptyList()
        val json = runCatching { JSONObject(api.text) }.getOrNull() ?: return emptyList()
        val errorVal = json.opt("error")
        if (errorVal != null && errorVal != JSONObject.NULL && errorVal != false && errorVal.toString().isNotBlank()) {
            return emptyList()
        }

        val lanes = ArrayList<Lane>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val laneKey = keys.next()
            val lane = json.optJSONObject(laneKey) ?: continue
            val encrypted = lane.str("url") ?: continue
            val url = decryptVidRockUrl(encrypted) ?: continue
            lanes += Lane(
                name = laneKey,
                url = url,
                language = lane.str("language"),
                type = lane.str("type")?.lowercase(Locale.US),
            )
        }
        if (lanes.isEmpty()) return emptyList()

        val displayTitle = req.title.trim().ifBlank {
            http.tmdbBrief(if (req.isMovie) "movie" else "tv", req.tmdbId).title
        }.ifBlank { "VidRock" }
        val episodeTag = if (req.isMovie) {
            ""
        } else {
            String.format(Locale.US, " S%02dE%02d", req.season.coerceAtLeast(1), req.episode.coerceAtLeast(1))
        }

        val resolved = parallelUntil(lanes, timeoutMs = 5_000L, maxConcurrency = 4) { lane ->
            val declaredMp4 = lane.type == "mp4" || lane.url.substringBefore('?').endsWith(".mp4", ignoreCase = true)
            val probeHeaders = if (declaredMp4) PLAYBACK_HEADERS + ("Range" to "bytes=0-127") else PLAYBACK_HEADERS
            val response = http.fetch(
                lane.url,
                probeHeaders,
                timeoutMs = 4_000L,
                maxBytes = if (declaredMp4) 1024 else 512 * 1024,
            ) ?: return@parallelUntil null
            if (!response.ok) return@parallelUntil null
            val isHls = response.text.contains("#EXTM3U")
            val looksMp4 = declaredMp4 ||
                response.header("content-type").startsWith("video/", ignoreCase = true)
            if (!isHls && !looksMp4) return@parallelUntil null

            val summary = if (isHls) parseHlsMaster(response.text) else HlsMasterSummary()
            val quality = hlsQualityLabel(summary.maxWidth, summary.maxHeight) ?: "1080p"
            val format = if (isHls) "hls" else "mp4"
            val server = lane.name.trim().ifBlank { "VidRock" }
            ScraperResult(
                title = displayTitle + episodeTag,
                name = "VidRock · $server · $quality",
                url = lane.url,
                quality = quality,
                language = lane.language,
                provider = "VidRock",
                type = format,
                headers = PLAYBACK_HEADERS,
            )
        }
        return resolved
            .sortedWith(compareBy({ hlsQualitySortRank(it.quality) }, { it.name.orEmpty() }))
            .take(MAX_RESULTS)
    }

    private class Lane(
        val name: String,
        val url: String,
        val language: String?,
        val type: String?,
    )

    private companion object {
        const val BASE_URL = "https://vidrock.net"
        const val MAX_RESULTS = 12
        val TMDB_ID_RX = Regex("^\\d+$")
        val PLAYBACK_HEADERS = mapOf(
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36",
            "Referer" to "https://vidrock.net/",
            "Origin" to "https://vidrock.net",
        )
    }
}

internal const val VIDROCK_STREAM_KEY_HEX =
    "7f3e9c2a8b5d1f4e6a9c3b7d2e5f8a1c4b6d9e2f5a8c1b4d7e9f2a5c8b1d4e7f"

private val VIDROCK_STREAM_KEY: ByteArray = ByteArray(VIDROCK_STREAM_KEY_HEX.length / 2) { index ->
    VIDROCK_STREAM_KEY_HEX.substring(index * 2, index * 2 + 2).toInt(16).toByte()
}

/** Decrypts one VidRock lane URL: base64url payload = 12-byte GCM IV + ciphertext + 16-byte GCM tag. */
internal fun decryptVidRockUrl(encoded: String): String? = runCatching {
    val packed = Base64.getUrlDecoder().decode(encoded.trim())
    if (packed.size <= VIDROCK_IV_LENGTH + VIDROCK_TAG_LENGTH) return@runCatching null
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(
        Cipher.DECRYPT_MODE,
        SecretKeySpec(VIDROCK_STREAM_KEY, "AES"),
        GCMParameterSpec(VIDROCK_TAG_LENGTH * 8, packed.copyOfRange(0, VIDROCK_IV_LENGTH)),
    )
    val plain = cipher.doFinal(packed, VIDROCK_IV_LENGTH, packed.size - VIDROCK_IV_LENGTH)
    String(plain, Charsets.UTF_8)
        .trim()
        .takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
}.getOrNull()

private const val VIDROCK_IV_LENGTH = 12
private const val VIDROCK_TAG_LENGTH = 16
