// Adapted from upstream GPLv3 native scrapers (see THIRD_PARTY_NOTICES.md). Plain HTTP/JSON parsing only.
package com.streamflow.app.integrations.scrapers

import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * VidLink (vidlink.pro): enc-dec.app encrypts the TMDB id, then VidLink's JSON API returns direct
 * MP4 quality URLs (360p–1080p) with VTT captions, plus an optional HLS playlist for titles that do
 * not expose per-quality files. Direct media URLs are served with `okhttp/4.12.0` because Tengine /
 * Nginx CDNs reject browser UAs without cookies. The encrypt helper is slow/flaky, so it gets one
 * retry inside the hard budget. Plain HTTP only: no browser/JS execution, login, or DRM bypass.
 */
class VidLinkScraper(
    private val http: ScraperHttp,
    baseUrl: String = VIDLINK_BASE,
    encBaseUrl: String = ENC_DEC_BASE,
) : NativeScraper {
    override val id = "streamflow-vidlink"
    override val name = "StreamFlow · VidLink"
    override val description = "VidLink direct MP4 + subtitles (movies & TV, 360p–1080p)"
    override val budgetMs = 28_000L

    private val base = baseUrl.trimEnd('/')
    private val encBase = encBaseUrl.trimEnd('/')

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
        try {
            val result = withTimeoutOrNull(budgetMs - 1_000L) { run(req) }
            if (result == null) {
                markScrapeFailure("VidLink timed out", timeout = true)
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
        val token = encryptTmdbId(req.tmdbId) ?: return emptyList()
        val path = if (req.isMovie) {
            "/api/b/movie/$token"
        } else {
            "/api/b/tv/$token/${req.season.coerceAtLeast(1)}/${req.episode.coerceAtLeast(1)}"
        }
        val api = http.fetch(
            "$base$path",
            API_HEADERS,
            timeoutMs = API_TIMEOUT_MS,
            maxBytes = 2 * 1024 * 1024,
        ) ?: run {
            markStageNetworkFailure("api")
            return emptyList()
        }
        if (!api.ok) {
            markScrapeFailure("api HTTP ${api.code}", httpCode = api.code)
            return emptyList()
        }
        val json = runCatching { JSONObject(api.text) }.getOrNull() ?: run {
            markScrapeFailure("api malformed JSON")
            return emptyList()
        }
        val stream = json.optJSONObject("stream") ?: return emptyList()
        val subtitles = parseVidLinkSubtitles(stream.optJSONArray("captions") ?: json.optJSONArray("captions"))

        val displayTitle = req.title.trim().ifBlank {
            withTimeoutOrNull(2_000L) {
                http.tmdbBrief(if (req.isMovie) "movie" else "tv", req.tmdbId).title
            }.orEmpty()
        }.ifBlank { "VidLink" }
        val episodeTag = if (req.isMovie) {
            ""
        } else {
            String.format(Locale.US, " S%02dE%02d", req.season.coerceAtLeast(1), req.episode.coerceAtLeast(1))
        }

        val results = ArrayList<ScraperResult>()
        val seen = HashSet<String>()
        stream.optJSONObject("qualities")?.let { qualities ->
            val keys = qualities.keys()
            while (keys.hasNext()) {
                val rawKey = keys.next()
                val qualityData = qualities.optJSONObject(rawKey) ?: continue
                val url = qualityData.str("url")?.trim()?.takeIf(::isHttpUrl) ?: continue
                if (!seen.add(url)) continue
                val quality = vidlinkQualityLabel(rawKey)
                val format = vidlinkFormat(qualityData.str("type"), url)
                results += ScraperResult(
                    title = displayTitle + episodeTag,
                    name = "VidLink · $quality",
                    url = url,
                    quality = quality,
                    provider = "VidLink",
                    type = format,
                    mimeType = vidlinkMimeType(format),
                    headers = vidlinkPlaybackHeaders(qualityData, stream),
                    subtitles = subtitles,
                )
            }
        }

        // Inspect the HLS playlist even when per-quality files are present: VidLink often
        // exposes only a 360p direct file in `qualities` while `playlist` carries 720p/1080p
        // master variants. Merge both so higher-quality streams are never masked by 360p.
        val playlist = stream.str("playlist")?.trim()?.takeIf(::isHttpUrl)
        if (playlist != null && seen.add(playlist)) {
            val headers = vidlinkPlaybackHeaders(null, stream)
            val master = http.fetch(playlist, headers, timeoutMs = 3_000L, maxBytes = 512 * 1024)
            val masterDead = master != null && master.code in 400..499 && master.code != 429
            if (!masterDead) {
                val summary = if (master?.ok == true && master.text.contains("#EXTM3U")) {
                    parseHlsMaster(master.text)
                } else {
                    HlsMasterSummary()
                }
                val quality = hlsQualityLabel(summary.maxWidth, summary.maxHeight) ?: "Auto"
                results += ScraperResult(
                    title = displayTitle + episodeTag,
                    name = "VidLink · $quality",
                    url = playlist,
                    quality = quality,
                    provider = "VidLink",
                    type = "hls",
                    mimeType = "application/vnd.apple.mpegurl",
                    headers = headers,
                    subtitles = subtitles,
                )
            }
        }

        return results
            .sortedWith(compareBy({ hlsQualitySortRank(it.quality) }, { it.name.orEmpty() }))
            .take(MAX_RESULTS)
    }

    private suspend fun encryptTmdbId(tmdbId: String): String? {
        val url = "$encBase/api/enc-vidlink?text=${URLEncoder.encode(tmdbId, "UTF-8")}"
        for (attempt in 0 until ENC_ATTEMPTS) {
            val timeout = if (attempt == 0) ENC_FIRST_TIMEOUT_MS else ENC_RETRY_TIMEOUT_MS
            val response = http.fetch(url, ENC_HEADERS, timeoutMs = timeout, maxBytes = 256 * 1024)
            if (response == null) {
                markStageNetworkFailure("helper")
                continue
            }
            if (response.code == 429 || response.code >= 500) {
                markScrapeFailure("helper HTTP ${response.code}", httpCode = response.code)
                continue
            }
            if (!response.ok) {
                markScrapeFailure("helper HTTP ${response.code}", httpCode = response.code)
                return null
            }
            val json = runCatching { JSONObject(response.text) }.getOrNull()
            if (json == null) {
                markScrapeFailure("helper malformed JSON")
                continue
            }
            val status = if (json.has("status")) json.optInt("status", 0) else 200
            if (status != 200) {
                markScrapeFailure("helper status $status")
                return null
            }
            val token = json.str("result")?.trim()?.takeIf { it.isNotEmpty() }
            if (token != null) {
                clearScrapeFailureMarks()
                return token
            }
            markScrapeFailure("helper missing token")
        }
        return null
    }

    private companion object {
        const val MAX_RESULTS = 12
        const val ENC_ATTEMPTS = 2
        const val ENC_FIRST_TIMEOUT_MS = 10_000L
        const val ENC_RETRY_TIMEOUT_MS = 7_000L
        const val API_TIMEOUT_MS = 4_000L
        const val VIDLINK_BASE = "https://vidlink.pro"
        const val ENC_DEC_BASE = "https://enc-dec.app"
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36"
        val TMDB_ID_RX = Regex("^\\d+$")

        val ENC_HEADERS = mapOf(
            "User-Agent" to UA,
            "Accept" to "application/json",
            "Referer" to "https://vidlink.pro/",
            "Origin" to "https://vidlink.pro",
        )
        val API_HEADERS = mapOf(
            "User-Agent" to UA,
            "Accept" to "application/json, text/plain, */*",
            "Referer" to "https://vidlink.pro/",
            "Origin" to "https://vidlink.pro",
        )
    }
}

internal fun vidlinkQualityLabel(rawKey: String): String {
    val key = rawKey.trim().lowercase(Locale.US)
    Regex("(\\d{3,4})").find(key)?.groupValues?.get(1)?.toIntOrNull()?.let { n ->
        return when {
            n >= 2160 -> "4K"
            n >= 1440 -> "1440p"
            n >= 1000 -> "1080p"
            n >= 700 -> "720p"
            n >= 460 -> "480p"
            n >= 340 -> "360p"
            else -> "${n}p"
        }
    }
    return when {
        key.contains("4k") || key.contains("2160") -> "4K"
        key.contains("1440") || key.contains("2k") -> "1440p"
        key.contains("1080") -> "1080p"
        key.contains("720") -> "720p"
        key.contains("480") -> "480p"
        key.contains("360") -> "360p"
        else -> "Auto"
    }
}

private fun vidlinkFormat(rawType: String?, url: String): String {
    val type = rawType?.trim()?.lowercase(Locale.US).orEmpty()
    val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
    return when {
        type == "hls" || type == "m3u8" || path.endsWith(".m3u8") -> "hls"
        type == "dash" || type == "mpd" || path.endsWith(".mpd") -> "dash"
        type == "mkv" || path.endsWith(".mkv") -> "mkv"
        type == "webm" || path.endsWith(".webm") -> "webm"
        type == "mp4" || path.endsWith(".mp4") -> "mp4"
        else -> "direct"
    }
}

private fun vidlinkMimeType(format: String): String? = when (format) {
    "hls" -> "application/vnd.apple.mpegurl"
    "dash" -> "application/dash+xml"
    "mp4" -> "video/mp4"
    "mkv" -> "video/x-matroska"
    "webm" -> "video/webm"
    else -> null
}

internal fun vidlinkPlaybackHeaders(qualityData: JSONObject?, stream: JSONObject): Map<String, String> {
    val out = linkedMapOf("User-Agent" to VIDLINK_MEDIA_UA)
    fun merge(obj: JSONObject?) {
        val headers = obj?.optJSONObject("headers") ?: return
        val keys = headers.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = headers.str(key)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            when (key.lowercase(Locale.US)) {
                "user-agent" -> {
                    out["User-Agent"] = if (value.contains("Mozilla", ignoreCase = true)) VIDLINK_MEDIA_UA else value
                }
                "referer" -> out["Referer"] = value
                "origin" -> out["Origin"] = value
                else -> {
                    val existing = out.keys.firstOrNull { it.equals(key, ignoreCase = true) } ?: key
                    out[existing] = value
                }
            }
        }
    }
    merge(stream)
    merge(qualityData)
    return out
}

private fun parseVidLinkSubtitles(captions: JSONArray?): List<ScraperSubtitle> {
    if (captions == null) return emptyList()
    val out = ArrayList<ScraperSubtitle>()
    val seen = HashSet<String>()
    for (i in 0 until captions.length()) {
        val caption = captions.optJSONObject(i) ?: continue
        val url = caption.str("url")?.trim()?.takeIf(::isHttpUrl) ?: continue
        if (!seen.add(url)) continue
        val rawName = caption.str("language") ?: caption.str("label") ?: caption.str("name") ?: "Subtitle"
        val code = ScraperLanguage.subtitleLanguageCode(rawName)
        val label = if (code != null) {
            audioLanguageName(rawName, rawName) ?: rawName
        } else {
            rawName
        }
        out += ScraperSubtitle(
            id = "vidlink-${code ?: "und"}-${out.size}",
            url = url,
            lang = code ?: "und",
            addonName = "VidLink",
            addonLogo = null,
            isStreamProvided = true,
            headers = mapOf("User-Agent" to VIDLINK_MEDIA_UA),
            label = label,
        )
    }
    return out
}

private const val VIDLINK_MEDIA_UA = "okhttp/4.12.0"

private fun isHttpUrl(url: String): Boolean =
    url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
