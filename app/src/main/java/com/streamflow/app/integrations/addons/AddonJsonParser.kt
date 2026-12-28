package com.streamflow.app.integrations.addons

import com.streamflow.app.browser.BrowserPolicy
import com.streamflow.app.browser.DetectedSubtitleTrack
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.ImdbIdParser
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.playback.PlaybackCompatibilityChecker
import com.streamflow.app.playback.StreamFormat
import org.json.JSONObject

/**
 * Pure Kotlin parser for Stremio-compatible HTTP addon manifests, catalogs, and streams.
 * Filters strictly to playable HTTP(S) direct media streams (no torrent/magnet/infoHash handling).
 */
object AddonJsonParser {

    private const val MAX_CATALOG_ITEMS = 20
    private const val MAX_STREAMS_PER_ADDON = 20

    private val QUALITY_REGEX = Regex("""\b(2160p|4k|uhd|1440p|1080p|720p|480p|360p)\b""", RegexOption.IGNORE_CASE)

    fun normalizeManifestUrl(rawUrl: String): String? {
        var trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("stremio://", ignoreCase = true)) {
            trimmed = "https://" + trimmed.removePrefix("stremio://").removePrefix("STREMIO://")
        }
        if (!BrowserPolicy.isNavigationAllowed(trimmed)) return null
        return if (trimmed.endsWith("/manifest.json", ignoreCase = true) || trimmed.contains("/manifest.json?", ignoreCase = true)) {
            trimmed
        } else {
            "${trimmed.trimEnd('/')}/manifest.json"
        }
    }

    fun extractBaseUrl(manifestUrl: String): String {
        val noQuery = manifestUrl.substringBefore('?')
        return if (noQuery.endsWith("/manifest.json", ignoreCase = true)) {
            noQuery.substringBeforeLast("/manifest.json")
        } else {
            noQuery.trimEnd('/')
        }
    }

    fun parseManifest(rawJson: String, manifestUrl: String): AddonManifest? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val id = root.optString("id").trim()
        val name = root.optString("name").trim()
        if (id.isEmpty() || name.isEmpty()) return null

        val resources = mutableSetOf<String>()
        val resArr = root.optJSONArray("resources")
        if (resArr != null) {
            for (i in 0 until resArr.length()) {
                val entry = resArr.opt(i)
                val resName = when (entry) {
                    is String -> entry
                    is JSONObject -> entry.optString("name")
                    else -> ""
                }.trim().lowercase()
                if (resName.isNotEmpty()) resources.add(resName)
            }
        }

        val types = mutableSetOf<String>()
        val typesArr = root.optJSONArray("types")
        if (typesArr != null) {
            for (i in 0 until typesArr.length()) {
                val t = typesArr.optString(i).trim().lowercase()
                if (t.isNotEmpty()) types.add(t)
            }
        }

        val idPrefixes = mutableSetOf<String>()
        val prefixArr = root.optJSONArray("idPrefixes")
        if (prefixArr != null) {
            for (i in 0 until prefixArr.length()) {
                val p = prefixArr.optString(i).trim()
                if (p.isNotEmpty()) idPrefixes.add(p)
            }
        }

        val catalogs = mutableListOf<AddonCatalogDescriptor>()
        val catArr = root.optJSONArray("catalogs")
        if (catArr != null) {
            for (i in 0 until minOf(catArr.length(), 10)) {
                val obj = catArr.optJSONObject(i) ?: continue
                val catType = obj.optString("type").trim().lowercase()
                val catId = obj.optString("id").trim()
                val catName = obj.optString("name").trim().ifBlank { "$name ($catType)" }
                if (catType.isNotEmpty() && catId.isNotEmpty()) {
                    catalogs.add(AddonCatalogDescriptor(catType, catId, catName))
                }
            }
        }

        return AddonManifest(
            id = id,
            name = name,
            description = root.optString("description").trim(),
            version = root.optString("version").trim(),
            baseUrl = extractBaseUrl(manifestUrl),
            manifestUrl = manifestUrl,
            resources = resources,
            types = types,
            idPrefixes = idPrefixes,
            catalogs = catalogs,
        )
    }

    fun parseCatalogResponse(
        rawJson: String,
        addonId: String,
        addonName: String,
        category: String,
    ): List<StreamContent> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val metas = root.optJSONArray("metas") ?: return emptyList()
        val items = mutableListOf<StreamContent>()
        val limit = minOf(metas.length(), MAX_CATALOG_ITEMS)

        for (i in 0 until limit) {
            val obj = metas.optJSONObject(i) ?: continue
            val rawId = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            if (rawId.isEmpty() || name.isEmpty()) continue

            val typeStr = obj.optString("type").trim().lowercase()
            val contentType = when (typeStr) {
                "series", "tv" -> ContentType.SERIES
                "channel", "tv-live" -> ContentType.LIVE_CHANNEL
                else -> ContentType.MOVIE
            }

            val imdbId = ImdbIdParser.normalize(rawId)
                ?: ImdbIdParser.normalize(obj.optString("imdb_id"))
            val tmdbId = when {
                rawId.startsWith("tmdb:", ignoreCase = true) -> rawId.substringAfter(':').toIntOrNull()
                else -> obj.optInt("tmdb_id", -1).takeIf { it > 0 }
            }

            val releaseInfo = obj.optString("releaseInfo").ifBlank { obj.optString("year") }
            val year = Regex("""\d{4}""").find(releaseInfo)?.value?.toIntOrNull()
            val imdbRating = obj.optString("imdbRating").toDoubleOrNull()?.takeIf { it > 0.0 }
                ?: obj.optDouble("imdbRating", 0.0).takeIf { it > 0.0 }
            val genres = buildList {
                val arr = obj.optJSONArray("genres") ?: obj.optJSONArray("genre")
                if (arr != null) {
                    for (g in 0 until arr.length()) {
                        arr.optString(g).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
            }

            items.add(
                StreamContent(
                    id = "addon-$addonId-$rawId",
                    title = name,
                    posterUrl = obj.optString("poster").takeIf { BrowserPolicy.isNavigationAllowed(it) },
                    backdropUrl = obj.optString("background").takeIf { BrowserPolicy.isNavigationAllowed(it) },
                    description = obj.optString("description").takeIf { it.isNotBlank() },
                    contentType = contentType,
                    sourceId = addonId,
                    sourceName = addonName,
                    category = category,
                    releaseYear = year,
                    imdbRating = imdbRating,
                    tmdbId = tmdbId,
                    imdbId = imdbId,
                    genres = genres,
                ),
            )
        }
        return items
    }

    fun parseStreamResponse(
        rawJson: String,
        addonId: String,
        addonName: String,
    ): List<ResolvedStreamCandidate> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val streams = root.optJSONArray("streams") ?: return emptyList()
        val results = mutableListOf<ResolvedStreamCandidate>()
        val limit = minOf(streams.length(), MAX_STREAMS_PER_ADDON)

        for (i in 0 until limit) {
            val obj = streams.optJSONObject(i) ?: continue
            val url = obj.optString("url").trim()
            if (!BrowserPolicy.isNavigationAllowed(url)) continue

            // Reject torrent/magnet/infoHash entries — StreamFlow plays direct HTTP(S) streams only.
            if (obj.has("infoHash") && !obj.optString("url").startsWith("http", ignoreCase = true)) {
                continue
            }

            val format = PlaybackCompatibilityChecker.classifyFormat(url)
            if (format == StreamFormat.BLOB_OR_MSE || format == StreamFormat.PROTECTED_DRM) {
                continue
            }

            val rawName = obj.optString("name").trim()
            val rawTitle = obj.optString("title").ifBlank { obj.optString("description") }.trim()
            val combinedText = "$rawName $rawTitle $url"
            val qualityMatch = QUALITY_REGEX.find(combinedText)?.value?.uppercase()?.let { q ->
                if (q == "2160P" || q == "UHD") "4K" else q
            }
            val formatLabel = when (format) {
                StreamFormat.HLS -> "HLS"
                StreamFormat.DASH -> "DASH"
                StreamFormat.MP4 -> "MP4"
                StreamFormat.WEBM -> "WebM"
                StreamFormat.MKV -> "MKV"
                else -> "Stream"
            }

            val hints = obj.optJSONObject("behaviorHints")
            val proxyHeaders = hints?.optJSONObject("proxyHeaders")?.optJSONObject("request")
            val referer = proxyHeaders?.optString("Referer")
                ?.ifBlank { proxyHeaders.optString("referer") }
                ?.takeIf { it.isNotBlank() }
            val origin = proxyHeaders?.optString("Origin")
                ?.ifBlank { proxyHeaders.optString("origin") }
                ?.takeIf { it.isNotBlank() }
            val userAgent = proxyHeaders?.optString("User-Agent")
                ?.ifBlank { proxyHeaders.optString("user-agent") }
                ?.takeIf { it.isNotBlank() }
            val cookie = proxyHeaders?.optString("Cookie")
                ?.ifBlank { proxyHeaders.optString("cookie") }
                ?.takeIf { it.isNotBlank() }

            val subtitles = mutableListOf<DetectedSubtitleTrack>()
            val subArr = obj.optJSONArray("subtitles")
            if (subArr != null) {
                for (s in 0 until minOf(subArr.length(), 10)) {
                    val sObj = subArr.optJSONObject(s) ?: continue
                    val subUrl = sObj.optString("url").trim()
                    if (!BrowserPolicy.isNavigationAllowed(subUrl)) continue
                    val lang = sObj.optString("lang").trim().takeIf { it.isNotEmpty() }
                    val mime = when {
                        subUrl.lowercase().contains(".srt") -> "application/x-subrip"
                        subUrl.lowercase().contains(".ass") || subUrl.lowercase().contains(".ssa") -> "text/x-ssa"
                        else -> "text/vtt"
                    }
                    subtitles.add(
                        DetectedSubtitleTrack(
                            url = subUrl,
                            label = lang?.uppercase() ?: "Sub ${s + 1}",
                            language = lang,
                            mimeType = mime,
                        ),
                    )
                }
            }

            val displayTitle = rawName.ifBlank { addonName }
            val displaySubtitle = rawTitle
                .replace('\n', ' ')
                .replace(Regex("""\s+"""), " ")
                .trim()
                .takeIf { it.isNotEmpty() && !it.equals(displayTitle, ignoreCase = true) }

            results.add(
                ResolvedStreamCandidate(
                    id = "$addonId-${url.hashCode()}",
                    sourceId = addonId,
                    sourceName = addonName,
                    title = displayTitle,
                    subtitle = displaySubtitle,
                    url = url,
                    qualityLabel = qualityMatch,
                    formatLabel = formatLabel,
                    priorityScore = computeScore(qualityMatch, format),
                    refererUrl = referer,
                    originUrl = origin,
                    userAgent = userAgent,
                    cookieHeader = cookie,
                    subtitleTracks = subtitles,
                ),
            )
        }
        return results
    }

    internal fun computeScore(qualityLabel: String?, format: StreamFormat): Int {
        val qualityScore = when (qualityLabel?.uppercase()) {
            "4K" -> 50
            "1440P" -> 45
            "1080P" -> 40
            "720P" -> 30
            "480P" -> 20
            "360P" -> 10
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
        return qualityScore + formatScore
    }
}
