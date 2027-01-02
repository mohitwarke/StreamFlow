// Adapted from upstream GPLv3 native scrapers (see THIRD_PARTY_NOTICES.md). Plain HTTP/JSON/HTML parsing only.
package com.streamflow.app.integrations.scrapers

import java.net.URLEncoder
import java.util.Base64
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * NetMirror / "NewTV" multi-OTT mirror (tv.imgcdn.kim/newtv): one JSON API serves three OTT lanes
 * (Netflix `nf`, Prime Video `pv`, Hotstar `hs`) with direct HLS masters.
 *
 * Flow per lane (plain HTTP only, no JS execution, no login/DRM): `search.php?s=…` (header `Ott: <lane>`)
 * -> `post.php?id=…` (movie = type `m`, series = type `t` + season/episode lists) -> for series
 * `episodes.php?id=<seasonId>&page=N` -> `player.php?id=<movieOrEpisodeId>` returns the HLS master
 * `video_link` plus the `referer` the CDN enforces on variants/segments. Masters carry many
 * audio/subtitle renditions, so results are named "Multi-Audio" when the master declares 2+ audio languages.
 */
class NetMirrorScraper(
    private val http: ScraperHttp,
    baseUrl: String? = null,
    private val rootOverrides: List<String> = emptyList(),
    discoveryOrigins: List<String>? = null,
) : NativeScraper {
    override val id = "streamflow-netmirror"
    override val name = "StreamFlow · NetMirror"
    override val description = "NetMirror multi-OTT HLS · Netflix · Prime Video · Hotstar (multi-audio)"
    override val budgetMs = 25_000L

    // Test injection: an explicit base is the exact API directory (no `/newtv` normalization, no root probing).
    private val directRoot: String? = baseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }

    private val domains = SiteDomains(http)

    // Explicit origins win. With injected root overrides and no origins, discovery stays disabled so
    // tests remain offline; production (no overrides) uses the real discovery origins.
    private val discoveryOriginsResolved: List<String> =
        discoveryOrigins?.map { it.trim().trimEnd('/') }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
            ?: if (rootOverrides.isEmpty()) DISCOVERY_ORIGINS else emptyList()

    /** Last root that answered a probe search; reused until a scrape proves every lane unreachable. */
    @Volatile
    private var pickedRootCache: String? = null

    override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> =
        try {
            withTimeoutOrNull(budgetMs - 1_000L) { run(req) } ?: emptyList()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    private suspend fun run(req: ScrapeRequest): List<ScraperResult> {
        val deadlineNanos = System.nanoTime() + (budgetMs - 1_000L) * 1_000_000L
        val wantedTitle = req.title.trim().ifBlank {
            withTimeoutOrNull(2_000L) {
                http.tmdbBrief(if (req.isMovie) "movie" else "tv", req.tmdbId).title
            }.orEmpty().trim()
        }
        if (wantedTitle.isBlank()) return emptyList()

        val root = directRoot
            ?: withTimeoutOrNull(ROOT_PICK_TIMEOUT_MS) {
                pickRoot(wantedTitle, forceFresh = req.bypassCache)
            }
            ?: return emptyList()

        val outcomes = runLanes(root, req, wantedTitle, LANE_TIMEOUT_MS)
        val results = collectResults(outcomes)
        if (results.isNotEmpty() || directRoot != null) return results

        // Every lane failed before its search even answered: the picked root is probably dead.
        // Retry once against a freshly picked root, sized from the remaining deadline so the retry
        // can never push the scrape past its inner timeout.
        if (outcomes.none { it.reachedServer }) {
            domains.markDead(root)
            val pickBudget = retryPickBudgetMs(remainingBudgetMs(deadlineNanos))
            if (pickBudget != null) {
                val fresh = withTimeoutOrNull(pickBudget) { pickRoot(wantedTitle, forceFresh = true) }
                if (fresh != null && fresh != root) {
                    val laneBudget = minOf(LANE_TIMEOUT_MS, remainingBudgetMs(deadlineNanos))
                    if (laneBudget > 0L) {
                        val retryResults = collectResults(runLanes(fresh, req, wantedTitle, laneBudget))
                        if (retryResults.isNotEmpty()) return retryResults
                    }
                }
            }
        }
        return results
    }

    private fun remainingBudgetMs(deadlineNanos: Long): Long =
        ((deadlineNanos - System.nanoTime()) / 1_000_000L).coerceAtLeast(0L)

    private suspend fun runLanes(
        root: String,
        req: ScrapeRequest,
        wantedTitle: String,
        timeoutMs: Long,
    ): List<LaneOutcome> =
        parallelUntil(OTT_LANES, timeoutMs, maxConcurrency = 3) { lane ->
            runLane(lane, root, req, wantedTitle)
        }

    private fun collectResults(outcomes: List<LaneOutcome>): List<ScraperResult> =
        outcomes.flatMap { it.results }
            .sortedWith(compareBy({ hlsQualitySortRank(it.quality) }, { it.name.orEmpty() }))
            .distinctBy { it.url }
            .take(MAX_RESULTS)

    private suspend fun runLane(
        lane: OttLane,
        root: String,
        req: ScrapeRequest,
        wantedTitle: String,
    ): LaneOutcome {
        var reachedServer = false
        return try {
            val (searchJson, searchReached) = apiGetReached(
                root,
                "search.php?s=${URLEncoder.encode(wantedTitle, "UTF-8")}",
                lane.code,
                SEARCH_TIMEOUT_MS,
            )
            reachedServer = searchReached
            if (searchJson == null) return LaneOutcome(emptyList(), reachedServer = reachedServer)

            val hits = parseSearchHits(searchJson)
            if (hits.isEmpty()) return LaneOutcome(emptyList(), reachedServer = true)

            val ranked = hits
                .map { it to netMirrorTitleScore(it.title, wantedTitle) }
                .sortedByDescending { it.second }
                .take(MAX_POST_CHECKS)

            val posts = parallelUntil(ranked, POST_TIMEOUT_MS, maxConcurrency = 3) { (hit, titleScore) ->
                val post = apiGet(
                    root,
                    "post.php?id=${URLEncoder.encode(hit.id, "UTF-8")}",
                    lane.code,
                    POST_CALL_TIMEOUT_MS,
                ) ?: return@parallelUntil null
                Posted(hit = hit, titleScore = titleScore, post = post)
            }
            if (posts.isEmpty()) return LaneOutcome(emptyList(), reachedServer = true)

            val wantedSeries = !req.isMovie
            val chosen = posts
                .filter { isSeriesPost(it.post) == wantedSeries && it.titleScore >= TITLE_ACCEPT_MIN }
                .maxByOrNull { it.titleScore + yearBonus(req.year, it.post) }
                ?: return LaneOutcome(emptyList(), reachedServer = true)

            val playId = if (req.isMovie) {
                chosen.post.str("main_id") ?: chosen.hit.id
            } else {
                resolveEpisodeId(
                    root = root,
                    ott = lane.code,
                    post = chosen.post,
                    season = req.season.coerceAtLeast(1),
                    episode = req.episode.coerceAtLeast(1),
                )
            }
            if (playId.isNullOrBlank()) return LaneOutcome(emptyList(), reachedServer = true)

            val player = apiGet(
                root,
                "player.php?id=${URLEncoder.encode(playId, "UTF-8")}",
                lane.code,
                PLAYER_TIMEOUT_MS,
            ) ?: return LaneOutcome(emptyList(), reachedServer = true)
            val video = player.str("video_link")?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: return LaneOutcome(emptyList(), reachedServer = true)
            val referer = player.str("referer")?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: DEFAULT_REFERER
            val headers = playbackHeaders(referer)

            val master = http.fetch(video, headers, timeoutMs = MASTER_TIMEOUT_MS, maxBytes = 512 * 1024)
            if (master == null || !master.ok || !master.text.contains("#EXTM3U")) {
                return LaneOutcome(emptyList(), reachedServer = true)
            }
            val summary = parseHlsMaster(master.text)
            val quality = hlsQualityLabel(summary.maxWidth, summary.maxHeight) ?: "HD"
            val multiAudio = summary.audioLanguages
                .mapNotNull { netMirrorKnownAudioLanguage(it) }
                .distinct()
                .size >= 2

            val episodeTag = if (req.isMovie) {
                ""
            } else {
                String.format(
                    Locale.US,
                    " S%02dE%02d",
                    req.season.coerceAtLeast(1),
                    req.episode.coerceAtLeast(1),
                )
            }
            val resultName = buildString {
                append(PROVIDER).append(" · ").append(lane.label).append(" · ").append(quality)
                if (multiAudio) append(" · Multi-Audio")
            }
            val result = ScraperResult(
                title = wantedTitle + episodeTag,
                name = resultName,
                url = video,
                quality = quality,
                provider = PROVIDER,
                type = "hls",
                mimeType = "application/vnd.apple.mpegurl",
                headers = headers,
                subtitleCount = summary.subtitleCount,
            )
            LaneOutcome(listOf(result), reachedServer = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            LaneOutcome(emptyList(), reachedServer = reachedServer)
        }
    }

    // ---- root selection: probe each known root once with a real search, discovery only as a last resort ----

    /**
     * Picks a working API root once per scrape. Two branches race in parallel: known roots
     * (`urls.json` + fallback) each probed with a real search, and `checknewtv.php` token
     * discovery. Whichever answers first wins, so a cold/hanging `urls.json` load or dead known
     * roots cannot starve discovery and a dead candidate costs one probe timeout at most.
     */
    private suspend fun pickRoot(title: String, forceFresh: Boolean = false): String? = coroutineScope {
        if (!forceFresh) pickedRootCache?.let { return@coroutineScope it }
        if (forceFresh) {
            pickedRootCache = null
            clearDiscoveryCacheForTests()
        }
        val known = async { knownRootWinner(title) }
        val discovery = async { discoveryRootWinner(title) }
        val first = select<String?> {
            known.onAwait { it }
            discovery.onAwait { it }
        }
        val winner = first ?: run {
            val remaining = when {
                known.isCompleted && !discovery.isCompleted -> discovery
                discovery.isCompleted && !known.isCompleted -> known
                else -> null
            }
            if (remaining != null) {
                remaining.await()
            } else {
                // Both completed; the select tie may have surfaced the null one first.
                known.await() ?: discovery.await()
            }
        }
        known.cancel()
        discovery.cancel()
        winner?.also { pickedRootCache = it }
    }

    private suspend fun knownRootWinner(title: String): String? {
        val candidates = knownRoots()
        if (candidates.isEmpty()) return null
        val winners = parallelUntil(
            items = candidates,
            timeoutMs = PROBE_TIMEOUT_MS,
            maxConcurrency = candidates.size.coerceAtMost(4),
            enough = { it.isNotEmpty() },
        ) { candidate ->
            if (probeRoot(candidate, title)) candidate else null
        }
        return winners.firstOrNull()
    }

    private suspend fun discoveryRootWinner(title: String): String? {
        if (discoveryOriginsResolved.isEmpty()) return null
        cachedDiscoveryRoot?.let { discovered ->
            if (probeRoot(discovered, title)) return discovered
        }
        val origin = discoverTokenOrigin() ?: return null
        val discoveredRoot = netMirrorNormalizeRoot(origin)
        if (!hostAlive(discoveredRoot)) return null
        cachedDiscoveryRoot = discoveredRoot
        return if (probeRoot(discoveredRoot, title)) discoveredRoot else null
    }

    private fun hostAlive(url: String): Boolean =
        (ScraperHttp.deadHosts[ScraperHttp.hostOf(url)] ?: 0L) < System.currentTimeMillis()

    private suspend fun knownRoots(): List<String> {
        if (rootOverrides.isNotEmpty()) {
            return rootOverrides
                .map { it.trim().trimEnd('/') }
                .filter { it.isNotEmpty() }
                .distinct()
                .filter { hostAlive(it) }
        }
        val out = LinkedHashSet<String>()
        val community = try {
            domains.candidates("nfmirror", FALLBACK_ROOT)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            listOf(FALLBACK_ROOT)
        }
        community.forEach { out += netMirrorNormalizeRoot(it) }
        val fallback = netMirrorNormalizeRoot(FALLBACK_ROOT)
        if (hostAlive(fallback)) out += fallback
        return out.filter { hostAlive(it) }
    }

    /**
     * Probes [root] with a real search. A network failure blacklists the host for 5 minutes via
     * [SiteDomains.markDead]; an HTTP error or malformed body just loses the race without blacklisting.
     */
    private suspend fun probeRoot(root: String, title: String): Boolean {
        val response = http.fetch(
            "$root/search.php?s=${URLEncoder.encode(title, "UTF-8")}",
            API_HEADERS + ("Ott" to "nf"),
            timeoutMs = PROBE_TIMEOUT_MS,
            maxBytes = 256 * 1024,
        ) ?: run {
            domains.markDead(root)
            if (root == cachedDiscoveryRoot) cachedDiscoveryRoot = null
            return false
        }
        if (!response.ok) return false
        return runCatching { JSONObject(response.text) }.isSuccess
    }

    private suspend fun discoverTokenOrigin(): String? {
        val decoded = parallelUntil(
            items = discoveryOriginsResolved,
            timeoutMs = DISCOVERY_TIMEOUT_MS,
            maxConcurrency = 8,
            enough = { it.isNotEmpty() },
        ) { origin ->
            val response = http.fetch(
                "$origin/checknewtv.php",
                DISCOVERY_HEADERS,
                timeoutMs = DISCOVERY_TIMEOUT_MS,
                maxBytes = 64 * 1024,
            ) ?: return@parallelUntil null
            if (!response.ok) return@parallelUntil null
            val hash = runCatching { JSONObject(response.text).str("token_hash") }.getOrNull()
            decodeNetMirrorTokenHash(hash.orEmpty())
        }
        return decoded.firstOrNull()
    }

    // ---- NetMirror API ----

    private suspend fun apiGet(root: String, pathWithQuery: String, ott: String, timeoutMs: Long): JSONObject? =
        apiGetReached(root, pathWithQuery, ott, timeoutMs).first

    /**
     * Like [apiGet], but also reports whether any HTTP response arrived. A 5xx or malformed body from a
     * live root counts as reached, so the caller does not pointlessly invalidate and rediscover the root.
     */
    private suspend fun apiGetReached(
        root: String,
        pathWithQuery: String,
        ott: String,
        timeoutMs: Long,
    ): Pair<JSONObject?, Boolean> {
        val headers = API_HEADERS + ("Ott" to ott)
        val response = http.fetch("$root/$pathWithQuery", headers, timeoutMs = timeoutMs, maxBytes = 1024 * 1024)
            ?: return null to false
        if (!response.ok) return null to true
        return runCatching { JSONObject(response.text) }.getOrNull() to true
    }

    private fun parseSearchHits(json: JSONObject): List<SearchHit> {
        val arr = json.optJSONArray("searchResult") ?: return emptyList()
        val out = ArrayList<SearchHit>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.str("id") ?: continue
            val title = obj.str("t") ?: continue
            out += SearchHit(id = id, title = title)
        }
        return out
    }

    /**
     * Series iff the post declares type `t`, or carries a real season/episode id. Movie posts return
     * `episodes: [null]` and an empty/minimal season list, which must not read as a series.
     */
    private fun isSeriesPost(post: JSONObject): Boolean {
        if (post.str("type").equals("t", ignoreCase = true)) return true
        val seasons = post.optJSONArray("season")
        if (seasons != null) {
            for (i in 0 until seasons.length()) {
                val season = seasons.optJSONObject(i) ?: continue
                if (!season.str("id").isNullOrBlank()) return true
            }
        }
        val episodes = post.optJSONArray("episodes")
        if (episodes != null) {
            for (i in 0 until episodes.length()) {
                val episode = episodes.optJSONObject(i) ?: continue
                if (!episode.str("id").isNullOrBlank()) return true
            }
        }
        return false
    }

    /** Soft tie-break only: post years are often the latest-season year, never a hard series filter. */
    private fun yearBonus(wantedYear: Int?, post: JSONObject): Double {
        val target = wantedYear ?: return 0.0
        val raw = post.str("year") ?: return 0.0
        val year = YEAR_RX.find(raw)?.value?.toIntOrNull() ?: return 0.0
        return when {
            year == target -> 0.2
            kotlin.math.abs(year - target) <= 1 -> 0.08
            else -> -0.2
        }
    }

    /**
     * Resolves the requested episode id. The authoritative path is the matched season's paged
     * `episodes.php` list. The post-embedded episode list / `nextPageSeason` belong to the post's
     * *selected* (latest) season, so they are only used when that season is the requested one —
     * otherwise an episode number could silently resolve into the wrong season.
     */
    private suspend fun resolveEpisodeId(
        root: String,
        ott: String,
        post: JSONObject,
        season: Int,
        episode: Int,
    ): String? {
        val seasons = post.optJSONArray("season")
        var targetSeasonId: String? = null
        var selectedSeasonNumber: Int? = null
        if (seasons != null) {
            for (i in 0 until seasons.length()) {
                val entry = seasons.optJSONObject(i) ?: continue
                val number = netMirrorSeasonNumber(entry.str("s"), i)
                if (entry.optBoolean("selected", false)) selectedSeasonNumber = number
                if (number == season) targetSeasonId = entry.str("id")
            }
        }
        if (targetSeasonId != null) {
            pagedEpisode(root, ott, targetSeasonId, episode)?.let { return it }
        }
        val nextSeason = post.str("nextPageSeason")
        val embeddedBelongsToRequested = seasons == null || seasons.length() == 0 ||
            selectedSeasonNumber == season ||
            (selectedSeasonNumber == null && targetSeasonId != null && nextSeason == targetSeasonId)
        if (embeddedBelongsToRequested) {
            findEpisodeId(post.optJSONArray("episodes"), episode)?.let { return it }
            if (!nextSeason.isNullOrBlank() && nextSeason != targetSeasonId) {
                pagedEpisode(root, ott, nextSeason, episode)?.let { return it }
            }
        }
        return null
    }

    /** Pages `episodes.php` until the episode is found or the catalog says there are no more pages. */
    private suspend fun pagedEpisode(root: String, ott: String, seasonId: String, episode: Int): String? {
        var page = 1
        while (page <= MAX_EP_PAGES) {
            val json = apiGet(
                root,
                "episodes.php?id=${URLEncoder.encode(seasonId, "UTF-8")}&page=$page",
                ott,
                EPISODES_TIMEOUT_MS,
            ) ?: break
            findEpisodeId(json.optJSONArray("episodes"), episode)?.let { return it }
            if (json.optInt("nextPageShow", 0) != 1) break
            page++
        }
        return null
    }

    private fun findEpisodeId(arr: JSONArray?, wantedEpisode: Int): String? {
        if (arr == null) return null
        for (i in 0 until arr.length()) {
            val entry = arr.optJSONObject(i) ?: continue
            if (netMirrorEpisodeNumber(entry.str("ep")) == wantedEpisode) {
                return entry.str("id")
            }
        }
        return null
    }

    private fun playbackHeaders(referer: String): Map<String, String> {
        val origin = ORIGIN_RX.find(referer)?.value ?: referer.trimEnd('/')
        return mapOf(
            "User-Agent" to UA,
            "Referer" to referer,
            "Origin" to origin,
        )
    }

    private data class OttLane(val code: String, val label: String)

    private data class SearchHit(val id: String, val title: String)

    private data class Posted(val hit: SearchHit, val titleScore: Double, val post: JSONObject)

    private data class LaneOutcome(val results: List<ScraperResult>, val reachedServer: Boolean)

    companion object {
        const val ID = "streamflow-netmirror"
        private const val PROVIDER = "NetMirror"
        private const val FALLBACK_ROOT = "https://tv.imgcdn.kim/newtv"
        private const val DEFAULT_REFERER = "https://net90.cc"
        private const val MAX_RESULTS = 6
        private const val MAX_POST_CHECKS = 3
        private const val MAX_EP_PAGES = 100
        private const val TITLE_ACCEPT_MIN = 0.6
        private const val ROOT_PICK_TIMEOUT_MS = 10_000L
        private const val PROBE_TIMEOUT_MS = 3_000L
        private const val LANE_TIMEOUT_MS = 12_000L
        private const val MIN_RETRY_LANE_MS = 4_000L
        private const val MIN_RETRY_PICK_MS = 2_000L
        private const val SEARCH_TIMEOUT_MS = 6_000L
        private const val POST_TIMEOUT_MS = 8_000L
        private const val POST_CALL_TIMEOUT_MS = 7_000L
        private const val EPISODES_TIMEOUT_MS = 6_000L
        private const val PLAYER_TIMEOUT_MS = 6_000L
        private const val MASTER_TIMEOUT_MS = 5_000L
        private const val DISCOVERY_TIMEOUT_MS = 3_500L

        private val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/137.0.0.0 Safari/537.36"
        private val API_HEADERS = mapOf(
            "User-Agent" to UA,
            "Accept" to "application/json, text/plain, */*",
            "X-Requested-With" to "NetmirrorNewTV v1.0",
        )
        private val DISCOVERY_HEADERS = API_HEADERS
        private val OTT_LANES = listOf(
            OttLane("nf", "Netflix"),
            OttLane("pv", "Prime Video"),
            OttLane("hs", "Hotstar"),
        )
        private val DISCOVERY_ORIGINS = listOf(
            "https://mobiledetects.com",
            "https://mobiledetect.app",
            "https://mobidetect.art",
            "https://mobidetect.cc",
            "https://mobidetect.click",
            "https://mobidetect.ink",
            "https://mobidetect.live",
            "https://mobidetect.pro",
        )

        /** Last origin decoded from a `checknewtv.php` token; cleared whenever a pick/retry proves it dead. */
        @Volatile
        private var cachedDiscoveryRoot: String? = null

        internal fun clearDiscoveryCacheForTests() {
            cachedDiscoveryRoot = null
        }

        /**
         * Pick budget for a fresh-root retry given the scrape's remaining deadline, or null when the
         * remaining time cannot fit a meaningful pick plus retry lanes. Always leaves at least
         * [MIN_RETRY_LANE_MS] for the retried lanes.
         */
        internal fun retryPickBudgetMs(remainingMs: Long): Long? {
            val usable = remainingMs - MIN_RETRY_LANE_MS
            if (usable < MIN_RETRY_PICK_MS) return null
            return minOf(usable, ROOT_PICK_TIMEOUT_MS)
        }
    }
}

private val YEAR_RX = Regex("(?:19|20)\\d{2}")
private val FIRST_INT_RX = Regex("(\\d+)")
private val NEWTV_SUFFIX_RX = Regex("/newtv$", RegexOption.IGNORE_CASE)
private val ORIGIN_RX = Regex("^(https?://[^/]+)", RegexOption.IGNORE_CASE)

/** Normalizes a candidate API origin to the `/newtv` API directory (idempotent). */
internal fun netMirrorNormalizeRoot(input: String): String {
    val trimmed = input.trim().trimEnd('/')
    return if (NEWTV_SUFFIX_RX.containsMatchIn(trimmed)) trimmed else "$trimmed/newtv"
}

/** Decodes a `checknewtv.php` `token_hash` (base64 of the API origin); null when not an http(s) origin. */
internal fun decodeNetMirrorTokenHash(hash: String): String? = runCatching {
    val raw = hash.trim()
    val bytes = runCatching { Base64.getDecoder().decode(raw) }
        .getOrElse { Base64.getUrlDecoder().decode(raw) }
    String(bytes, Charsets.UTF_8).trim()
        .takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
}.getOrNull()

/** Season number from a season label like `"Season 1 (8 EP)"`; falls back to the list index (+1). */
internal fun netMirrorSeasonNumber(label: String?, index: Int): Int =
    label?.let { FIRST_INT_RX.find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: (index + 1)

/** Episode number from an `ep` field (`"3"`, `"E12"`, …); null when no number is present. */
internal fun netMirrorEpisodeNumber(ep: String?): Int? =
    ep?.let { FIRST_INT_RX.find(it)?.groupValues?.get(1)?.toIntOrNull() }

/**
 * Title similarity in [0,1] over normalized token sets: exact token-set matches score 1.0, and a
 * candidate that contains the whole wanted title stays high even with extra words attached.
 */
private val LEADING_INDEX_RX = Regex("^\\d+\\.\\s*")

/**
 * Normalizes a master-declared audio language for the Multi-Audio label, or null for unknown
 * renditions (`LANGUAGE="und"`, `NAME="6. Unknown"`) that must not count as a second language.
 */
internal fun netMirrorKnownAudioLanguage(label: String): String? {
    val cleaned = label.trim().replace(LEADING_INDEX_RX, "").trim()
    if (cleaned.isEmpty()) return null
    return if (
        cleaned.equals("Unknown", ignoreCase = true) ||
        cleaned.equals("Undetermined", ignoreCase = true) ||
        cleaned.equals("und", ignoreCase = true)
    ) {
        null
    } else {
        cleaned
    }
}

internal fun netMirrorTitleScore(candidate: String, wanted: String): Double {
    val candidateTokens = normTitle(candidate).split(' ').filter { it.isNotBlank() }.toSet()
    val wantedTokens = normTitle(wanted).split(' ').filter { it.isNotBlank() }.toSet()
    if (candidateTokens.isEmpty() || wantedTokens.isEmpty()) return 0.0
    val common = candidateTokens.intersect(wantedTokens).size
    val dice = 2.0 * common / (candidateTokens.size + wantedTokens.size)
    val wantedCovered = common.toDouble() / wantedTokens.size
    val candidateCovered = common.toDouble() / candidateTokens.size
    var score = maxOf(dice, wantedCovered * 0.85 + candidateCovered * 0.15)
    val candidateJoined = candidateTokens.joinToString(" ")
    val wantedJoined = wantedTokens.joinToString(" ")
    if (candidateJoined == wantedJoined) {
        score = 1.0
    } else if (wantedJoined.isNotBlank() && candidateJoined.contains(wantedJoined)) {
        score = maxOf(score, 0.8)
    }
    return score.coerceIn(0.0, 1.0)
}
