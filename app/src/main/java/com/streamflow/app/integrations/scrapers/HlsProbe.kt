// Adapted from upstream GPLv3 native scrapers (see THIRD_PARTY_NOTICES.md). Plain HTTP/JSON/HTML parsing only.
package com.streamflow.app.integrations.scrapers
/** Result of probing an HLS link: [maxHeight] from the master's RESOLUTION= (0 unknown), [playable] = first segment answered. */
class HlsInfo(val maxHeight: Int, val playable: Boolean)

private val RES_RX = Regex("RESOLUTION=(\\d+)x(\\d+)", RegexOption.IGNORE_CASE)
private val BANDWIDTH_RX = Regex("BANDWIDTH=(\\d+)", RegexOption.IGNORE_CASE)
private val LANGUAGE_ATTR_RX = Regex("LANGUAGE=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
private val NAME_ATTR_RX = Regex("NAME=\"([^\"]+)\"", RegexOption.IGNORE_CASE)

/** Summary of an HLS master / media playlist: highest-bandwidth variant resolution, declared audio languages, and subtitle rendition count. */
internal data class HlsMasterSummary(
    val maxWidth: Int = 0,
    val maxHeight: Int = 0,
    val audioLanguages: List<String> = emptyList(),
    val subtitleCount: Int = 0,
)

/**
 * Parses resolution from the highest-bandwidth `EXT-X-STREAM-INF` variant (falling back to the
 * largest declared resolution when bandwidth is absent), and reads `EXT-X-MEDIA` audio languages.
 */
internal fun parseHlsMaster(text: String): HlsMasterSummary {
    var bestBandwidth = -1L
    var bestWidth = 0
    var bestHeight = 0
    var maxWidth = 0
    var maxHeight = 0
    val audio = ArrayList<String>()
    var subtitleCount = 0
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        if (line.startsWith("#EXT-X-STREAM-INF")) {
            val bandwidth = BANDWIDTH_RX.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val res = RES_RX.find(line)
            val width = res?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val height = res?.groupValues?.get(2)?.toIntOrNull() ?: 0
            if (width > maxWidth) maxWidth = width
            if (height > maxHeight) maxHeight = height
            if (bandwidth > bestBandwidth || (bandwidth == bestBandwidth && height > bestHeight)) {
                bestBandwidth = bandwidth
                bestWidth = width
                bestHeight = height
            }
        } else if (line.startsWith("#EXT-X-MEDIA") && line.contains("TYPE=AUDIO", ignoreCase = true)) {
            val code = LANGUAGE_ATTR_RX.find(line)?.groupValues?.get(1)?.trim()
            val name = NAME_ATTR_RX.find(line)?.groupValues?.get(1)?.trim()
            audioLanguageName(code, name)?.let { if (it !in audio) audio += it }
        } else if (line.startsWith("#EXT-X-MEDIA") && line.contains("TYPE=SUBTITLES", ignoreCase = true)) {
            subtitleCount++
        }
    }
    val pickedWidth = if (bestWidth > 0 || bestHeight > 0) bestWidth else maxWidth
    val pickedHeight = if (bestWidth > 0 || bestHeight > 0) bestHeight else maxHeight
    return HlsMasterSummary(
        maxWidth = pickedWidth,
        maxHeight = pickedHeight,
        audioLanguages = audio,
        subtitleCount = subtitleCount,
    )
}

/** Maps HLS declared resolutions to the quality labels used by [com.streamflow.app.playback.StreamScoring]. */
internal fun hlsQualityLabel(width: Int, height: Int): String? {
    if (width <= 0 && height <= 0) return null
    return when {
        width >= 3200 || height >= 2000 -> "4K"
        width >= 2400 || height >= 1400 -> "1440p"
        width >= 1800 || height >= 1000 -> "1080p"
        width >= 1200 || height >= 700 -> "720p"
        width >= 800 || height >= 460 -> "480p"
        width >= 600 || height >= 340 -> "360p"
        else -> "240p"
    }
}

internal fun hlsQualitySortRank(label: String?): Int = when (label?.trim()?.lowercase()) {
    "4k", "2160p", "uhd" -> 0
    "1440p", "2k" -> 1
    "1080p", "fhd", "full hd" -> 2
    "720p", "hd" -> 3
    "480p", "sd" -> 4
    "360p" -> 5
    else -> 6
}

private val AUDIO_LANGUAGE_CODES = mapOf(
    "en" to "English", "eng" to "English", "en-us" to "English", "en-gb" to "English",
    "ja" to "Japanese", "jpn" to "Japanese", "ja-jp" to "Japanese",
    "hi" to "Hindi", "hin" to "Hindi",
    "ta" to "Tamil", "tam" to "Tamil",
    "te" to "Telugu", "tel" to "Telugu",
    "ml" to "Malayalam", "mal" to "Malayalam",
    "kn" to "Kannada", "kan" to "Kannada",
    "bn" to "Bengali", "ben" to "Bengali",
    "ko" to "Korean", "kor" to "Korean",
    "zh" to "Chinese", "zho" to "Chinese", "chi" to "Chinese", "zh-cn" to "Chinese", "zh-tw" to "Chinese",
    "es" to "Spanish", "spa" to "Spanish", "es-es" to "Spanish", "es-la" to "Spanish (LatAm)",
    "fr" to "French", "fra" to "French", "fre" to "French",
    "de" to "German", "deu" to "German", "ger" to "German",
    "it" to "Italian", "ita" to "Italian",
    "pt" to "Portuguese", "por" to "Portuguese", "pt-br" to "Portuguese (BR)",
    "ru" to "Russian", "rus" to "Russian",
    "ar" to "Arabic", "ara" to "Arabic",
    "tr" to "Turkish", "tur" to "Turkish",
)

internal fun audioLanguageName(code: String?, fallbackName: String?): String? {
    val normalizedCode = code?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    if (normalizedCode != null) AUDIO_LANGUAGE_CODES[normalizedCode]?.let { return it }
    val normalizedFallback = fallbackName?.trim()?.takeIf { it.isNotEmpty() }
    if (normalizedFallback != null) return normalizedFallback
    val label = normalizedCode?.let { ScraperLanguage.normalisedLabel(it) }
    return label ?: normalizedCode
}

internal fun resolveHlsUrl(base: String, ref: String): String {
    val r = ref.trim()
    if (r.isEmpty()) return base
    if (Regex("^https?:", RegexOption.IGNORE_CASE).containsMatchIn(r)) return r
    val scheme = Regex("^https?:", RegexOption.IGNORE_CASE).find(base)?.value ?: "https:"
    if (r.startsWith("//")) return scheme + r
    return try {
        val uri = java.net.URI(base)
        if (uri.scheme != null && uri.host != null) {
            val resolved = uri.resolve(r)
            if (resolved.scheme != null && resolved.host != null) resolved.toString() else fallbackResolveHlsUrl(base, r)
        } else {
            fallbackResolveHlsUrl(base, r)
        }
    } catch (_: Exception) {
        fallbackResolveHlsUrl(base, r)
    }
}

private fun fallbackResolveHlsUrl(base: String, ref: String): String {
    val origin = Regex("^https?://[^/]+", RegexOption.IGNORE_CASE).find(base)?.value.orEmpty()
    if (ref.startsWith("/")) return origin + ref
    val cleanBase = base.substringBefore('#').substringBefore('?')
    val lastSlash = cleanBase.lastIndexOf('/')
    val prefix = if (lastSlash >= origin.length) cleanBase.substring(0, lastSlash + 1) else "$origin/"
    return prefix + ref
}

/**
 * Reads the master playlist (real RESOLUTION= of every variant, not the provider's label), then follows the best
 * variant to its first segment. Returns null when the master itself could not be reached in time (unknown: callers
 * keep the link), HlsInfo(playable=false) when the playlist chain answers with an error (expired / bad token).
 */
suspend fun ScraperHttp.probeHls(url: String, headers: Map<String, String>, timeoutMs: Long = 5_000): HlsInfo? {
    val master = fetch(url, headers, timeoutMs = timeoutMs, maxBytes = 512 * 1024) ?: return null
    if (!master.ok || !master.text.contains("#EXTM3U")) return HlsInfo(0, false)
    var maxH = 0
    var cur = url
    var text = master.text
    if (text.contains("#EXT-X-STREAM-INF")) {
        val lines = text.split('\n').map { it.trim() }
        var bestH = -1
        var bestUri: String? = null
        for (i in lines.indices) {
            if (!lines[i].startsWith("#EXT-X-STREAM-INF")) continue
            val h = RES_RX.find(lines[i])?.groupValues?.get(2)?.toIntOrNull() ?: 0
            val uri = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: continue
            if (h > maxH) maxH = h
            if (h > bestH) { bestH = h; bestUri = uri }
        }
        val uri = bestUri ?: return HlsInfo(maxH, false)
        cur = resolveHlsUrl(url, uri)
        val variant = fetch(cur, headers, timeoutMs = timeoutMs, maxBytes = 512 * 1024) ?: return null
        if (!variant.ok || !variant.text.contains("#EXTM3U")) return HlsInfo(maxH, false)
        text = variant.text
    }
    val seg = text.split('\n').map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
        ?: return HlsInfo(maxH, false)
    val r = fetch(resolveHlsUrl(cur, seg), headers + ("Range" to "bytes=0-1023"), timeoutMs = timeoutMs, maxBytes = 1)
        ?: return null
    return HlsInfo(maxH, r.ok)
}
