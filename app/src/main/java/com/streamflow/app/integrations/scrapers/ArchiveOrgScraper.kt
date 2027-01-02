// Plain HTTP/JSON + direct media URLs only. No browser/JS execution, login, CAPTCHA, or DRM bypass.
package com.streamflow.app.integrations.scrapers

import com.streamflow.app.integrations.providers.BoundedTtlCache
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Internet Archive feature films (`collection:feature_films`): public-domain / archival movies with
 * direct MP4/WebM/OGV/M4V files over plain HTTP. Search uses `advancedsearch.php`, then each
 * candidate item is checked through `metadata/{identifier}`. Restricted/lending/private items and
 * dark items are skipped. Files are ranked by resolution, then original-source preference, then size.
 */
class ArchiveOrgScraper(
    private val http: ScraperHttp,
    baseUrl: String = ARCHIVE_BASE,
) : NativeScraper {
    override val id = "streamflow-archiveorg"
    override val name = "StreamFlow · Internet Archive"
    override val description = "Internet Archive feature films (public domain, direct MP4/WebM)"
    override val budgetMs = 18_000L

    private val base = baseUrl.trimEnd('/')
    private val downloadBase = "$base/download"

    private val searchCache = BoundedTtlCache<String, List<ArchiveSearchItem>>(maxEntries = 32, ttlMs = 5 * 60_000L)
    private val metadataCache = BoundedTtlCache<String, ArchiveItemMetadata>(maxEntries = 48, ttlMs = 5 * 60_000L)

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
        try {
            val result = withTimeoutOrNull(budgetMs - 1_000L) { run(req) }
            if (result == null) {
                markScrapeFailure("Internet Archive timed out", timeout = true)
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
        if (!req.isMovie) return emptyList()
        val meta = metadata(req)
        if (meta.titles.isEmpty()) return emptyList()

        val queries = archiveSearchQueries(meta.titles)
        val candidates = LinkedHashMap<String, ArchiveSearchItem>()
        var searchFailed = false
        for (query in queries) {
            val items = search(query, req.bypassCache)
            if (items == null) {
                searchFailed = true
                continue
            }
            for (item in items) {
                candidates.putIfAbsent(item.identifier, item)
            }
        }
        if (candidates.isEmpty()) {
            if (searchFailed) {
                if (coroutineContextTracker()?.lastDetail.isNullOrBlank()) {
                    markScrapeFailure("search request failed")
                }
            }
            return emptyList()
        }

        val ranked = candidates.values
            .map { candidate ->
                candidate to archiveCandidateScore(candidate, meta.titles, meta.year, req)
            }
            .filter { it.second >= MIN_MATCH_SCORE }
            .sortedWith(
                compareByDescending<Pair<ArchiveSearchItem, Double>> { it.second }
                    .thenByDescending { it.first.downloads },
            )
            .take(MAX_METADATA_ITEMS)
        if (ranked.isEmpty()) return emptyList()

        var metadataFailures = 0
        val results = ArrayList<ScraperResult>()
        for ((candidate, _) in ranked) {
            val item = fetchMetadata(candidate.identifier, req.bypassCache)
            if (item == null) {
                metadataFailures++
                continue
            }
            if (!item.playable) continue
            results += item.toScraperResults(
                displayTitle = meta.titles.firstOrNull() ?: candidate.title,
                baseUrl = downloadBase,
            )
            if (results.size >= MAX_RESULTS) break
        }
        if (results.isEmpty() && metadataFailures > 0 && metadataFailures == ranked.size) {
            if (coroutineContextTracker()?.lastDetail.isNullOrBlank()) {
                markScrapeFailure("metadata request failed")
            }
        }
        return results
            .distinctBy { it.url }
            .sortedWith(
                compareBy<ScraperResult>(
                    { archiveQualitySortRank(it.quality) },
                    { !it.name.orEmpty().contains("Original") },
                    { -(it.size?.let(::parseHumanSize) ?: 0L) },
                ),
            )
            .take(MAX_RESULTS)
    }

    private suspend fun metadata(req: ScrapeRequest): ArchiveMetadata {
        val details = if (TMDB_ID_RX.matches(req.tmdbId)) {
            withTimeoutOrNull(3_000L) {
                http.tmdbDetails("movie", req.tmdbId)
            }
        } else {
            null
        }
        val titles = LinkedHashSet<String>()
        req.title.trim().takeIf { it.isNotBlank() }?.let { titles += it }
        details?.let { d ->
            listOf("title", "original_title").forEach { key ->
                d.str(key)?.trim()?.takeIf { it.isNotBlank() }?.let { titles += it }
            }
        }
        val year = req.year
            ?: details?.str("release_date")?.take(4)?.toIntOrNull()
        return ArchiveMetadata(titles.toList(), year)
    }

    private suspend fun search(query: String, bypassCache: Boolean): List<ArchiveSearchItem>? {
        val cacheKey = "feature_films|$query"
        if (!bypassCache) searchCache.get(cacheKey)?.let { return it }
        val q = "title:(\"$query\") AND mediatype:movies AND collection:feature_films"
        val params = buildList {
            add("q" to q)
            add("fl[]" to "identifier")
            add("fl[]" to "title")
            add("fl[]" to "year")
            add("fl[]" to "downloads")
            add("fl[]" to "description")
            add("rows" to SEARCH_ROWS.toString())
            add("page" to "1")
            add("sort[]" to "downloads desc")
            add("output" to "json")
        }.joinToString("&") { (key, value) -> "${encodeParam(key)}=${encodeParam(value)}" }
        val response = http.fetch(
            "$base/advancedsearch.php?$params",
            SEARCH_HEADERS,
            timeoutMs = 8_000L,
            maxBytes = 1024 * 1024,
        )
        if (response == null) {
            markStageNetworkFailure("search")
            return null
        }
        if (!response.ok) {
            markScrapeFailure("search HTTP ${response.code}", httpCode = response.code)
            return null
        }
        val root = runCatching { JSONObject(response.text) }.getOrNull() ?: run {
            markScrapeFailure("search malformed JSON")
            return null
        }
        val docs = root.optJSONObject("response")?.optJSONArray("docs") ?: JSONArray()
        val items = ArrayList<ArchiveSearchItem>()
        for (i in 0 until docs.length()) {
            val doc = docs.optJSONObject(i) ?: continue
            val identifier = doc.str("identifier")?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val title = doc.str("title")?.trim()?.takeIf { it.isNotBlank() } ?: identifier
            val year = doc.optInt("year", 0).takeIf { it > 0 }
                ?: doc.str("year")?.toIntOrNull()
            val downloads = doc.optLong("downloads", 0L).coerceAtLeast(0L)
            items += ArchiveSearchItem(identifier, title, year, downloads)
        }
        searchCache.put(cacheKey, items)
        return items
    }

    private suspend fun fetchMetadata(identifier: String, bypassCache: Boolean): ArchiveItemMetadata? {
        if (!bypassCache) metadataCache.get(identifier)?.let { return it }
        val encodedId = encodePathSegment(identifier)
        val response = http.fetch(
            "$base/metadata/$encodedId",
            METADATA_HEADERS,
            timeoutMs = 8_000L,
            maxBytes = 4 * 1024 * 1024,
        )
        if (response == null) {
            markStageNetworkFailure("metadata")
            return null
        }
        if (!response.ok) {
            markScrapeFailure("metadata HTTP ${response.code}", httpCode = response.code)
            return null
        }
        val root = runCatching { JSONObject(response.text) }.getOrNull() ?: run {
            markScrapeFailure("metadata malformed JSON")
            return null
        }
        val metadata = parseMetadata(identifier, root)
        metadataCache.put(identifier, metadata)
        return metadata
    }

    private fun parseMetadata(identifier: String, root: JSONObject): ArchiveItemMetadata {
        if (isTrue(root.opt("is_dark"))) return ArchiveItemMetadata(identifier, playable = false)
        val metadata = root.optJSONObject("metadata")
        val collections = archiveCollections(metadata)
        if (collections.any { it in RESTRICTED_COLLECTIONS }) {
            return ArchiveItemMetadata(identifier, playable = false)
        }
        val metaMap = mutableMapOf<String, String>()
        if (metadata != null) {
            val keys = metadata.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val raw = metadata.opt(key)
                if (isTrue(raw)) {
                    if (key.equals("access-restricted-item", ignoreCase = true) ||
                        key.equals("private", ignoreCase = true) ||
                        key.equals("restricted", ignoreCase = true)
                    ) {
                        return ArchiveItemMetadata(identifier, playable = false)
                    }
                }
                if (raw is String) metaMap[key] = raw
                if (raw is Number) metaMap[key] = raw.toString()
            }
        }
        val year = metaMap["year"]?.toIntOrNull()
            ?: metaMap["date"]?.take(4)?.toIntOrNull()
        val description = metaMap["description"]
        val filesJson = root.optJSONArray("files") ?: JSONArray()
        val rawFiles = ArrayList<ArchiveFile>()
        for (i in 0 until filesJson.length()) {
            val file = filesJson.optJSONObject(i) ?: continue
            if (isTrue(file.opt("private"))) continue
            val name = file.str("name")?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val ext = archiveVideoExtension(name) ?: continue
            val width = file.optInt("width", 0).coerceAtLeast(0)
            val height = file.optInt("height", 0).coerceAtLeast(0)
            val size = file.str("size")?.trim()?.toLongOrNull() ?: 0L
            val source = file.str("source").orEmpty()
            rawFiles += ArchiveFile(
                name = name,
                extension = ext,
                width = width,
                height = height,
                sizeBytes = size,
                original = source.equals("original", ignoreCase = true),
            )
        }
        val sidecars = ArrayList<ArchiveSubtitleFile>()
        for (i in 0 until filesJson.length()) {
            val file = filesJson.optJSONObject(i) ?: continue
            if (isTrue(file.opt("private"))) continue
            val name = file.str("name")?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
            if (ext != "vtt" && ext != "srt") continue
            sidecars += ArchiveSubtitleFile(name, ext)
        }
        val playable = rawFiles.isNotEmpty()
        val metadataTitle = metaMap["title"]?.trim()?.takeIf { it.isNotBlank() } ?: identifier
        return ArchiveItemMetadata(
            identifier = identifier,
            title = metadataTitle,
            year = year,
            description = description,
            files = rawFiles,
            subtitles = sidecars,
            playable = playable,
        )
    }

    private fun archiveCollections(metadata: JSONObject?): List<String> {
        if (metadata == null) return emptyList()
        val raw = metadata.opt("collection") ?: return emptyList()
        return when (raw) {
            is JSONArray -> (0 until raw.length()).mapNotNull { idx ->
                raw.optString(idx).trim().lowercase(Locale.US).takeIf { it.isNotEmpty() }
            }
            is String -> raw.split(',').map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
    }

    private fun ArchiveItemMetadata.toScraperResults(displayTitle: String, baseUrl: String): List<ScraperResult> {
        if (!playable || files.isEmpty()) return emptyList()
        val bestPerKey = LinkedHashMap<String, ArchiveFile>()
        for (file in files) {
            val quality = archiveQualityLabel(file.width, file.height, file.name)
            val key = "$quality|${file.extension}|${file.original}"
            val existing = bestPerKey[key]
            if (existing == null || file.beats(existing)) bestPerKey[key] = file
        }
        val selected = bestPerKey.values
            .sortedWith(
                compareByDescending<ArchiveFile> { it.verticalResolution(it.name) }
                    .thenByDescending { it.original }
                    .thenByDescending { it.sizeBytes },
            )
            .take(MAX_RESULTS)
        val mediaTitle = displayTitle.trim().ifBlank {
            this.title.trim().ifBlank { "Internet Archive" }
        }
        return selected.map { file ->
            val quality = archiveQualityLabel(file.width, file.height, file.name)
            val originalLabel = if (file.original) " · Original" else ""
            val url = archiveDownloadUrl(baseUrl, identifier, file.name)
            val subtitles = matchingSubtitleFiles(file.name).mapIndexed { idx, sub ->
                val code = archiveSubtitleLanguageCode(sub.name)
                val label = audioLanguageName(code, null) ?: if (code == null) "Subtitle" else code.uppercase(Locale.US)
                ScraperSubtitle(
                    id = "archiveorg-${code ?: "und"}-$idx-${sub.name.hashCode()}",
                    url = archiveDownloadUrl(baseUrl, identifier, sub.name),
                    lang = code ?: "und",
                    addonName = "Internet Archive",
                    addonLogo = null,
                    isStreamProvided = true,
                    label = label,
                )
            }.distinctBy { it.url }
            ScraperResult(
                title = mediaTitle,
                name = "Internet Archive · $quality$originalLabel",
                url = url,
                quality = quality,
                size = if (file.sizeBytes > 0L) humanSize(file.sizeBytes) else null,
                provider = "Internet Archive",
                type = file.extension,
                mimeType = archiveMimeType(file.extension),
                headers = emptyMap(),
                subtitles = subtitles,
            )
        }
    }

    private fun ArchiveItemMetadata.matchingSubtitleFiles(videoName: String): List<ArchiveSubtitleFile> {
        if (subtitles.isEmpty()) return emptyList()
        val videoBase = archiveBaseName(videoName)
        return subtitles.filter { sub ->
            val subBase = archiveBaseName(sub.name)
            subBase == videoBase ||
                subBase.startsWith("$videoBase.") ||
                subBase.startsWith("${videoBase}_") ||
                subBase.startsWith("${videoBase}-")
        }.take(MAX_SUBTITLES_PER_RESULT)
    }

    private suspend fun coroutineContextTracker(): ScrapeErrorTracker? =
        kotlin.coroutines.coroutineContext[ScrapeErrorTracker]

    private data class ArchiveMetadata(val titles: List<String>, val year: Int?)

    private companion object {
        const val ARCHIVE_BASE = "https://archive.org"
        const val SEARCH_ROWS = 12
        const val MAX_METADATA_ITEMS = 6
        const val MAX_RESULTS = 4
        const val MAX_SUBTITLES_PER_RESULT = 6
        const val MIN_MATCH_SCORE = 0.5
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        val TMDB_ID_RX = Regex("^\\d+$")
        val SEARCH_HEADERS = mapOf(
            "User-Agent" to UA,
            "Accept" to "application/json, text/plain, */*",
        )
        val METADATA_HEADERS = mapOf(
            "User-Agent" to UA,
            "Accept" to "application/json, text/plain, */*",
        )
        val RESTRICTED_COLLECTIONS = setOf(
            "inlibrary",
            "lendinglibrary",
            "printdisabled",
        )
    }
}

internal data class ArchiveSearchItem(
    val identifier: String,
    val title: String,
    val year: Int?,
    val downloads: Long,
)

internal data class ArchiveFile(
    val name: String,
    val extension: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val original: Boolean,
) {
    fun verticalResolution(fileName: String): Int =
        if (height > 0) height else archiveResolutionFromName(fileName)

    fun beats(other: ArchiveFile): Boolean {
        val myRes = verticalResolution(name)
        val otherRes = other.verticalResolution(other.name)
        if (myRes != otherRes) return myRes > otherRes
        if (original != other.original) return original
        return sizeBytes > other.sizeBytes
    }
}

internal data class ArchiveSubtitleFile(val name: String, val extension: String)

internal data class ArchiveItemMetadata(
    val identifier: String,
    val title: String = "",
    val year: Int? = null,
    val description: String? = null,
    val files: List<ArchiveFile> = emptyList(),
    val subtitles: List<ArchiveSubtitleFile> = emptyList(),
    val playable: Boolean = false,
)

private fun isTrue(raw: Any?): Boolean = when (raw) {
    null -> false
    is Boolean -> raw
    is Number -> raw.toInt() != 0
    is String -> raw.trim().equals("true", ignoreCase = true) || raw.trim() == "1"
    else -> false
}

private fun archiveVideoExtension(name: String): String? {
    val ext = name.substringAfterLast('.', "").trim().lowercase(Locale.US)
    return ext.takeIf { it in ArchiveOrgScraperVideoExtensions }
}

private val ArchiveOrgScraperVideoExtensions = setOf("mp4", "webm", "ogv", "m4v")

private fun archiveMimeType(ext: String): String = when (ext) {
    "mp4" -> "video/mp4"
    "webm" -> "video/webm"
    "ogv" -> "video/ogg"
    "m4v" -> "video/x-m4v"
    else -> "application/octet-stream"
}

internal fun archiveQualityLabel(width: Int, height: Int, fileName: String): String {
    hlsQualityLabel(width, height)?.let { return it }
    val fromName = archiveResolutionFromName(fileName)
    return when {
        fromName >= 2000 -> "4K"
        fromName >= 1400 -> "1440p"
        fromName >= 1000 -> "1080p"
        fromName >= 700 -> "720p"
        fromName >= 460 -> "480p"
        fromName >= 340 -> "360p"
        else -> "Auto"
    }
}

private fun archiveResolutionFromName(fileName: String): Int {
    val lower = fileName.lowercase(Locale.US)
    if (lower.contains("2160p") || lower.contains("4k") || lower.contains("uhd")) return 2160
    if (lower.contains("1440p") || lower.contains("2k")) return 1440
    val match = Regex("(\\d{3,4})p").find(lower)
    return match?.groupValues?.get(1)?.toIntOrNull() ?: 0
}

internal fun archiveQualitySortRank(quality: String?): Int = hlsQualitySortRank(quality).let {
    if (it == 6 && !quality.isNullOrBlank()) 7 else it
}

internal fun archiveDownloadUrl(baseUrl: String, identifier: String, filePath: String): String {
    val id = encodePathSegment(identifier)
    val path = filePath.split('/').joinToString("/") { encodePathSegment(it) }
    return "${baseUrl.trimEnd('/')}/$id/$path"
}

private fun encodePathSegment(raw: String): String =
    runCatching { URLEncoder.encode(raw, "UTF-8").replace("+", "%20") }.getOrDefault(raw)

private fun encodeParam(raw: String): String = encodePathSegment(raw)

private fun archiveBaseName(name: String): String {
    val base = name.substringAfterLast('/').substringBeforeLast('.', "")
    return base.lowercase(Locale.US).trim()
}

private fun archiveSubtitleLanguageCode(name: String): String? {
    val base = name.substringAfterLast('/').substringBeforeLast('.', "")
    val tokens = base.split('.', '_', '-', ' ').filter { it.isNotBlank() }
    for (token in tokens.asReversed()) {
        val code = ScraperLanguage.subtitleLanguageCode(token)
        if (code != null) return code
    }
    return ScraperLanguage.subtitleLanguageCode(base)
}

private fun humanSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var idx = 0
    while (value >= 1024.0 && idx < units.lastIndex) {
        value /= 1024.0
        idx++
    }
    return if (idx == 0) "${value.toLong()} ${units[idx]}"
    else String.format(Locale.US, "%.1f %s", value, units[idx])
}

private fun parseHumanSize(raw: String): Long {
    val match = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*([KMGT]?B)", RegexOption.IGNORE_CASE).find(raw) ?: return 0L
    val value = match.groupValues[1].toDoubleOrNull() ?: return 0L
    val multiplier = when (match.groupValues[2].uppercase(Locale.US)) {
        "KB" -> 1024.0
        "MB" -> 1024.0 * 1024.0
        "GB" -> 1024.0 * 1024.0 * 1024.0
        "TB" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
        else -> 1.0
    }
    return (value * multiplier).toLong()
}

private fun archiveSearchQueries(titles: List<String>): List<String> =
    titles.map(::cleanArchiveTitle)
        .filter { it.isNotEmpty() }
        .distinct()
        .take(2)

private fun cleanArchiveTitle(raw: String): String =
    raw.replace(Regex("[^\\p{L}\\p{N}\\s:'&.-]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

private fun normalizeArchiveTitle(raw: String): String {
    val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFKD)
    val normalized = decomposed
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.US)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
    if (normalized.isEmpty()) return ""
    return normalized
        .split(' ')
        .filter { it.isNotEmpty() }
        .joinToString(" ") { ARCHIVE_NUMBER_WORDS[it] ?: it }
}

private val ARCHIVE_NUMBER_WORDS = mapOf(
    "zero" to "0",
    "one" to "1",
    "two" to "2",
    "three" to "3",
    "four" to "4",
    "five" to "5",
    "six" to "6",
    "seven" to "7",
    "eight" to "8",
    "nine" to "9",
    "ten" to "10",
    "eleven" to "11",
    "twelve" to "12",
    "thirteen" to "13",
    "fourteen" to "14",
    "fifteen" to "15",
    "sixteen" to "16",
    "seventeen" to "17",
    "eighteen" to "18",
    "nineteen" to "19",
    "twenty" to "20",
)

internal fun archiveTitleScore(queryTitles: List<String>, candidateTitles: List<String>): Double {
    var best = 0.0
    for (queryTitle in queryTitles) {
        val q = normalizeArchiveTitle(queryTitle)
        if (q.isEmpty()) continue
        val qWords = q.split(' ').filter { it.isNotEmpty() }.toSet()
        for (candidateTitle in candidateTitles) {
            val c = normalizeArchiveTitle(candidateTitle)
            if (c.isEmpty()) continue
            if (q == c) return 1.0
            if (c.contains(q) || q.contains(c)) {
                val ratio = minOf(q.length, c.length).toDouble() / maxOf(q.length, c.length)
                best = maxOf(best, ratio * 0.92)
            }
            val cWords = c.split(' ').filter { it.isNotEmpty() }.toSet()
            val intersection = qWords.count { it in cWords }
            val union = qWords.size + cWords.size - intersection
            if (union > 0) best = maxOf(best, intersection.toDouble() / union * 0.85)
        }
    }
    return best
}

internal fun archiveCandidateScore(
    candidate: ArchiveSearchItem,
    titles: List<String>,
    year: Int?,
    req: ScrapeRequest,
): Double {
    var score = archiveTitleScore(titles, listOf(candidate.title, candidate.identifier.replace('-', ' ')))
    if (year != null && candidate.year != null) {
        val diff = abs(year - candidate.year)
        if (diff == 0) {
            score *= 1.25
        } else if (diff > 2) {
            score *= 0.45
        }
    }
    if (score < MIN_ARCHIVE_MATCH_SCORE) return 0.0
    return score
}

private const val MIN_ARCHIVE_MATCH_SCORE = 0.5
