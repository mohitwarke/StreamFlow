// Adapted from upstream GPLv3 native scrapers (see THIRD_PARTY_NOTICES.md). Plain HTTP/JSON/HTML parsing only.
package com.streamflow.app.integrations.scrapers

import java.net.URLDecoder
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * KickAssAnime (kaa.al), anime only. Plain JSON API: `POST /api/fsearch` -> `GET /api/show/{slug}` ->
 * episodes page -> episode servers. Each HLS server's CatStream player page is fetched and parsed for
 * its current manifest (e.g. `bl.krussdomi.com/playlist/{hash}/master.m3u8`), falling back to the
 * legacy `hls.krussdomi.com/manifest/{id}/master.m3u8` mapping. Master, variants, and segments require
 * `Referer` + `Origin: https://krussdomi.com` (403 without both).
 * Plain HTTP only: no browser/JS, login, CAPTCHA, or DRM bypass.
 */
class KickAssAnimeScraper(
    private val http: ScraperHttp,
    baseUrl: String = KAA_BASE,
    hlsBaseUrl: String = KAA_HLS_BASE,
) : NativeScraper {
    override val id = "streamflow-kickassanime"
    override val name = "StreamFlow · KickAssAnime"
    override val description = "KickAssAnime HLS (anime, up to 1080p, Japanese / English audio)"
    override val budgetMs = 24_000L

    private val base = baseUrl.trimEnd('/')
    private val hlsBase = hlsBaseUrl.trimEnd('/')

    private val apiHeaders: Map<String, String> get() = mapOf(
        "User-Agent" to UA,
        "Accept" to "application/json, text/plain, */*",
        "Accept-Language" to "en-US,en;q=0.9",
        "Referer" to "$base/",
        "Origin" to base,
    )

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
        try {
            val result = withTimeoutOrNull(budgetMs - 1_000L) { run(req) }
            if (result == null) {
                markScrapeFailure("KickAssAnime timed out", timeout = true)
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

        val candidates = search(buildQueries(meta.titles, req))
        if (candidates.isEmpty()) return emptyList()

        val scoringTitles = scoringTitles(meta.titles, req)
        val best = candidates
            .map { candidate -> candidate to scoreCandidate(candidate, scoringTitles, meta.year, req) }
            .maxByOrNull { it.second }
            ?.takeIf { it.second >= MIN_MATCH_SCORE }
            ?.first
            ?: return emptyList()

        val show = fetchJson("$base/api/show/${candidateSlug(best.slug)}") ?: return emptyList()
        val showType = show.str("type").orEmpty().lowercase(Locale.US)
        val isMovie = req.isMovie || showType == "movie"
        val episodeSlug = resolveEpisodeSlug(req, show, best.slug) ?: return emptyList()
        val episode = fetchJson("$base/api/show/${candidateSlug(best.slug)}/episode/$episodeSlug") ?: return emptyList()
        val servers = episode.optJSONArray("servers") ?: return emptyList()

        val displayTitle = show.str("title_en") ?: show.str("title") ?: best.titles.firstOrNull() ?: meta.titles.first()
        val episodeLabel = if (isMovie) {
            ""
        } else {
            String.format(Locale.US, " S%02dE%02d", req.season.coerceAtLeast(1), req.episode.coerceAtLeast(1))
        }
        val seen = HashSet<String>()
        val streams = ArrayList<Server>()
        for (i in 0 until servers.length()) {
            val server = servers.optJSONObject(i) ?: continue
            val src = server.str("src") ?: continue
            if (DASH_TYPE_RX.containsMatchIn(src)) continue
            val id = extractKickAssStreamId(src) ?: continue
            val url = "$hlsBase/$id/master.m3u8"
            if (!seen.add(url)) continue
            streams += Server(
                name = server.str("name") ?: server.str("shortName") ?: "KickAssAnime",
                src = src,
                url = url,
            )
        }
        if (streams.isEmpty()) return emptyList()

        val resolvedStreams = parallelUntil(streams, timeoutMs = 8_000L, maxConcurrency = 4, overallTimeoutMs = 10_000L) { server ->
            val playerManifest = resolvePlayerManifest(server.src)
            if (playerManifest != null) server.copy(url = playerManifest) else server
        }
        val resolved = parallelUntil(resolvedStreams, timeoutMs = 6_000L, maxConcurrency = 4, overallTimeoutMs = 8_000L) { server ->
            val master = http.fetch(server.url, PLAYBACK_HEADERS, timeoutMs = 5_000L, maxBytes = 512 * 1024)
            if (master == null) return@parallelUntil null
            if (!master.ok) {
                markScrapeFailure("master HTTP ${master.code}", httpCode = master.code)
                return@parallelUntil null
            }
            if (!master.text.contains("#EXTM3U")) {
                markScrapeFailure("master malformed playlist")
                return@parallelUntil null
            }
            val summary = parseHlsMaster(master.text)
            val quality = hlsQualityLabel(summary.maxWidth, summary.maxHeight) ?: "1080p"
            val language = when {
                summary.audioLanguages.size >= 2 -> summary.audioLanguages.joinToString(", ")
                summary.audioLanguages.size == 1 -> summary.audioLanguages.first()
                else -> languageFromSource(server.src) ?: "Japanese"
            }
            ScraperResult(
                title = displayTitle + episodeLabel,
                name = "KickAssAnime · ${server.name} · $quality",
                url = server.url,
                quality = quality,
                language = language,
                provider = "KickAssAnime",
                type = "hls",
                headers = PLAYBACK_HEADERS,
            )
        }
        return resolved
            .sortedWith(compareBy({ hlsQualitySortRank(it.quality) }, { it.name.orEmpty() }))
            .take(MAX_RESULTS)
    }

    private suspend fun resolvePlayerManifest(src: String): String? {
        val playerUrl = resolveKickAssPlayerUrl(src) ?: return null
        val response = http.fetch(
            playerUrl,
            PLAYER_HEADERS,
            timeoutMs = 5_000L,
            maxBytes = 2 * 1024 * 1024,
        ) ?: return null
        if (!response.ok) return null
        return extractKickAssManifestUrls(response.text).firstOrNull()
    }

    private data class Server(val name: String, val src: String, val url: String)

    private data class Meta(val titles: List<String>, val year: Int?)

    private data class Candidate(
        val slug: String,
        val titles: List<String>,
        val year: Int?,
        val type: String,
    )

    private data class Episode(val number: Int, val slug: String)

    private data class EpisodePage(val result: List<Episode>, val pages: List<List<Int>>)

    private suspend fun metadata(req: ScrapeRequest): Meta {
        val details = if (TMDB_ID_RX.matches(req.tmdbId)) {
            withTimeoutOrNull(4_000L) { http.tmdbDetails(if (req.isMovie) "movie" else "tv", req.tmdbId) }
        } else {
            null
        }
        val titles = LinkedHashSet<String>()
        details?.let { d ->
            listOfNotNull(d.str("title"), d.str("name"), d.str("original_title"), d.str("original_name"))
                .forEach { titles += it.trim() }
        }
        if (req.title.isNotBlank()) titles += req.title.trim()
        val year = (details?.str("release_date") ?: details?.str("first_air_date"))
            ?.take(4)
            ?.toIntOrNull()
            ?: req.year
        return Meta(titles.filter { it.isNotBlank() }.toList(), year)
    }

    private suspend fun search(queries: List<String>): List<Candidate> {
        if (queries.isEmpty()) return emptyList()
        val headers = apiHeaders + ("Content-Type" to "application/json")
        val lists = parallelUntil(queries, timeoutMs = 5_500L, maxConcurrency = 3) { query ->
            val body = JSONObject().put("page", 1).put("query", query).toString()
            val response = http.fetch(
                "$base/api/fsearch",
                headers,
                method = "POST",
                body = body,
                timeoutMs = 5_000L,
                maxBytes = 1024 * 1024,
            ) ?: return@parallelUntil null
            if (!response.ok) return@parallelUntil null
            val json = runCatching { JSONObject(response.text) }.getOrNull() ?: return@parallelUntil null
            val results = json.optJSONArray("result") ?: return@parallelUntil null
            val items = ArrayList<Candidate>()
            for (i in 0 until results.length()) {
                val entry = results.optJSONObject(i) ?: continue
                val slug = entry.str("slug") ?: continue
                val titles = listOfNotNull(
                    entry.str("title_en"),
                    entry.str("title"),
                    entry.str("title_original"),
                    entry.str("name"),
                ).map { it.trim() }.filter { it.isNotEmpty() }
                val year = entry.optInt("year", 0).takeIf { it > 0 }
                    ?: entry.str("year")?.toIntOrNull()
                items += Candidate(
                    slug = slug,
                    titles = titles,
                    year = year,
                    type = entry.str("type").orEmpty().lowercase(Locale.US),
                )
            }
            items.takeIf { it.isNotEmpty() }
        }
        return lists.flatten().distinctBy { it.slug }
    }

    private suspend fun resolveEpisodeSlug(req: ScrapeRequest, show: JSONObject, slug: String): String? {
        val showType = show.str("type").orEmpty().lowercase(Locale.US)
        val targetEpisode = if (req.isMovie) 1 else req.episode.coerceAtLeast(1)
        if (req.isMovie || showType == "movie") {
            show.str("watch_uri")?.substringBefore('?')?.let { uri ->
                EPISODE_URI_RX.find(uri)?.groupValues?.get(1)?.let { return it }
            }
        }

        val locales = show.optJSONArray("locales")?.let { array ->
            (0 until array.length()).mapNotNull { i -> array.optString(i).takeIf { it.isNotBlank() } }
        }.orEmpty()
        val lang = if (locales.any { it.equals("ja-JP", ignoreCase = true) }) "ja-JP" else locales.firstOrNull() ?: "ja-JP"
        val firstPage = fetchEpisodePage(slug, targetEpisode, lang)?.let(::parseEpisodePage)
        var found = firstPage?.result?.firstOrNull { it.number == targetEpisode }
        if (found == null) {
            val anchor = firstPage?.pages?.firstOrNull { targetEpisode in it }?.firstOrNull()
            if (anchor != null) {
                val retry = fetchEpisodePage(slug, anchor, lang)?.let(::parseEpisodePage)
                found = retry?.result?.firstOrNull { it.number == targetEpisode }
            }
        }
        return found?.let { "ep-${it.number}-${it.slug}" }
    }

    private suspend fun fetchEpisodePage(slug: String, episode: Int, lang: String): JSONObject? {
        val encodedLang = URLEncoder.encode(lang, "UTF-8")
        return fetchJson("$base/api/show/${candidateSlug(slug)}/episodes?ep=$episode&lang=$encodedLang")
    }

    private fun parseEpisodePage(root: JSONObject): EpisodePage {
        val result = ArrayList<Episode>()
        root.optJSONArray("result")?.let { array ->
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val number = entry.optInt("episode_number", -1)
                val slug = entry.str("slug") ?: continue
                if (number > 0) result += Episode(number, slug)
            }
        }
        val pages = ArrayList<List<Int>>()
        root.optJSONArray("pages")?.let { array ->
            for (i in 0 until array.length()) {
                val page = array.optJSONObject(i) ?: continue
                val eps = page.optJSONArray("eps") ?: continue
                val numbers = (0 until eps.length()).mapNotNull { index ->
                    eps.optInt(index, 0).takeIf { it > 0 }
                }
                if (numbers.isNotEmpty()) pages += numbers
            }
        }
        return EpisodePage(result, pages)
    }

    private suspend fun fetchJson(url: String): JSONObject? {
        val response = http.fetch(url, apiHeaders, timeoutMs = 5_000L, maxBytes = 2 * 1024 * 1024) ?: return null
        if (!response.ok) return null
        return runCatching { JSONObject(response.text) }.getOrNull()
    }

    private fun candidateSlug(slug: String): String =
        runCatching { URLEncoder.encode(slug, "UTF-8").replace("+", "%20") }.getOrDefault(slug)

    private fun buildQueries(titles: List<String>, req: ScrapeRequest): List<String> {
        val queries = LinkedHashSet<String>()
        for (title in titles) {
            val clean = cleanQuery(title)
            if (clean.length >= 2) queries += clean
            if (!req.isMovie && req.season > 1) {
                val season = req.season
                if (clean.length >= 2) {
                    queries += "$clean Season $season"
                    queries += "$clean ${ordinal(season)} Season"
                }
            }
            val words = clean.split(' ').filter { it.isNotEmpty() }
            if (words.size > 3) queries += words.take(3).joinToString(" ")
        }
        return queries.take(4)
    }

    private fun scoringTitles(titles: List<String>, req: ScrapeRequest): List<String> {
        val out = ArrayList<String>()
        out += titles
        if (!req.isMovie && req.season > 1) {
            for (title in titles) {
                val clean = cleanQuery(title)
                if (clean.length >= 2) {
                    out += "$clean Season ${req.season}"
                    out += "$clean ${ordinal(req.season)} Season"
                    out += "$clean S${req.season}"
                }
            }
        }
        return out.distinct()
    }

    private fun scoreCandidate(candidate: Candidate, scoringTitles: List<String>, metaYear: Int?, req: ScrapeRequest): Double {
        var score = kaaTitleScore(scoringTitles, candidate.titles + candidate.slug)
        if (metaYear != null && candidate.year != null) {
            val diff = kotlin.math.abs(metaYear - candidate.year)
            if (diff == 0) {
                score *= 1.15
            } else if (diff > 2) {
                score *= if (req.isMovie) 0.7 else 0.9
            }
        }
        if (req.isMovie && candidate.type != "movie") score *= 0.4
        if (!req.isMovie && candidate.type == "movie") score *= 0.4
        if (!req.isMovie && req.season > 1 && candidateHasSeason(candidate, req.season)) score *= 1.5
        return score
    }

    private fun candidateHasSeason(candidate: Candidate, season: Int): Boolean =
        candidate.titles.any { titleHasSeason(it, season) } || titleHasSeason(candidate.slug, season)

    private fun titleHasSeason(title: String, season: Int): Boolean {
        val normalized = normalizeKaaTitle(title)
        if (normalized.isEmpty()) return false
        val pattern = Regex("\\b(?:season\\s+$season|${ordinal(season)}\\s+season|s$season)\\b")
        return pattern.containsMatchIn(normalized)
    }

    private fun languageFromSource(src: String): String? {
        val raw = Regex("[?&]ln=([^&#]+)", RegexOption.IGNORE_CASE).find(src)?.groupValues?.get(1) ?: return null
        val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        return audioLanguageName(decoded, null)
    }

    private companion object {
        const val KAA_BASE = "https://kaa.al"
        const val KAA_HLS_BASE = "https://hls.krussdomi.com/manifest"
        const val MAX_RESULTS = 12
        const val MIN_MATCH_SCORE = 0.45
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        val TMDB_ID_RX = Regex("^\\d+$")
        val DASH_TYPE_RX = Regex("[?&]type=dash(?:&|$)", RegexOption.IGNORE_CASE)
        val EPISODE_URI_RX = Regex("/(ep-\\d+-[A-Za-z0-9]+)$", RegexOption.IGNORE_CASE)
        val PLAYBACK_HEADERS = mapOf(
            "User-Agent" to UA,
            "Referer" to "https://krussdomi.com/",
            "Origin" to "https://krussdomi.com",
        )
        val PLAYER_HEADERS = mapOf(
            "User-Agent" to UA,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Referer" to "https://krussdomi.com/",
            "Origin" to "https://krussdomi.com",
        )
    }
}

internal fun resolveKickAssPlayerUrl(src: String): String? {
    val trimmed = src.trim()
    return when {
        trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        else -> null
    }
}

internal fun normalizeKickAssManifestUrl(raw: String): String? {
    val cleaned = raw.trim().replace("&amp;", "&")
    return when {
        cleaned.startsWith("http://", ignoreCase = true) || cleaned.startsWith("https://", ignoreCase = true) -> cleaned
        cleaned.startsWith("//") -> "https:$cleaned"
        cleaned.startsWith("/playlist/") -> "https://bl.krussdomi.com$cleaned"
        else -> null
    }
}

/**
 * Extracts HLS manifest URLs embedded in a CatStream player page. Prefers the current
 * `bl.krussdomi.com/playlist/...` URLs over legacy `hls.krussdomi.com` references.
 */
internal fun extractKickAssManifestUrls(html: String): List<String> {
    val normalized = html
        .replace("&quot;", "\"")
        .replace("&#34;", "\"")
        .replace("&#x22;", "\"", ignoreCase = true)
        .replace("&amp;", "&")
        .replace("\\/", "/")
        .replace("\\u002F", "/", ignoreCase = true)
        .replace("\\u0026", "&", ignoreCase = true)
    val found = LinkedHashSet<String>()
    MANIFEST_URL_RX.findAll(normalized).forEach { match ->
        normalizeKickAssManifestUrl(match.value)?.let { found += it }
    }
    RELATIVE_MANIFEST_RX.findAll(normalized).forEach { match ->
        normalizeKickAssManifestUrl(match.value)?.let { found += it }
    }
    val (current, legacy) = found.toList().partition { it.contains("bl.krussdomi.com/playlist/", ignoreCase = true) }
    return current + legacy
}

private val MANIFEST_URL_RX = Regex(
    "(?:https?:)?//[^\\s\"'<>\\\\]+?\\.m3u8(?:\\?[^\\s\"'<>\\\\]*)?",
    RegexOption.IGNORE_CASE,
)
private val RELATIVE_MANIFEST_RX = Regex(
    "(?<![A-Za-z0-9:/])/playlist/[^\\s\"'<>\\\\]+?\\.m3u8(?:\\?[^\\s\"'<>\\\\]*)?",
    RegexOption.IGNORE_CASE,
)

internal fun extractKickAssStreamId(src: String): String? {
    val raw = Regex("[?&]id=([^&#]+)", RegexOption.IGNORE_CASE)
        .find(src)
        ?.groupValues
        ?.get(1)
        ?: return null
    val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw).trim()
    return decoded.takeIf { it.isNotEmpty() }
}

internal fun normalizeKaaTitle(raw: String): String {
    val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFKD)
    return decomposed
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.US)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
}

internal fun kaaTitleScore(queryTitles: List<String>, candidateTitles: List<String>): Double {
    var best = 0.0
    for (queryTitle in queryTitles) {
        val q = normalizeKaaTitle(queryTitle)
        if (q.isEmpty()) continue
        val qWords = q.split(' ').filter { it.isNotEmpty() }.toSet()
        for (candidateTitle in candidateTitles) {
            val c = normalizeKaaTitle(candidateTitle)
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

private fun cleanQuery(raw: String): String =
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
