// Adapted from upstream GPLv3 anime plugin (see THIRD_PARTY_NOTICES.md).
// Plain HTTP/JSON/HTML parsing only: no browser/JS execution, login, CAPTCHA, or DRM bypass.
package com.streamflow.app.integrations.scrapers

import com.streamflow.app.integrations.providers.BoundedTtlCache
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * AniZone (anizone.to), anime only. Flow: TMDB id (or prefixed kitsu:/anilist:/mal: id) -> ARM ids ->
 * AniList titles/year (Kitsu REST fallback) -> season/cour-aware search on anizone.to/anime ->
 * `/anime/<slug>/<ep>` -> `vidstackPlayer(JSON.parse('...'))` master HLS + sidecar subtitles.
 *
 * The search page lists each season/cour as its own entry, so entries are matched by exact alias
 * first, then by start year (preferring the requested year), then by year-matched base-title
 * prefixes ("Jujutsu Kaisen" -> "Jujutsu Kaisen (2023)"). Later TMDB seasons fall back to the s-th
 * TV/ONA entry sorted by AniList/MAL/Kitsu id when ARM files every cour under season 1.
 * The master is probed for real resolved height and audio groups (Japanese/English/German ...) so a
 * single multi-audio HLS link covers Sub and Dub; subtitles become deduplicated VTT tracks with
 * English first. Playback needs only the browser User-Agent (no Referer/Origin).
 */
class AniZoneScraper(
    private val http: ScraperHttp,
    baseUrl: String = ANIZONE_BASE,
    armBaseUrl: String = ARM_BASE,
    anilistUrl: String = ANILIST_URL,
    kitsuBaseUrl: String = KITSU_BASE,
) : NativeScraper {
    override val id = "streamflow-anizone"
    override val name = "StreamFlow · AniZone"
    override val description = "AniZone HLS (anime, seasons/cours, multi-audio, multi-subtitles)"
    override val budgetMs = 20_000L

    private val base = baseUrl.trimEnd('/')
    private val armBase = armBaseUrl.trimEnd('/')
    private val anilist = anilistUrl
    private val kitsuBase = kitsuBaseUrl.trimEnd('/')

    private val targetsCache = BoundedTtlCache<String, List<Target>>(maxEntries = 48, ttlMs = 30 * 60_000L)
    private val infoCache = BoundedTtlCache<String, Info>(maxEntries = 64, ttlMs = 30 * 60_000L)
    private val searchCache = BoundedTtlCache<String, List<Entry>>(maxEntries = 64, ttlMs = 5 * 60_000L)
    private val episodeCache = BoundedTtlCache<String, EpisodeData>(maxEntries = 64, ttlMs = 5 * 60_000L)

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
        try {
            val result = withTimeoutOrNull(budgetMs - 1_000L) { run(req) }
            if (result == null) {
                markScrapeFailure("AniZone timed out", timeout = true)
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
        val targets = resolveTargets(req)
        for (target in targets) {
            val info = fetchInfo(target, req.bypassCache)
            if (info.titles.isEmpty()) continue
            val entry = findEntry(info, req.isMovie, req.bypassCache) ?: continue
            val episodeNumber = if (req.isMovie) 1 else target.episode.coerceAtLeast(1)
            val data = fetchEpisode(entry.slug, episodeNumber, req.bypassCache) ?: continue
            return listOf(buildResult(data))
        }
        return emptyList()
    }

    // ---- target resolution (ARM) ----------------------------------------------------------------

    private suspend fun resolveTargets(req: ScrapeRequest): List<Target> {
        val rawId = req.tmdbId.trim()
        val prefixed = PREFIXED_ID_RX.find(rawId)
        if (prefixed != null) {
            val src = when (prefixed.groupValues[1].lowercase(Locale.US)) {
                "mal", "myanimelist" -> "myanimelist"
                else -> prefixed.groupValues[1].lowercase(Locale.US)
            }
            val num = prefixed.groupValues[2].toIntOrNull() ?: return emptyList()
            var ids: JSONObject? = null
            try {
                http.fetch(
                    "$armBase/ids?source=$src&id=$num",
                    JSON_HEADERS,
                    timeoutMs = REQUEST_TIMEOUT_MS,
                    maxBytes = 256 * 1024,
                )?.takeIf { it.ok }?.let { ids = runCatching { JSONObject(it.text) }.getOrNull() }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            val mal = ids?.intField("myanimelist") ?: if (src == "myanimelist") num else null
            val anilist = ids?.intField("anilist") ?: if (src == "anilist") num else null
            val kitsu = ids?.intField("kitsu") ?: if (src == "kitsu") num else null
            if (mal == null && anilist == null && kitsu == null) return emptyList()
            val episode = if (req.isMovie) 1 else req.episode.coerceAtLeast(1)
            return listOf(Target(mal, anilist, kitsu, episode))
        }
        if (!TMDB_ID_RX.matches(rawId)) return emptyList()

        val cacheKey = "tmdb|$rawId|${req.mediaType}|${req.season}|${req.episode}"
        if (!req.bypassCache) targetsCache.get(cacheKey)?.let { return it }
        val text = fetchText(
            "$armBase/themoviedb?id=$rawId",
            JSON_HEADERS,
            stage = "arm",
            timeoutMs = REQUEST_TIMEOUT_MS,
            maxBytes = 512 * 1024,
        ) ?: return emptyList()
        val array = runCatching { JSONArray(text) }.getOrNull() ?: run {
            markScrapeFailure("arm malformed JSON")
            return emptyList()
        }
        val rawEntries = ArrayList<JSONObject>()
        for (i in 0 until array.length()) {
            array.optJSONObject(i)?.let { rawEntries += it }
        }
        val season = req.season.coerceAtLeast(1)
        val tvEntries = rawEntries.filter { isTvEntry(it) && hasAnyId(it) }
        val adjusted = if (season >= 2 && tvEntries.size >= season &&
            tvEntries.none { it.intField("themoviedb-season") == season }
        ) {
            // ARM often files every cour under TMDB season 1; the s-th TV/ONA entry (oldest first)
            // stands for the requested season when no explicit season entry exists.
            val sorted = tvEntries.sortedBy { entry ->
                entry.intField("anilist") ?: entry.intField("myanimelist") ?: entry.intField("kitsu") ?: 0
            }
            val pick = sorted[season - 1]
            val pickIndex = rawEntries.indexOfFirst { it === pick }
            rawEntries.mapIndexed { idx, entry ->
                if (idx == pickIndex) JSONObject(entry.toString()).put("themoviedb-season", season) else entry
            }
        } else {
            rawEntries
        }

        val out = ArrayList<Target>()
        for (entry in adjusted) {
            if (!hasAnyId(entry)) continue
            val media = entry.str("media")?.trim()?.uppercase(Locale.US).orEmpty()
            val mal = entry.intField("myanimelist")
            val anilist = entry.intField("anilist")
            val kitsu = entry.intField("kitsu")
            if (req.isMovie) {
                if (media == "MOVIE" || media == "FILM") {
                    out += Target(mal, anilist, kitsu, 1)
                }
            } else {
                val entrySeason = entry.intField("themoviedb-season")
                val matchesSeason = entrySeason == season || (entrySeason == null && season == 1)
                if ((media == "TV" || media == "ONA") && matchesSeason) {
                    out += Target(mal, anilist, kitsu, req.episode.coerceAtLeast(1))
                }
            }
        }
        targetsCache.put(cacheKey, out)
        return out
    }

    private fun isTvEntry(entry: JSONObject): Boolean {
        val media = entry.str("media")?.trim()?.uppercase(Locale.US) ?: return false
        return media == "TV" || media == "ONA"
    }

    private fun hasAnyId(entry: JSONObject): Boolean =
        (entry.intField("kitsu") ?: 0) > 0 ||
            (entry.intField("anilist") ?: 0) > 0 ||
            (entry.intField("myanimelist") ?: 0) > 0

    // ---- titles/year (AniList GraphQL, Kitsu REST fallback) -------------------------------------

    private suspend fun fetchInfo(target: Target, bypassCache: Boolean): Info {
        val infoKey = "${target.anilist ?: 0}|${target.mal ?: 0}|${target.kitsu ?: 0}"
        if (!bypassCache) infoCache.get(infoKey)?.let { return it }
        val titles = LinkedHashSet<String>()
        var year = 0
        val anilistId = target.anilist?.takeIf { it > 0 }
        val malId = target.mal?.takeIf { it > 0 }
        if (anilistId != null || malId != null) {
            val idNum = anilistId ?: malId ?: 0
            val idExpr = if (anilistId != null) "id:$idNum" else "idMal:$idNum"
            val query = "query(\$id:Int){Media($idExpr,type:ANIME){title{english romaji}seasonYear startDate{year}}}"
            val body = JSONObject()
                .put("query", query)
                .put("variables", JSONObject().put("id", idNum))
                .toString()
            val response = http.fetch(
                anilist,
                ANILIST_HEADERS,
                method = "POST",
                body = body,
                timeoutMs = REQUEST_TIMEOUT_MS,
                maxBytes = 512 * 1024,
            )
            if (response == null) {
                markStageNetworkFailure("titles")
            } else if (!response.ok) {
                markScrapeFailure("titles HTTP ${response.code}", httpCode = response.code)
            } else {
                val md = runCatching {
                    JSONObject(response.text).optJSONObject("data")?.optJSONObject("Media")
                }.getOrNull()
                if (md != null) {
                    val titleObj = md.optJSONObject("title")
                    addTitle(titles, titleObj?.str("english"))
                    addTitle(titles, titleObj?.str("romaji"))
                    year = md.intField("seasonYear")?.takeIf { it > 0 }
                        ?: md.optJSONObject("startDate")?.intField("year")?.takeIf { it > 0 }
                        ?: 0
                }
            }
        }
        val kitsuId = target.kitsu?.takeIf { it > 0 }
        if (titles.isEmpty() && kitsuId != null) {
            // If AniList already reported a failure, keep that detail when the Kitsu fallback also fails.
            val tracker = kotlin.coroutines.coroutineContext[ScrapeErrorTracker]
            val preservePrimaryFailure = tracker?.lastDetail != null || tracker?.lastHttpCode != null
            val response = http.fetch(
                "$kitsuBase/anime/$kitsuId",
                KITSU_HEADERS,
                timeoutMs = REQUEST_TIMEOUT_MS,
                maxBytes = 512 * 1024,
            )
            if (response == null) {
                if (!preservePrimaryFailure) markStageNetworkFailure("titles")
            } else if (!response.ok) {
                if (!preservePrimaryFailure) {
                    markScrapeFailure("titles HTTP ${response.code}", httpCode = response.code)
                }
            } else {
                val attr = runCatching {
                    JSONObject(response.text).optJSONObject("data")?.optJSONObject("attributes")
                }.getOrNull()
                if (attr != null) {
                    val titlesObj = attr.optJSONObject("titles")
                    addTitle(titles, titlesObj?.str("en"))
                    addTitle(titles, attr.str("canonicalTitle"))
                    addTitle(titles, titlesObj?.str("en_jp"))
                    year = attr.str("startDate")?.take(4)?.toIntOrNull() ?: 0
                }
            }
        }
        val info = Info(titles.distinct(), year)
        if (info.titles.isNotEmpty()) infoCache.put(infoKey, info)
        return info
    }

    private fun addTitle(out: MutableSet<String>, value: String?) {
        val trimmed = value?.trim()?.takeIf { it.isNotBlank() } ?: return
        out += trimmed
    }

    // ---- search + entry matching ----------------------------------------------------------------

    private suspend fun findEntry(info: Info, wantMovie: Boolean, bypassCache: Boolean): Entry? {
        val wanted = info.titles.map(::anizoneNorm).filter { it.isNotEmpty() }.toSet()
        if (wanted.isEmpty()) return null
        val bases = ArrayList<String>()
        for (title in info.titles) {
            val stripped = anizoneStripSeason(title)
            if (stripped.isNotEmpty() && stripped !in bases) bases += stripped
        }
        val queries = (info.titles + bases.filter { it !in info.titles })
            .filter { it.isNotBlank() }
            .distinct()
            .take(4)
        for (query in queries) {
            val items = search(query, bypassCache) ?: continue
            val candidates = if (wantMovie) {
                items.filter { it.type.contains("movie", ignoreCase = true) }
            } else {
                items
            }
            val exact = candidates.filter { entry -> entry.aliases.any { it in wanted } }
            if (exact.isNotEmpty()) {
                if (info.year > 0) {
                    exact.firstOrNull { it.startYear == info.year }?.let { return it }
                }
                return exact.first()
            }
            // Season/cour entries use the franchise title ("Jujutsu Kaisen (2023)"): accept a
            // base-title hit only when the start year matches.
            val baseNorm = anizoneNorm(query)
            if (baseNorm.isNotEmpty() && info.year > 0) {
                candidates.firstOrNull { entry ->
                    entry.startYear == info.year && entry.aliases.any { it.startsWith(baseNorm) }
                }?.let { return it }
            }
        }
        return null
    }

    private suspend fun search(query: String, bypassCache: Boolean): List<Entry>? {
        val key = "search|$query"
        if (!bypassCache) searchCache.get(key)?.let { return it }
        val url = "$base/anime?search=${encodeQuery(query)}&sort=title-asc"
        val html = fetchText(url, SITE_HEADERS, stage = "search", timeoutMs = REQUEST_TIMEOUT_MS, maxBytes = 1024 * 1024)
            ?: return null
        val raw = embedded(html, SEARCH_MARKER) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: run {
            markScrapeFailure("search malformed JSON")
            return null
        }
        val out = ArrayList<Entry>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val slug = item.str("slug")?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val aliases = LinkedHashSet<String>()
            item.str("main_title")?.let { aliases += it }
            item.optJSONObject("title_list")?.let { list ->
                list.keys().forEach { keyName -> list.str(keyName)?.let { aliases += it } }
            }
            val normalized = aliases.map(::anizoneNorm).filter { it.isNotEmpty() }
            if (normalized.isEmpty()) continue
            out += Entry(
                slug = slug,
                type = item.str("type").orEmpty(),
                aliases = normalized,
                startYear = item.intField("start_year") ?: 0,
            )
        }
        searchCache.put(key, out)
        return out
    }

    // ---- watch page + subtitles + master probe --------------------------------------------------

    private suspend fun fetchEpisode(slug: String, episode: Int, bypassCache: Boolean): EpisodeData? {
        val key = "$slug|$episode"
        if (!bypassCache) episodeCache.get(key)?.let { return it }
        val html = fetchText(
            "$base/anime/${slug.trim()}/$episode",
            SITE_HEADERS,
            stage = "episode",
            timeoutMs = REQUEST_TIMEOUT_MS,
            maxBytes = 1024 * 1024,
        ) ?: return null
        val raw = embedded(html, PLAYER_MARKER) ?: return null
        val player = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val src = player.str("src")?.trim()?.takeIf { isHttpUrl(it) } ?: return null
        val data = EpisodeData(src, parseSubtitles(player))
        episodeCache.put(key, data)
        return data
    }

    private fun parseSubtitles(player: JSONObject): List<ScraperSubtitle> {
        val array = player.optJSONArray("subtitles") ?: return emptyList()
        val out = ArrayList<ScraperSubtitle>()
        val seen = HashSet<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val file = item.str("file")?.trim() ?: continue
            if (!isHttpUrl(file) || !seen.add(file)) continue
            val label = (item.str("title") ?: item.str("language") ?: "Subtitle").trim().ifBlank { "Subtitle" }
            val lang = anizoneSubtitleLang(item.str("language"), label)
            out += ScraperSubtitle(
                id = "anizone-sub-${out.size}",
                url = file,
                lang = lang,
                addonName = "AniZone",
                addonLogo = null,
                isStreamProvided = true,
                headers = PLAYBACK_HEADERS,
                label = label,
            )
        }
        // Keep English first for pickers while preserving site order inside each group.
        val sorted = out.sortedBy { if (it.lang == "en") 0 else 1 }
        return sorted.mapIndexed { index, sub -> sub.copy(id = "anizone-sub-$index") }
    }

    private suspend fun buildResult(data: EpisodeData): ScraperResult {
        val master = http.fetch(
            data.src,
            PLAYBACK_HEADERS,
            timeoutMs = MASTER_TIMEOUT_MS,
            maxBytes = 512 * 1024,
        )
        val summary = master?.takeIf { it.ok }
            ?.text
            ?.takeIf { it.contains("#EXTM3U") }
            ?.let(::parseHlsMaster)
        val audio = summary?.audioLanguages?.takeIf { it.isNotEmpty() } ?: listOf("Japanese")
        val quality = summary?.let { hlsQualityLabel(it.maxWidth, it.maxHeight) } ?: "Auto"
        val multi = audio.size > 1
        return ScraperResult(
            title = "AniZone · ${audio.joinToString(" + ")} · HLS",
            name = "AniZone · ${if (multi) "Multi-audio" else audio.first()} · $quality",
            url = data.src,
            quality = quality,
            language = if (multi) "Multi-audio (${audio.joinToString(" + ")})" else audio.first(),
            provider = "AniZone",
            type = "hls",
            mimeType = "application/vnd.apple.mpegurl",
            headers = PLAYBACK_HEADERS,
            subtitles = data.subtitles,
        )
    }

    private suspend fun fetchText(
        url: String,
        headers: Map<String, String>,
        stage: String,
        timeoutMs: Long,
        maxBytes: Int = 1024 * 1024,
    ): String? {
        val response = http.fetch(url, headers, timeoutMs = timeoutMs, maxBytes = maxBytes) ?: run {
            markStageNetworkFailure(stage)
            return null
        }
        if (!response.ok) {
            markScrapeFailure("$stage HTTP ${response.code}", httpCode = response.code)
            return null
        }
        return response.text
    }

    private fun embedded(html: String, marker: Regex): String? {
        var i = (marker.find(html) ?: return null).range.last + 1
        val raw = StringBuilder()
        while (i < html.length) {
            val c = html[i]
            if (c == '\'') return anizoneUnescapeJs(raw.toString())
            if (c == '\\' && i + 1 < html.length) {
                val next = html[i + 1]
                raw.append('\\').append(next)
                when {
                    next == 'u' && i + 5 < html.length -> {
                        raw.append(html, i + 2, i + 6)
                        i += 6
                    }
                    next == 'x' && i + 3 < html.length -> {
                        raw.append(html, i + 2, i + 4)
                        i += 4
                    }
                    else -> i += 2
                }
            } else {
                raw.append(c)
                i++
            }
        }
        return null
    }

    private data class Target(
        val mal: Int?,
        val anilist: Int?,
        val kitsu: Int?,
        val episode: Int,
    )

    private data class Info(val titles: List<String>, val year: Int)

    private data class Entry(
        val slug: String,
        val type: String,
        val aliases: List<String>,
        val startYear: Int,
    )

    private data class EpisodeData(val src: String, val subtitles: List<ScraperSubtitle>)

    private companion object {
        const val REQUEST_TIMEOUT_MS = 6_000L
        const val MASTER_TIMEOUT_MS = 5_000L
        const val ANIZONE_BASE = "https://anizone.to"
        const val ARM_BASE = "https://arm.haglund.dev/api/v2"
        const val ANILIST_URL = "https://graphql.anilist.co"
        const val KITSU_BASE = "https://kitsu.io/api/edge"
        const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        val TMDB_ID_RX = Regex("^\\d+$")
        val PREFIXED_ID_RX = Regex("^(kitsu|anilist|mal|myanimelist):(\\d+)", RegexOption.IGNORE_CASE)
        val SITE_HEADERS = mapOf(
            "User-Agent" to UA,
            "Accept" to "text/html,application/json,*/*",
        )
        val PLAYBACK_HEADERS = mapOf("User-Agent" to UA)
        val JSON_HEADERS = mapOf(
            "User-Agent" to UA,
            "Accept" to "application/json",
        )
        val ANILIST_HEADERS = mapOf(
            "User-Agent" to UA,
            "Content-Type" to "application/json",
            "Accept" to "application/json",
        )
        val KITSU_HEADERS = mapOf(
            "User-Agent" to UA,
            "Accept" to "application/vnd.api+json",
        )
        val SEARCH_MARKER = Regex("items\\s*:\\s*JSON\\.parse\\('")
        val PLAYER_MARKER = Regex("vidstackPlayer\\s*\\(\\s*JSON\\.parse\\('")

        fun encodeQuery(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        fun isHttpUrl(value: String): Boolean =
            value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)

        fun JSONObject.intField(name: String): Int? {
            if (!has(name) || isNull(name)) return null
            return when (val v = opt(name)) {
                is Number -> v.toInt()
                is String -> v.trim().toIntOrNull()
                else -> null
            }
        }
    }
}

private val ANIZONE_STRIP_SEASON_RX = Regex(
    "\\s*(season\\s*\\d+|\\d+(?:st|nd|rd|th)\\s+season|part\\s*\\d+|cour\\s*\\d+)\\s*$",
    RegexOption.IGNORE_CASE,
)

private val ANIZONE_LANG_KEYWORDS = listOf(
    "english" to "en", "japanese" to "ja", "german" to "de", "spanish" to "es",
    "french" to "fr", "portuguese" to "pt", "italian" to "it", "arabic" to "ar",
    "russian" to "ru", "indonesian" to "id", "hindi" to "hi", "korean" to "ko",
    "chinese" to "zh",
)

/** Normalized title comparison key used by AniZone search matching (mirrors upstream `norm`). */
internal fun anizoneNorm(s: String): String =
    s.lowercase(Locale.US).replace("&", "and").filter { it in 'a'..'z' || it in '0'..'9' }

/** Strips trailing season/cour markers so "Jujutsu Kaisen Season 2" also searches "Jujutsu Kaisen". */
internal fun anizoneStripSeason(s: String): String =
    s.replace(ANIZONE_STRIP_SEASON_RX, "").trim()

/** Undoes JavaScript string-literal escaping (`\\/`, `\\uXXXX`, `\\xXX`, `\\n`, ...). */
internal fun anizoneUnescapeJs(raw: String): String {
    val out = StringBuilder(raw.length)
    var i = 0
    while (i < raw.length) {
        val c = raw[i]
        if (c != '\\') {
            out.append(c)
            i++
            continue
        }
        val next = raw.getOrNull(i + 1) ?: break
        when (next) {
            'u' -> {
                val hex = raw.substring(i + 2, minOf(i + 6, raw.length))
                val code = hex.toIntOrNull(16)
                if (code != null && hex.length == 4) {
                    out.append(code.toChar())
                    i += 6
                } else {
                    out.append(next)
                    i += 2
                }
            }
            'x' -> {
                val hex = raw.substring(i + 2, minOf(i + 4, raw.length))
                val code = hex.toIntOrNull(16)
                if (code != null && hex.length == 2) {
                    out.append(code.toChar())
                    i += 4
                } else {
                    out.append(next)
                    i += 2
                }
            }
            'n' -> { out.append('\n'); i += 2 }
            'r' -> { out.append('\r'); i += 2 }
            't' -> { out.append('\t'); i += 2 }
            'b' -> { out.append('\b'); i += 2 }
            'f' -> { out.append('\u000C'); i += 2 }
            else -> { out.append(next); i += 2 }
        }
    }
    return out.toString()
}

/** Resolves a subtitle language code from a site language field/label; English-first sorting uses this. */
internal fun anizoneSubtitleLang(rawLanguage: String?, label: String): String {
    val raw = rawLanguage?.trim()?.lowercase(Locale.US).orEmpty()
    if (raw.isNotEmpty()) {
        ScraperLanguage.subtitleLanguageCode(raw)?.let { return it }
        if (raw.length == 2 && raw.all { it in 'a'..'z' }) return raw
    }
    ScraperLanguage.subtitleLanguageCode(label)?.let { return it }
    val lowerLabel = label.lowercase(Locale.US)
    for ((name, code) in ANIZONE_LANG_KEYWORDS) {
        if (lowerLabel.contains(name)) return code
    }
    if (raw.length >= 2) return raw.take(2)
    return "und"
}
