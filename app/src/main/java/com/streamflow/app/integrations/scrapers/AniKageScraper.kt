// Adapted from upstream GPLv3 native scrapers (see THIRD_PARTY_NOTICES.md). Plain HTTP/JSON parsing only.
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
 * AniKage (anikage.cc), anime only. Plain JSON API: browse -> episodes -> episode servers ->
 * per-server sources. Each usable source token becomes an HLS master on the `og.bakayaro.live`
 * proxy (`/m3u8/{token}`), and its VTT subtitles live at `/stream/{file}`. The proxy checks
 * `Referer`/`Origin: https://anikage.cc`; subtitle requests from this host also need that pair.
 * Both `sub` and `dub` source variants are fetched and deduplicated, and the master playlist is
 * probed for resolution/audio languages before returning a result. Plain HTTP only: no browser/JS,
 * login, CAPTCHA, or DRM bypass.
 */
class AniKageScraper(
    private val http: ScraperHttp,
    baseUrl: String = ANIKAGE_BASE,
    proxyBaseUrl: String = ANIKAGE_PROXY_BASE,
) : NativeScraper {
    override val id = "streamflow-anikage"
    override val name = "StreamFlow · AniKage"
    override val description = "AniKage HLS (anime, sub/dub, multi-subtitles)"
    override val budgetMs = 32_000L

    private val base = baseUrl.trimEnd('/')
    private val proxyBase = proxyBaseUrl.trimEnd('/')

    private val searchCache = BoundedTtlCache<String, List<Candidate>>(maxEntries = 32, ttlMs = 5 * 60_000L)
    private val episodesCache = BoundedTtlCache<String, List<Episode>>(maxEntries = 24, ttlMs = 5 * 60_000L)
    private val serversCache = BoundedTtlCache<String, List<Server>>(maxEntries = 32, ttlMs = 5 * 60_000L)
    private val sourcesCache = BoundedTtlCache<String, List<RawSource>>(maxEntries = 48, ttlMs = 5 * 60_000L)

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
        try {
            val result = withTimeoutOrNull(budgetMs - 1_000L) { run(req) }
            if (result == null) {
                markScrapeFailure("AniKage timed out", timeout = true)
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
        val meta = metadata(req)
        if (meta.titles.isEmpty()) return emptyList()

        val scoringTitles = aniKageScoringTitles(meta.titles, req)
        var best: Candidate? = null
        var searchSucceeded = false
        for (query in aniKageSearchQueries(meta.titles, req)) {
            val candidates = search(query, req.bypassCache) ?: continue
            searchSucceeded = true
            if (candidates.isEmpty()) continue
            val chosen = candidates.maxByOrNull { aniKageCandidateScore(it, scoringTitles, meta.year, req) }
            if (chosen != null && aniKageCandidateScore(chosen, scoringTitles, meta.year, req) >= MIN_MATCH_SCORE) {
                best = chosen
                break
            }
        }
        val candidate = best ?: run {
            if (!searchSucceeded && coroutineContextTracker()?.lastDetail.isNullOrBlank()) {
                markScrapeFailure("search request failed")
            }
            return emptyList()
        }
        val slug = encodeSegment(candidate.slug)

        val episodes = fetchEpisodes(slug, req.bypassCache) ?: return emptyList()
        val isMovie = req.isMovie || candidate.format == "movie"
        val episodeNumber = resolveEpisodeNumber(episodes, req, isMovie, candidate) ?: return emptyList()
        val servers = fetchServers(slug, episodeNumber, req.bypassCache) ?: return emptyList()
        if (servers.isEmpty()) return emptyList()

        val displayTitle = candidate.titles.firstOrNull() ?: meta.titles.first()
        val episodeTag = if (isMovie) {
            ""
        } else {
            String.format(Locale.US, " S%02dE%02d", req.season.coerceAtLeast(1), req.episode.coerceAtLeast(1))
        }

        val variants = servers
            .flatMap { server -> server.subTypes.map { subType -> Variant(server, subType) } }
            .take(MAX_VARIANTS)
        val sourceBatches = parallelUntil(variants, timeoutMs = 9_000L, maxConcurrency = 4, overallTimeoutMs = 11_000L) { variant ->
            fetchSources(slug, episodeNumber, variant, req.bypassCache)
        }
        val uniqueSources = sourceBatches.flatten().distinctBy { it.url }.take(MAX_SOURCES)
        if (uniqueSources.isEmpty()) return emptyList()

        val resolved = parallelUntil(uniqueSources, timeoutMs = 8_000L, maxConcurrency = 4, overallTimeoutMs = 10_000L) { source ->
            resolveSource(source, displayTitle + episodeTag)
        }
        return resolved
            .sortedWith(compareBy({ hlsQualitySortRank(it.quality) }, { it.name.orEmpty() }))
            .take(MAX_RESULTS)
    }

    private suspend fun metadata(req: ScrapeRequest): Meta {
        val details = if (TMDB_ID_RX.matches(req.tmdbId)) {
            withTimeoutOrNull(2_500L) { http.tmdbDetails(if (req.isMovie) "movie" else "tv", req.tmdbId) }
        } else {
            null
        }
        val titles = LinkedHashSet<String>()
        details?.let { d ->
            listOf("title", "name", "original_title", "original_name").forEach { key ->
                d.str(key)?.trim()?.takeIf { it.isNotBlank() }?.let { titles += it }
            }
        }
        req.title.trim().takeIf { it.isNotBlank() }?.let { titles += it }
        val year = (details?.str("release_date") ?: details?.str("first_air_date"))
            ?.take(4)
            ?.toIntOrNull()
            ?: req.year
        return Meta(titles.toList(), year)
    }

    private suspend fun search(query: String, bypassCache: Boolean): List<Candidate>? {
        val cacheKey = "search|$query"
        if (!bypassCache) searchCache.get(cacheKey)?.let { return it }
        val url = "$base/api/media/anime/browse?q=${encodeQuery(query)}&limit=$SEARCH_LIMIT"
        val text = fetchText(url, apiHeaders(null), timeoutMs = SEARCH_TIMEOUT_MS, stage = "search")
            ?: return null
        val root = runCatching { JSONObject(text) }.getOrNull() ?: run {
            markScrapeFailure("search malformed JSON")
            return null
        }
        val data = root.optJSONArray("data") ?: root.optJSONArray("results") ?: run {
            markScrapeFailure("search malformed response")
            return null
        }
        val out = ArrayList<Candidate>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val slug = item.str("slug")?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val titles = parseTitles(item)
            if (titles.isEmpty()) continue
            val year = item.optInt("year", 0).takeIf { it > 0 } ?: item.str("year")?.toIntOrNull()
            val format = item.str("format")?.trim()?.lowercase(Locale.US)
                ?: item.str("type")?.trim()?.lowercase(Locale.US)
                ?: ""
            out += Candidate(slug, titles, year, format)
        }
        searchCache.put(cacheKey, out)
        return out
    }

    private suspend fun fetchEpisodes(slug: String, bypassCache: Boolean): List<Episode>? {
        if (!bypassCache) episodesCache.get(slug)?.let { return it }
        val text = fetchText(
            "$base/api/media/anime/$slug/episodes",
            apiHeaders(slug),
            timeoutMs = EPISODES_TIMEOUT_MS,
            stage = "episodes",
            maxBytes = 4 * 1024 * 1024,
        ) ?: return null
        val trimmed = text.trim()
        val array = if (trimmed.startsWith("[")) {
            runCatching { JSONArray(trimmed) }.getOrNull()
        } else {
            runCatching {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("episodes") ?: obj.optJSONArray("data")
            }.getOrNull()
        } ?: run {
            markScrapeFailure("episodes malformed JSON")
            return null
        }
        val parsed = parseEpisodes(array)
        episodesCache.put(slug, parsed)
        return parsed
    }

    private suspend fun fetchServers(
        slug: String,
        episodeNumber: Int,
        bypassCache: Boolean,
    ): List<Server>? {
        val cacheKey = "$slug#$episodeNumber"
        if (!bypassCache) serversCache.get(cacheKey)?.let { return it }
        val text = fetchText(
            "$base/api/media/anime/$slug/episodes/$episodeNumber/servers",
            apiHeaders(slug),
            timeoutMs = SERVERS_TIMEOUT_MS,
            stage = "servers",
        ) ?: return null
        val root = runCatching { JSONObject(text) }.getOrNull() ?: run {
            markScrapeFailure("servers malformed JSON")
            return null
        }
        val array = root.optJSONArray("servers") ?: root.optJSONArray("data") ?: run {
            markScrapeFailure("servers malformed response")
            return null
        }
        val out = ArrayList<Server>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.optBoolean("embed", false)) continue
            val id = item.str("id")?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val label = item.str("label")?.trim()?.takeIf { it.isNotBlank() }
            val subTypes = item.optJSONArray("subTypes")?.let { types ->
                (0 until types.length())
                    .mapNotNull { index ->
                        types.optString(index).trim().lowercase(Locale.US).takeIf { it.isNotBlank() }
                    }
                    .distinct()
            }.orEmpty().ifEmpty { listOf("sub") }
            out += Server(id, label, subTypes)
            if (out.size >= MAX_SERVERS) break
        }
        serversCache.put(cacheKey, out)
        return out
    }

    private suspend fun fetchSources(
        slug: String,
        episodeNumber: Int,
        variant: Variant,
        bypassCache: Boolean,
    ): List<RawSource>? {
        val cacheKey = "$slug#$episodeNumber#${variant.server.id}#${variant.subType}"
        if (!bypassCache) sourcesCache.get(cacheKey)?.let { return it }
        val provider = encodeQuery(variant.server.id)
        val typeQuery = if (variant.subType == "sub") "" else "&type=${encodeQuery(variant.subType)}"
        val url = "$base/api/media/anime/$slug/episodes/$episodeNumber/sources?provider=$provider$typeQuery"
        val text = fetchText(url, apiHeaders(slug), timeoutMs = SOURCES_TIMEOUT_MS, stage = "sources")
            ?: return null
        val root = runCatching { JSONObject(text) }.getOrNull() ?: run {
            markScrapeFailure("sources malformed JSON")
            return null
        }
        val sources = root.optJSONArray("sources") ?: run {
            markScrapeFailure("sources malformed response")
            return null
        }
        val subtitles = parseAniKageSubtitles(root)
        val out = ArrayList<RawSource>()
        val serverName = variant.server.displayName()
        for (i in 0 until sources.length()) {
            val item = sources.optJSONObject(i) ?: continue
            val raw = item.str("url")?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val streamUrl = aniKageProxyStreamUrl(raw, proxyBase)
            if (!isHttpUrl(streamUrl)) continue
            out += RawSource(streamUrl, serverName, variant.subType, subtitles)
            if (out.size >= MAX_SOURCES_PER_VARIANT) break
        }
        sourcesCache.put(cacheKey, out)
        return out
    }

    private suspend fun resolveSource(source: RawSource, title: String): ScraperResult? {
        val response = http.fetch(
            source.url,
            PLAYBACK_HEADERS,
            timeoutMs = PROXY_TIMEOUT_MS,
            maxBytes = 512 * 1024,
        ) ?: run {
            markStageNetworkFailure("proxy")
            return null
        }
        if (!response.ok) {
            markScrapeFailure("proxy HTTP ${response.code}", httpCode = response.code)
            return null
        }
        if (!response.text.contains("#EXTM3U")) {
            markScrapeFailure("proxy malformed playlist")
            return null
        }
        val summary = parseHlsMaster(response.text)
        val quality = hlsQualityLabel(summary.maxWidth, summary.maxHeight) ?: "1080p"
        val language = when {
            summary.audioLanguages.size >= 2 -> summary.audioLanguages.joinToString(", ")
            summary.audioLanguages.size == 1 -> summary.audioLanguages.first()
            source.subType == "dub" -> "English"
            else -> "Japanese"
        }
        val subTypeLabel = when (source.subType) {
            "sub" -> "Sub"
            "dub" -> "Dub"
            else -> source.subType.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
            }
        }
        return ScraperResult(
            title = title,
            name = "AniKage · ${source.serverName} · $subTypeLabel · $quality",
            url = source.url,
            quality = quality,
            language = language,
            provider = "AniKage",
            type = "hls",
            mimeType = "application/vnd.apple.mpegurl",
            headers = PLAYBACK_HEADERS,
            subtitles = source.subtitles,
        )
    }

    private suspend fun fetchText(
        url: String,
        headers: Map<String, String>,
        timeoutMs: Long,
        stage: String,
        maxBytes: Int = 2 * 1024 * 1024,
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

    private fun apiHeaders(slug: String?): Map<String, String> = mapOf(
        "User-Agent" to UA,
        "Accept" to "application/json, text/plain, */*",
        "Referer" to if (slug != null) "$base/anime/watch/$slug" else "$base/browse",
        "Origin" to base,
    )

    private fun parseTitles(item: JSONObject): List<String> {
        val out = LinkedHashSet<String>()
        val titleObj = item.optJSONObject("title")
        if (titleObj != null) {
            listOf("english", "romaji", "native").forEach { key ->
                titleObj.str(key)?.trim()?.takeIf { it.isNotBlank() }?.let { out += it }
            }
        } else {
            item.str("title")?.trim()?.takeIf { it.isNotBlank() }?.let { out += it }
            item.str("name")?.trim()?.takeIf { it.isNotBlank() }?.let { out += it }
        }
        return out.toList()
    }

    private fun parseEpisodes(array: JSONArray): List<Episode> {
        val out = ArrayList<Episode>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val number = item.optInt("number", 0).takeIf { it > 0 } ?: continue
            val seasonNumber = item.optInt("seasonNumber", 0).takeIf { it > 0 }
                ?: item.optInt("season", 0).takeIf { it > 0 }
            val episodeInSeason = item.optInt("episodeInSeason", 0).takeIf { it > 0 }
                ?: item.optInt("episode", 0).takeIf { it > 0 }
            out += Episode(number, seasonNumber, episodeInSeason)
        }
        return out
    }

    private fun resolveEpisodeNumber(
        episodes: List<Episode>?,
        req: ScrapeRequest,
        isMovie: Boolean,
        candidate: Candidate,
    ): Int? {
        val season = req.season.coerceAtLeast(1)
        val episode = req.episode.coerceAtLeast(1)
        if (isMovie) return episodes?.firstOrNull()?.number ?: 1
        if (episodes == null) {
            return if (season == 1 || candidateHasSeason(candidate, season)) episode else null
        }
        if (episodes.isEmpty()) return null
        val exact = episodes.firstOrNull { ep ->
            ep.seasonNumber == season && (ep.episodeInSeason ?: ep.number) == episode
        }
        if (exact != null) return exact.number
        if (season == 1 || candidateHasSeason(candidate, season)) {
            val flexible = episodes.firstOrNull { ep ->
                ep.episodeInSeason == episode || ep.number == episode
            }
            if (flexible != null) return flexible.number
        }
        return null
    }

    private fun parseAniKageSubtitles(root: JSONObject): List<ScraperSubtitle> {
        val array = root.optJSONArray("subtitles") ?: return emptyList()
        val out = ArrayList<ScraperSubtitle>()
        val seen = HashSet<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val file = item.str("file") ?: item.str("url") ?: continue
            val url = aniKageProxySubtitleUrl(file, proxyBase)
            if (!isHttpUrl(url) || !seen.add(url)) continue
            val rawLabel = item.str("label") ?: item.str("language") ?: item.str("lang") ?: "Subtitle"
            val code = ScraperLanguage.subtitleLanguageCode(rawLabel)
            val label = if (code != null) audioLanguageName(rawLabel, rawLabel) ?: rawLabel else rawLabel
            out += ScraperSubtitle(
                id = "anikage-${code ?: "und"}-${out.size}",
                url = url,
                lang = code ?: "und",
                addonName = "AniKage",
                addonLogo = null,
                isStreamProvided = true,
                headers = PLAYBACK_HEADERS,
                label = label,
            )
        }
        return out
    }

    private data class Meta(val titles: List<String>, val year: Int?)

    private data class Episode(
        val number: Int,
        val seasonNumber: Int?,
        val episodeInSeason: Int?,
    )

    private data class Server(
        val id: String,
        val label: String?,
        val subTypes: List<String>,
    ) {
        fun displayName(): String = label ?: id.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
        }
    }

    private data class Variant(val server: Server, val subType: String)

    private data class RawSource(
        val url: String,
        val serverName: String,
        val subType: String,
        val subtitles: List<ScraperSubtitle>,
    )

    private suspend fun coroutineContextTracker(): ScrapeErrorTracker? =
        kotlin.coroutines.coroutineContext[ScrapeErrorTracker]

    private companion object {
        const val ANIKAGE_BASE = "https://anikage.cc"
        const val ANIKAGE_PROXY_BASE = "https://og.bakayaro.live"
        const val MAX_RESULTS = 12
        const val MAX_SERVERS = 2
        const val MAX_VARIANTS = 4
        const val MAX_SOURCES_PER_VARIANT = 2
        const val MAX_SOURCES = 8
        const val SEARCH_LIMIT = 15
        const val MIN_MATCH_SCORE = 0.45
        const val SEARCH_TIMEOUT_MS = 6_000L
        const val EPISODES_TIMEOUT_MS = 8_000L
        const val SERVERS_TIMEOUT_MS = 6_000L
        const val SOURCES_TIMEOUT_MS = 7_000L
        const val PROXY_TIMEOUT_MS = 6_000L
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        val TMDB_ID_RX = Regex("^\\d+$")
        val PLAYBACK_HEADERS = mapOf(
            "User-Agent" to UA,
            "Referer" to "https://anikage.cc/",
            "Origin" to "https://anikage.cc",
        )
    }
}

private data class Candidate(
    val slug: String,
    val titles: List<String>,
    val year: Int?,
    val format: String,
)

internal fun aniKageProxyStreamUrl(raw: String, proxyBase: String): String {
    val token = raw.trim()
    if (token.isEmpty()) return ""
    if (token.contains("://")) return if (isHttpUrl(token)) token else ""
    return proxyBase.trimEnd('/') + "/m3u8/" + token.trimStart('/')
}

internal fun aniKageProxySubtitleUrl(raw: String, proxyBase: String): String {
    val file = raw.trim()
    if (file.isEmpty()) return ""
    if (file.contains("://")) return if (isHttpUrl(file)) file else ""
    return proxyBase.trimEnd('/') + "/stream/" + file.trimStart('/')
}

internal fun aniKageTitleScore(queryTitles: List<String>, candidateTitles: List<String>): Double {
    var best = 0.0
    for (queryTitle in queryTitles) {
        val q = normalizeAniKageTitle(queryTitle)
        if (q.isEmpty()) continue
        val qWords = q.split(' ').filter { it.isNotEmpty() }.toSet()
        for (candidateTitle in candidateTitles) {
            val c = normalizeAniKageTitle(candidateTitle)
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

private fun aniKageCandidateScore(
    candidate: Candidate,
    scoringTitles: List<String>,
    metaYear: Int?,
    req: ScrapeRequest,
): Double {
    var score = aniKageTitleScore(scoringTitles, candidate.titles + candidate.slug)
    val requestedSeason = !req.isMovie && req.season > 1 && candidateHasSeason(candidate, req.season)
    if (metaYear != null && candidate.year != null) {
        val diff = abs(metaYear - candidate.year)
        if (diff == 0) {
            score *= 1.15
        } else if (diff > 2 && !requestedSeason) {
            score *= if (req.isMovie) 0.7 else 0.9
        }
    }
    if (req.isMovie && candidate.format.isNotEmpty() && candidate.format != "movie") score *= 0.4
    if (!req.isMovie && candidate.format == "movie") score *= 0.4
    if (!req.isMovie && req.season > 1) {
        if (requestedSeason) {
            score *= 1.5
        } else if (candidate.titles.any { aniKageTitleHasOtherSeason(it, req.season) }) {
            score *= 0.25
        }
    }
    return score
}

private fun aniKageScoringTitles(titles: List<String>, req: ScrapeRequest): List<String> {
    val out = LinkedHashSet<String>()
    out += titles
    if (!req.isMovie && req.season > 1) {
        for (title in titles) {
            val clean = cleanAniKageQuery(title)
            if (clean.length >= 2) {
                out += "$clean Season ${req.season}"
                out += "$clean ${ordinal(req.season)} Season"
                out += "$clean S${req.season}"
            }
        }
    }
    return out.toList()
}

private fun aniKageSearchQueries(titles: List<String>, req: ScrapeRequest): List<String> {
    val out = LinkedHashSet<String>()
    val cleaned = titles.map(::cleanAniKageQuery).filter { it.length >= 2 }.distinct()
    if (!req.isMovie && req.season > 1) {
        for (clean in cleaned) {
            out += "$clean Season ${req.season}"
            out += "$clean ${ordinal(req.season)} Season"
        }
    }
    out += cleaned
    return out.take(2)
}

private fun candidateHasSeason(candidate: Candidate, season: Int): Boolean =
    candidate.titles.any { aniKageTitleHasSeason(it, season) } || aniKageTitleHasSeason(candidate.slug, season)

private fun aniKageTitleHasSeason(title: String, season: Int): Boolean {
    val normalized = normalizeAniKageTitle(title)
    if (normalized.isEmpty()) return false
    return Regex("\\b(?:season\\s+$season|${ordinal(season)}\\s+season|s$season)\\b").containsMatchIn(normalized)
}

private fun aniKageTitleHasOtherSeason(title: String, season: Int): Boolean {
    val normalized = normalizeAniKageTitle(title)
    if (normalized.isEmpty()) return false
    val numbers = Regex("\\b(?:season\\s+(\\d+)|(\\d+)(?:st|nd|rd|th)\\s+season)\\b")
        .findAll(normalized)
        .mapNotNull { it.groupValues[1].toIntOrNull() ?: it.groupValues[2].toIntOrNull() }
        .toList()
    return numbers.any { it != season }
}

private fun normalizeAniKageTitle(raw: String): String {
    val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFKD)
    return decomposed
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.US)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
}

private fun cleanAniKageQuery(raw: String): String =
    raw.replace(Regex("[^\\p{L}\\p{N}\\s]+"), " ").replace(Regex("\\s+"), " ").trim()

private fun ordinal(n: Int): String {
    val suffix = if (n % 100 in 11..13) {
        "th"
    } else {
        when (n % 10) {
            1 -> "st"
            2 -> "nd"
            3 -> "rd"
            else -> "th"
        }
    }
    return "$n$suffix"
}

private fun encodeQuery(raw: String): String =
    runCatching { URLEncoder.encode(raw, "UTF-8").replace("+", "%20") }.getOrDefault(raw)

private fun encodeSegment(raw: String): String =
    runCatching { URLEncoder.encode(raw, "UTF-8").replace("+", "%20") }.getOrDefault(raw)

private fun isHttpUrl(url: String): Boolean =
    url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)
