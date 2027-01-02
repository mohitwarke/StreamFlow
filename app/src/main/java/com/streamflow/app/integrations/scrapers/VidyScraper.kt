// Vidy / Movy / Racz shared backend: plain HTTP/JSON parsing and local stream-cipher decrypt only.
// Verified against the public Vidy web client protocol (see docs/SOURCE_EXPANSION_PLAN.md).
// No browser/JS execution, login, CAPTCHA solving, DRM bypass, or external decrypt service.
package com.streamflow.app.integrations.scrapers

import com.streamflow.app.integrations.providers.BoundedTtlCache
import com.streamflow.app.player.SubtitleMimeType
import com.streamflow.app.playback.StreamScoring
import java.net.URLEncoder
import java.util.Base64
import java.util.Collections
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Vidy (`vidy.st`, Movy, Racz share one backend): seed -> curated per-lane encrypted JSON payloads
 * (decrypted locally with the `mvm1` stream cipher) -> HLS/MP4 manifests and sidecar VTT subtitles.
 * Anime titles use Vidy's Anikoto search + `sources-id` endpoint inside this same provider, so no
 * duplicate Anikoto provider is added. Selected CDN hosts require `Referer: https://www.vidy.st/`
 * on manifests, segments, and subtitles; Media3's same-origin-family header routing covers
 * `sun*.warmsquare.top` video with `mbph.warmsquare.top` subtitles and `moon.goldenkite.top` video
 * with its same-host VTT tracks.
 */
class VidyScraper(
    private val http: ScraperHttp,
    apiBaseUrl: String = VIDY_API_BASE,
    animeBaseUrl: String = VIDY_ANIME_BASE,
    private val refererUrl: String = VIDY_REFERER,
    private val chromeUa: String = VIDY_UA,
    private val animeCheck: suspend (String, Boolean) -> Boolean? = { id, isMovie ->
        http.isAnimeTmdbOrNull(id, isMovie)
    },
) : NativeScraper {
    override val id = "streamflow-vidy"
    override val name = "StreamFlow · Vidy"
    override val description = "Vidy HLS/MP4 (movies, TV, anime, multi-audio, subtitles)"
    override val budgetMs = 24_000L

    private val api = apiBaseUrl.trimEnd('/')
    private val animeBase = animeBaseUrl.trimEnd('/')
    private val originUrl: String = runCatching {
        java.net.URI(refererUrl).let { "${it.scheme}://${it.authority}" }
    }.getOrDefault("https://www.vidy.st")

    private val seedCache = BoundedTtlCache<String, String>(maxEntries = 24, ttlMs = 20_000L)

    private val playbackHeaders: Map<String, String> get() = mapOf(
        "User-Agent" to chromeUa,
        "Referer" to refererUrl,
        "Origin" to originUrl,
        // The Vidy API WAF rejects requests without an Accept-Language header (403 {"error":"forbidden"}).
        "Accept-Language" to "en-US,en;q=0.9",
    )

    private val apiHeaders: Map<String, String> get() = playbackHeaders + ("Accept" to "application/json, text/plain, */*")

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
        try {
            val result = withTimeoutOrNull(budgetMs - 1_000L) { run(req) }
            if (result == null) {
                markScrapeFailure("Vidy timed out", timeout = true)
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
        val wantAnime = withTimeoutOrNull(ANIME_CHECK_TIMEOUT_MS) {
            animeCheck(req.tmdbId, req.isMovie)
        } == true

        val seed = fetchSeed(req.tmdbId, req.bypassCache)
        val laneCandidates = if (seed == null) {
            emptyList()
        } else {
            val payloads = fetchLanes(seed, meta, req)
            val raw = payloads.flatMap { payload -> rawCandidatesFromLane(payload, req) }
            resolveCandidates(raw, displayTitle(meta.title, req))
        }

        val animeCandidates = if (wantAnime && meta.title.isNotBlank()) {
            runAnimePath(meta.title, req)
        } else {
            emptyList()
        }

        return (laneCandidates + animeCandidates)
            .distinctBy { it.url.lowercase() }
            .sortedWith(compareBy({ hlsQualitySortRank(it.quality) }, { it.name.orEmpty() }))
            .take(MAX_RESULTS)
    }

    private suspend fun metadata(req: ScrapeRequest): Meta {
        val details = if (TMDB_ID_RX.matches(req.tmdbId)) {
            withTimeoutOrNull(2_500L) { http.tmdbDetails(if (req.isMovie) "movie" else "tv", req.tmdbId) }
        } else {
            null
        }
        val title = listOfNotNull(
            req.title.trim().takeIf { it.isNotBlank() },
            details?.str("title"),
            details?.str("name"),
            details?.str("original_title"),
            details?.str("original_name"),
        ).firstOrNull().orEmpty()
        val year = req.year ?: (details?.str("release_date") ?: details?.str("first_air_date"))
            ?.take(4)?.toIntOrNull()
        val imdbId = req.imdbId.trim().ifBlank { details?.str("imdb_id").orEmpty() }
        return Meta(title, year, imdbId)
    }

    private suspend fun fetchSeed(mediaId: String, bypassCache: Boolean): String? {
        if (!bypassCache) seedCache.get(mediaId)?.let { return it }
        val r = http.fetch("$api/seed?mediaId=${encode(mediaId)}", apiHeaders, timeoutMs = 7_000L)
        if (r == null) {
            markStageNetworkFailure("Vidy seed")
            return null
        }
        if (!r.ok) {
            markScrapeFailure("Vidy seed HTTP ${r.code}", httpCode = r.code)
            return null
        }
        val seed = runCatching { JSONObject(r.text).str("seed") }.getOrNull()
        if (seed.isNullOrBlank()) {
            markScrapeFailure("Vidy seed malformed response")
            return null
        }
        seedCache.put(mediaId, seed)
        return seed
    }

    private suspend fun fetchLanes(seed: String, meta: Meta, req: ScrapeRequest): List<LanePayload> {
        val params = buildMap {
            put("title", meta.title)
            put("mediaType", if (req.isMovie) "movie" else "tv")
            meta.year?.let { put("year", it.toString()) }
            put("tmdbId", req.tmdbId)
            if (meta.imdbId.isNotBlank()) put("imdbId", meta.imdbId)
            if (!req.isMovie) {
                put("seasonId", req.season.coerceAtLeast(1).toString())
                put("episodeId", req.episode.coerceAtLeast(1).toString())
            }
            put("seed", seed)
        }
        val query = params.entries.joinToString("&") { (k, v) -> "${encode(k)}=${encode(v)}" }
        val errors = Collections.synchronizedList(ArrayList<String>())
        val payloads = parallelUntil(
            items = CURATED_LANES,
            timeoutMs = LANE_TIMEOUT_MS,
            maxConcurrency = 6,
            overallTimeoutMs = LANE_OVERALL_TIMEOUT_MS,
        ) { lane ->
            val r = http.fetch("$api/$lane/sources?$query", apiHeaders, timeoutMs = LANE_TIMEOUT_MS)
            if (r == null) {
                val timedOut = coroutineContext[ScrapeErrorTracker]?.lastTimeout == true
                errors += if (timedOut) "Vidy $lane timed out" else "Vidy $lane request failed"
                return@parallelUntil null
            }
            if (!r.ok) {
                val body = r.text.take(120)
                // "title not found on kinoger" is a normal Berlin miss, not a transport failure.
                if (!body.contains("title not found", ignoreCase = true)) {
                    errors += "Vidy $lane HTTP ${r.code}"
                }
                return@parallelUntil null
            }
            val plain = try {
                VidyCipher.decrypt(r.text, seed, req.tmdbId.toLongOrNull() ?: 0L)
            } catch (_: Exception) {
                errors += "Vidy $lane decrypt failed"
                return@parallelUntil null
            }
            val json = runCatching { JSONObject(plain) }.getOrNull() ?: run {
                errors += "Vidy $lane malformed response"
                return@parallelUntil null
            }
            val sources = parseRawSources(json.optJSONArray("sources"))
            val subtitles = if (lane in EXCLUDED_SUBTITLE_LANES) {
                emptyList()
            } else {
                parseRawSubtitles(json.optJSONArray("subtitles"))
            }
            val playlist = json.str("playlist")?.trim()?.takeIf { it.startsWith("http") }
            if (sources.isEmpty() && playlist == null) return@parallelUntil null
            LanePayload(lane, sources, subtitles, playlist)
        }
        if (payloads.isEmpty() && errors.isNotEmpty()) {
            val httpCode = errors.firstNotNullOfOrNull { Regex("HTTP (\\d{3})").find(it)?.groupValues?.get(1)?.toIntOrNull() }
            val timedOut = errors.any { it.contains("timed out", ignoreCase = true) }
            markScrapeFailure(
                detail = errors.first(),
                httpCode = httpCode,
                timeout = timedOut && httpCode == null,
            )
        }
        return payloads
    }

    private fun rawCandidatesFromLane(
        payload: LanePayload,
        req: ScrapeRequest,
    ): List<RawCandidate> {
        val laneLabel = LANE_LABELS[payload.lane] ?: payload.lane.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
        }
        val subtitles = payload.subtitles.take(MAX_SUBTITLES).map { sub ->
            val langCode = ScraperLanguage.subtitleLanguageCode(sub.language ?: sub.lang) ?: sub.lang
            val declaredMime = when {
                sub.type.contains("vtt", ignoreCase = true) -> SubtitleMimeType.TEXT_VTT
                sub.type.contains("srt", ignoreCase = true) -> SubtitleMimeType.APPLICATION_SUBRIP
                sub.url.substringBefore('?').lowercase().endsWith(".vtt") -> SubtitleMimeType.TEXT_VTT
                // Vidy's extensionless subtitle URLs are VTT (confirmed on mbph/mumbai/miami hosts).
                !Regex("\\.(srt|ass|ssa|ttml|dfxp|xml)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(sub.url) ->
                    SubtitleMimeType.TEXT_VTT
                else -> null
            }
            ScraperSubtitle(
                id = "${payload.lane}-${sub.url.hashCode()}",
                url = sub.url,
                lang = langCode.orEmpty(),
                label = sub.lang ?: sub.language ?: langCode?.uppercase(Locale.US) ?: "Subtitle",
                headers = playbackHeaders,
                mimeType = declaredMime,
            )
        }
        val out = ArrayList<RawCandidate>()
        payload.playlist?.let { master ->
            out += RawCandidate(
                url = master,
                declaredQuality = null,
                serverLabel = laneLabel,
                subtitles = subtitles,
                explicitMime = HLS_MIME,
                type = "hls",
            )
        }
        for (src in payload.sources) {
            val url = src.url.trim()
            if (!url.startsWith("http")) continue
            val isMp4 = isDirectMp4(url, payload.lane)
            out += RawCandidate(
                url = url,
                declaredQuality = src.quality?.trim()?.takeIf { it.isNotEmpty() && !it.equals("Auto", ignoreCase = true) && !it.equals("Auto HLS", ignoreCase = true) },
                serverLabel = laneLabel,
                subtitles = if (isMp4) emptyList() else subtitles,
                explicitMime = if (isMp4) VIDEO_MP4_MIME else HLS_MIME,
                type = if (isMp4) "mp4" else "hls",
            )
        }
        return out.distinctBy { it.url }
    }

    private suspend fun resolveCandidates(
        raw: List<RawCandidate>,
        displayTitle: String,
    ): List<ScraperResult> = parallelUntil(
        items = raw.take(MAX_PROBE_CANDIDATES),
        timeoutMs = MANIFEST_TIMEOUT_MS,
        maxConcurrency = 6,
        overallTimeoutMs = MANIFEST_OVERALL_TIMEOUT_MS,
    ) { candidate ->
        val response = if (candidate.type == "mp4") {
            // Direct MP4 (Berlin) needs no manifest fetch; avoid downloading media bytes.
            null
        } else {
            http.fetch(candidate.url, playbackHeaders, timeoutMs = MANIFEST_TIMEOUT_MS, maxBytes = 512 * 1024)
        }
        if (response != null) {
            if (!response.ok || !looksLikeHls(response.text)) return@parallelUntil null
        }
        val summary = response?.let { parseHlsMaster(it.text) }
        val isMp4 = candidate.type == "mp4"
        val declared = candidate.declaredQuality?.takeUnless {
            it.equals("Auto", ignoreCase = true) || it.equals("Auto HLS", ignoreCase = true)
        }
        val quality = when {
            isMp4 -> declared ?: "1080p"
            summary != null -> declared
                ?: hlsQualityLabel(summary.maxWidth, summary.maxHeight)
                ?: declared
                ?: "Auto"
            else -> declared ?: "Auto"
        }
        val languages = summary?.audioLanguages.orEmpty().distinct()
        val language = languages.joinToString(", ").takeIf { it.isNotBlank() }
            ?: candidate.languageHint?.takeIf { it.isNotBlank() }
        val embeddedSubtitleCount = summary?.subtitleCount ?: 0
        ScraperResult(
            title = displayTitle,
            name = "Vidy · ${candidate.serverLabel}${candidate.variantLabel?.let { " · $it" }.orEmpty()} · $quality",
            url = candidate.url,
            quality = quality,
            language = language,
            provider = "Vidy",
            type = candidate.type,
            mimeType = candidate.explicitMime,
            headers = playbackHeaders,
            // Master subtitle renditions are consumed natively by Media3 HLS; only sidecar VTTs
            // become DetectedSubtitleTrack entries, while embedded ones are surfaced via subtitleCount.
            subtitles = candidate.subtitles,
            subtitleCount = candidate.subtitles.size + embeddedSubtitleCount,
        )
    }

    /** Anime path: Vidy search -> Anikoto sources-id (plain JSON) -> HLS/VTT with Vidy Referer. */
    private suspend fun runAnimePath(title: String, req: ScrapeRequest): List<ScraperResult> {
        val candidates = animeSearch(title, req) ?: return emptyList()
        val chosen = candidates.maxByOrNull { animeCandidateScore(it, req) }
            ?.takeIf { animeCandidateScore(it, req) >= MIN_ANIME_SCORE }
            ?: return emptyList()
        val providerId = chosen.slug.substringBefore('/')
        val episodeId = req.episode.coerceAtLeast(1)
        val url = "$api/anikoto/sources-id?providerId=${encode(providerId)}&episodeId=$episodeId&dub=false"
        val r = http.fetch(url, apiHeaders, timeoutMs = 7_000L, maxBytes = 2 * 1024 * 1024)
        if (r == null) {
            markStageNetworkFailure("Vidy anime sources")
            return emptyList()
        }
        if (!r.ok) return emptyList()
        val json = runCatching { JSONObject(r.text) }.getOrNull() ?: return emptyList()
        val media = json.optJSONObject("mediaSources") ?: return emptyList()
        val sources = parseRawSources(media.optJSONArray("sources"))
        val subtitles = parseRawSubtitles(media.optJSONArray("subtitles")).take(MAX_SUBTITLES).map { sub ->
            val langCode = ScraperLanguage.subtitleLanguageCode(sub.language ?: sub.lang) ?: sub.lang
            val declaredMime = if (
                sub.type.contains("vtt", ignoreCase = true) ||
                sub.url.substringBefore('?').substringBefore('#').substringAfterLast('/', "").let { !it.contains('.') }
            ) {
                SubtitleMimeType.TEXT_VTT
            } else {
                null
            }
            ScraperSubtitle(
                id = "anikoto-${sub.url.hashCode()}",
                url = sub.url,
                lang = langCode.orEmpty(),
                label = sub.lang ?: sub.language ?: langCode?.uppercase(Locale.US) ?: "Subtitle",
                headers = playbackHeaders,
                mimeType = declaredMime,
            )
        }
        val displayTitle = displayTitle(title, req)
        val raw = sources.mapNotNull { src ->
            val u = src.url.trim().takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val quality = src.quality?.trim()?.takeIf { it.isNotEmpty() }
            val variant = quality?.substringAfter(" - ")?.takeIf { it.equals("SUB", true) || it.equals("DUB", true) }
            val languageHint = when (variant?.lowercase()) {
                "sub" -> "Japanese"
                "dub" -> "English"
                else -> null
            }
            RawCandidate(
                url = u,
                declaredQuality = quality?.substringBefore(" - ")?.trim(),
                serverLabel = src.server ?: "AniKoto",
                variantLabel = variant,
                languageHint = languageHint,
                subtitles = subtitles,
                explicitMime = HLS_MIME,
                type = "hls",
            )
        }
        return resolveCandidates(raw, displayTitle).take(MAX_RESULTS)
    }

    private suspend fun animeSearch(title: String, req: ScrapeRequest): List<AnimeCandidate>? {
        val url = "$animeBase/api/search?keyword=${encode(title)}&page=1"
        val r = http.fetch(url, apiHeaders, timeoutMs = 7_000L)
        if (r == null) {
            markStageNetworkFailure("Vidy anime search")
            return null
        }
        if (!r.ok) return null
        val root = runCatching { JSONObject(r.text) }.getOrNull() ?: return null
        val data = root.optJSONObject("results")?.optJSONArray("data") ?: return null
        val out = ArrayList<AnimeCandidate>()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val slug = item.str("slug")?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val itemTitle = item.str("title") ?: item.str("japaneseTitle") ?: continue
            val type = item.str("type").orEmpty()
            if (req.isMovie && !type.equals("Movie", ignoreCase = true)) continue
            if (!req.isMovie && type.equals("Movie", ignoreCase = true)) continue
            out += AnimeCandidate(slug, itemTitle, type)
        }
        return out
    }

    private fun displayTitle(title: String, req: ScrapeRequest): String {
        val clean = title.trim().ifBlank { "Vidy" }
        return if (req.isMovie) clean else "$clean S%02dE%02d".format(Locale.US, req.season.coerceAtLeast(1), req.episode.coerceAtLeast(1))
    }

    private data class Meta(val title: String, val year: Int?, val imdbId: String)
    private data class LanePayload(
        val lane: String,
        val sources: List<RawSource>,
        val subtitles: List<RawSubtitle>,
        val playlist: String?,
    )
    internal data class RawSource(val quality: String?, val url: String, val server: String? = null)
    internal data class RawSubtitle(val lang: String?, val language: String?, val url: String, val type: String)
    private data class RawCandidate(
        val url: String,
        val declaredQuality: String?,
        val serverLabel: String,
        val variantLabel: String? = null,
        val languageHint: String? = null,
        val subtitles: List<ScraperSubtitle> = emptyList(),
        val explicitMime: String? = null,
        val type: String = "hls",
    )
    internal data class AnimeCandidate(val slug: String, val title: String, val type: String)

    companion object {
        const val VIDY_API_BASE = "https://api.wecollege.net"
        const val VIDY_ANIME_BASE = "https://anime.vidy.st"
        const val VIDY_REFERER = "https://www.vidy.st/"
        const val VIDY_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val HLS_MIME = "application/vnd.apple.mpegurl"
        private const val VIDEO_MP4_MIME = "video/mp4"
        private const val ANIME_CHECK_TIMEOUT_MS = 3_000L
        private const val LANE_TIMEOUT_MS = 9_000L
        private const val LANE_OVERALL_TIMEOUT_MS = 11_000L
        private const val MANIFEST_TIMEOUT_MS = 6_000L
        private const val MANIFEST_OVERALL_TIMEOUT_MS = 9_000L
        private const val MAX_PROBE_CANDIDATES = 24
        private const val MAX_SUBTITLES = 24
        private const val MAX_RESULTS = 24
        private const val MIN_ANIME_SCORE = 40

        private val TMDB_ID_RX = Regex("^\\d+$")
        private val LANE_LABELS = mapOf(
            "miami" to "Miami", "chicago" to "Chicago", "detroit" to "Detroit",
            "reno" to "Reno", "seattle" to "Seattle", "phoenix" to "Phoenix",
            "portland" to "Portland", "munich" to "Munich", "berlin" to "Berlin",
            "paris" to "Paris", "mumbai" to "Mumbai",
        )
        private val CURATED_LANES = LANE_LABELS.keys.toList()
        private val EXCLUDED_SUBTITLE_LANES = setOf("reno", "seattle")

        internal fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

        internal fun parseRawSources(array: JSONArray?): List<RawSource> {
            if (array == null) return emptyList()
            val out = ArrayList<RawSource>()
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val url = o.str("url")?.trim()?.takeIf { it.startsWith("http") } ?: continue
                out += RawSource(o.str("quality"), url, o.str("server"))
            }
            return out
        }

        internal fun parseRawSubtitles(array: JSONArray?): List<RawSubtitle> {
            if (array == null) return emptyList()
            val out = ArrayList<RawSubtitle>()
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val url = o.str("url")?.trim()?.takeIf { it.startsWith("http") } ?: continue
                out += RawSubtitle(o.str("lang"), o.str("language"), url, o.str("type").orEmpty())
            }
            return out
        }

        internal fun looksLikeHls(text: String): Boolean {
            val head = text.take(256).trimStart()
            return head.startsWith("#EXTM3U") || head.startsWith("#EXTINF") || head.startsWith("#EXT-X-STREAM-INF")
        }

        internal fun isDirectMp4(url: String, lane: String): Boolean =
            lane.equals("berlin", ignoreCase = true) || Regex("/mp4/", RegexOption.IGNORE_CASE).containsMatchIn(url)

        internal fun animeCandidateScore(candidate: AnimeCandidate, req: ScrapeRequest): Int {
            val title = normTitle(candidate.title)
            val wanted = normTitle(req.title)
            if (wanted.isEmpty() || title.isEmpty()) return 0
            val wantedTokens = wanted.split(' ').filter { it.length >= 2 }.toSet()
            val titleTokens = title.split(' ').toSet()
            val overlap = wantedTokens.count { it in titleTokens }
            if (overlap == 0) return 0
            var score = (overlap * 100) / wantedTokens.size.coerceAtLeast(1)
            if (title == wanted) score += 40
            else if (title.startsWith(wanted)) score += 20
            if (req.season > 1) {
                val seasonMarkers = listOf("season ${req.season}", "s${req.season}", "${req.season}nd season", "${req.season}rd season", "${req.season}th season")
                if (seasonMarkers.any { title.contains(it) }) score += 35
                else if (Regex("\\bseason\\s+\\d+|\\bs\\d+\\b").containsMatchIn(title)) score -= 30
            } else if (Regex("\\bseason\\s+[2-9]|\\bs[2-9]\\b").containsMatchIn(title)) {
                score -= 25
            }
            if (candidate.type.equals("Movie", ignoreCase = true) == req.isMovie) score += 15
            return score
        }

    }
}

/** Local implementation of Vidy's `mvm1` client-side payload stream cipher (no JS execution). */
@OptIn(kotlin.ExperimentalUnsignedTypes::class)
internal object VidyCipher {
    private val MAGIC = byteArrayOf(109, 118, 109, 49) // "mvm1"
    private class State(val table: UIntArray, val present: BooleanArray, var acc: UInt)

    private fun mix(e: UInt): UInt {
        var x = e
        x = x xor (x shr 16)
        x *= 2246822507u
        x = x xor (x shr 13)
        x *= 3266489909u
        return x xor (x shr 16)
    }

    private fun rotl(e: UInt, shift: Int): UInt {
        val s = shift and 31
        return if (s == 0) e else (e shl s) or (e shr (32 - s))
    }

    private fun initState(seed: String, mediaId: Long): State {
        val table = UIntArray(61)
        val present = BooleanArray(61)
        var fnv = 2166136261u
        for (ch in seed) fnv = (fnv xor ch.code.toUInt()) * 16777619u
        var s = mix(mix(fnv) xor mix(mediaId.toUInt() xor 2654435769u))
        // The web client's `c(i) = (i * (i + 1) & 1) === 0` is always true for integer i,
        // so every slot is filled through the rotating index branch.
        for (i in 0 until 8) {
            val idx = (s % 61u).toInt()
            s = rotl(s + 2654435769u, 7 + (7 and i))
            table[idx] = s xor mix(s)
            present[idx] = true
            s = mix(s + idx.toUInt())
        }
        return State(table, present, mix(2779096485u xor s))
    }

    private fun nextWord(state: State, counter: UInt): UInt {
        val d = (state.acc % 61u).toInt()
        val r = if (state.present[d]) 0xFFFFFFFFu else 0u
        val i = state.table[d]
        val a = state.acc
        val s = i xor (2654435769u * (counter + 1u))
        var l = (a xor s) or (a and s and r)
        l = rotl(l + a, 31 and d) xor rotl(a, (d * 7) and 31)
        val next = mix(l + 2654435769u)
        state.table[d] = next
        state.present[d] = true
        state.acc = next
        return next
    }

    private fun keystream(length: Int, seed: String, mediaId: Long): ByteArray {
        val state = initState(seed, mediaId)
        val out = ByteArray(length)
        var counter = 0u
        var i = 0
        while (i < length) {
            val w = nextWord(state, counter++)
            out[i++] = (w and 0xFFu).toByte()
            if (i < length) out[i++] = ((w shr 8) and 0xFFu).toByte()
            if (i < length) out[i++] = ((w shr 16) and 0xFFu).toByte()
            if (i < length) out[i++] = ((w shr 24) and 0xFFu).toByte()
        }
        return out
    }

    /** Decrypts a base64url `mvm1` payload and returns the UTF-8 JSON body. */
    fun decrypt(payload: String, seed: String, mediaId: Long): String {
        val clean = payload.trim().replace('-', '+').replace('_', '/')
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        val cipher = Base64.getDecoder().decode(padded)
        require(cipher.size >= MAGIC.size) { "payload too short" }
        val stream = keystream(cipher.size, seed, mediaId)
        val plain = ByteArray(cipher.size) { (cipher[it].toInt() xor stream[it].toInt()).toByte() }
        for (i in MAGIC.indices) require(plain[i] == MAGIC[i]) { "bad mvm1 magic at $i" }
        return String(plain, MAGIC.size, plain.size - MAGIC.size, Charsets.UTF_8)
    }

    /** Encrypts UTF-8 JSON into the same `mvm1` base64url envelope (used by local tests). */
    fun encrypt(json: String, seed: String, mediaId: Long): String {
        val plain = MAGIC + json.toByteArray(Charsets.UTF_8)
        val stream = keystream(plain.size, seed, mediaId)
        val cipher = ByteArray(plain.size) { (plain[it].toInt() xor stream[it].toInt()).toByte() }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(cipher)
    }
}
