package com.streamflow.app.integrations.scrapers

import com.streamflow.app.browser.DetectedSubtitleTrack
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.integrations.debrid.DebridConfig
import com.streamflow.app.integrations.debrid.DebridProviders
import com.streamflow.app.integrations.debrid.DebridResolver
import com.streamflow.app.integrations.debrid.DebridTorrent
import com.streamflow.app.integrations.debrid.videoMimeTypeForFileName
import com.streamflow.app.playback.PlaybackCompatibilityChecker
import com.streamflow.app.playback.PlaybackDecisionState
import com.streamflow.app.playback.ProviderOutcome
import com.streamflow.app.playback.StreamCandidateProvider
import com.streamflow.app.playback.StreamFormat
import com.streamflow.app.playback.StreamScoring
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Registry of built-in native scrapers (adapted from upstream GPLv3 sources; see THIRD_PARTY_NOTICES.md) plus adapters that expose
 * each scraper as a [StreamCandidateProvider] for [com.streamflow.app.playback.SourceResolver].
 */
class NativeScrapers(
    private val http: ScraperHttp = ScraperHttp.shared,
    val providers: List<NativeScraper> = defaultProviders(http),
    private val debridResolver: DebridResolver = DebridResolver(http),
) {

    /** Wraps every matching native scraper as a parallel candidate provider for one content request. */
    fun candidateProviders(
        request: ScrapeRequest,
        enabledIds: Set<String>? = null,
        debridConfig: DebridConfig = DebridConfig.NONE,
    ): List<StreamCandidateProvider> = candidateProviders(enabledIds, debridConfig) { request }

    /**
     * Same as above, but resolves the [ScrapeRequest] lazily once (e.g. TMDB/IMDb id bridging) and shares
     * the result across every scraper provider.
     */
    fun candidateProviders(
        enabledIds: Set<String>? = null,
        debridConfig: DebridConfig = DebridConfig.NONE,
        requestProvider: suspend () -> ScrapeRequest?,
    ): List<StreamCandidateProvider> {
        val total = providers.size
        val debridReady = debridConfig.hasAnyKey
        val eligible = providers.filter { scraper ->
            if (scraper.id == TORRENTIO_SCRAPER_ID && !debridReady) return@filter false
            if (enabledIds == null) scraper.id !in LAST_RESORT_IDS else scraper.id in enabledIds
        }
        val requestAttempt = java.util.concurrent.atomic.AtomicReference<CompletableDeferred<ScrapeRequest?>?>(null)
        suspend fun sharedRequest(): ScrapeRequest? {
            while (true) {
                val existing = requestAttempt.get()
                if (existing != null) {
                    return try {
                        existing.await()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        if (existing.isCancelled) continue else throw e
                    }
                }
                val created = CompletableDeferred<ScrapeRequest?>()
                if (!requestAttempt.compareAndSet(null, created)) continue
                return try {
                    val resolved = withTimeoutOrNull(4_000L) { requestProvider() }
                    created.complete(resolved)
                    resolved
                } catch (e: kotlinx.coroutines.CancellationException) {
                    requestAttempt.compareAndSet(created, null)
                    created.cancel(e)
                    throw e
                } catch (_: Throwable) {
                    created.complete(null)
                    null
                }
            }
        }

        return eligible.map { scraper ->
            val index = providers.indexOf(scraper).coerceAtLeast(0)
            val providerBoost = if (total <= 1) 0 else ((total - 1 - index) * 10) / (total - 1)
            object : StreamCandidateProvider {
                override val providerId: String = scraper.id
                override val displayName: String = displayName(scraper)
                override val budgetMs: Long = scraper.budgetMs + if (
                    scraper.id == TORRENTIO_SCRAPER_ID && debridReady
                ) {
                    DEBRID_RESOLUTION_BUDGET_MS
                } else {
                    1_500L
                }
                override val isPriority: Boolean = scraper.id in PRIORITY_IDS
                override val isLastResort: Boolean = scraper.id in LAST_RESORT_IDS
                override val isAnimeOnly: Boolean = scraper.id in ANIME_ONLY_IDS
                override val supportsRetry: Boolean = scraper.id !in LAST_RESORT_IDS && scraper.id !in ANIME_ONLY_IDS

                override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> =
                    (fetchOutcome() as? ProviderOutcome.Success)?.candidates.orEmpty()

                override suspend fun fetchOutcome(): ProviderOutcome {
                    val request = sharedRequest() ?: return ProviderOutcome.Skipped("missing-request")
                    // Every built-in native scraper keys on a numeric TMDB id (IMDb/title fallback in
                    // resolveScrapeRequest only fills the request for plugins/addons when TMDB is slow).
                    if (!Regex("^\\d+$").matches(request.tmdbId)) return ProviderOutcome.Skipped("no-tmdb-id")
                    if (scraper.id in ANIME_ONLY_IDS) {
                        val isAnime = withTimeoutOrNull(ANIME_CHECK_WAIT_MS) {
                            http.isAnimeTmdbOrNull(request.tmdbId, isMovie = request.isMovie)
                        } ?: return ProviderOutcome.NetworkError("anime-lookup-failed")
                        if (!isAnime) return ProviderOutcome.Skipped("not-anime")
                    }
                    // Let SourceResolver own the single outer timeout so hangs record Timeout properly.
                    val tracker = ScrapeErrorTracker()
                    val run = runScraper(scraper, request, tracker)
                    val playable = playableResults(scraper, request, run.results, debridConfig)
                    val mapped = playable
                        .mapNotNull { it.toResolvedCandidate(scraper, providerBoost) }
                        .take(MAX_RESULTS_PER_SCRAPER)
                    if (mapped.isNotEmpty()) return ProviderOutcome.Success(mapped)
                    failureOutcome(tracker, run.exception)?.let { return it }
                    return if (request.tmdbId.isBlank()) ProviderOutcome.Skipped("no-tmdb-id") else ProviderOutcome.Empty
                }
            }
        }
    }

    private data class ScraperRun(
        val results: List<ScraperResult>,
        val exception: ProviderOutcome? = null,
    )

    private suspend fun runScraper(
        scraper: NativeScraper,
        request: ScrapeRequest,
        tracker: ScrapeErrorTracker,
    ): ScraperRun = try {
        val results = withContext(tracker) { scraper.getStreams(request) }
        ScraperRun(results)
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        ScraperRun(emptyList(), ProviderOutcome.NetworkError(e.message))
    } catch (e: Exception) {
        ScraperRun(emptyList(), ProviderOutcome.NetworkError(e.message))
    }

    private suspend fun playableResults(
        scraper: NativeScraper,
        request: ScrapeRequest,
        results: List<ScraperResult>,
        debridConfig: DebridConfig,
    ): List<ScraperResult> = if (scraper.id == TORRENTIO_SCRAPER_ID) {
        if (debridConfig.hasAnyKey) resolveTorrentio(results, request, debridConfig) else emptyList()
    } else {
        results
    }

    private fun failureOutcome(
        tracker: ScrapeErrorTracker,
        exceptionOutcome: ProviderOutcome? = null,
    ): ProviderOutcome? {
        if (tracker.lastTimeout) return ProviderOutcome.Timeout
        val detail = tracker.lastDetail?.trim()?.takeIf { it.isNotEmpty() }
        val explicitHttp = tracker.lastHttpCode
        if (detail != null && explicitHttp != null) return ProviderOutcome.HttpError(explicitHttp, detail)
        if (detail != null) return ProviderOutcome.NetworkError(detail)
        tracker.lastTransientHttpCode?.let { return ProviderOutcome.HttpError(it) }
        tracker.lastNetworkError?.let { return ProviderOutcome.NetworkError(it) }
        return exceptionOutcome
    }

    private fun failureDetail(outcome: ProviderOutcome, tracker: ScrapeErrorTracker): String? = when (outcome) {
        ProviderOutcome.Timeout -> tracker.lastDetail?.trim()?.takeIf { it.isNotEmpty() } ?: "Timed out"
        is ProviderOutcome.HttpError -> tracker.lastDetail?.trim()?.takeIf { it.isNotEmpty() }
            ?: outcome.message?.trim()?.takeIf { it.isNotEmpty() }
            ?: "HTTP ${outcome.statusCode}"
        is ProviderOutcome.NetworkError -> tracker.lastDetail?.trim()?.takeIf { it.isNotEmpty() }
            ?: outcome.message?.trim()?.takeIf { it.isNotEmpty() }
        is ProviderOutcome.Skipped -> outcome.reason
        else -> null
    }

    /** Runs one direct smoke probe through the same scraper chain and classification as playback. */
    internal suspend fun probeScraper(
        scraper: NativeScraper,
        debridConfig: DebridConfig = DebridConfig.NONE,
    ): ScraperProbeResult {
        val target = ScraperProbeTargets.forScraper(scraper)
        val providerName = displayName(scraper)
        if (scraper.id == TORRENTIO_SCRAPER_ID && !debridConfig.hasAnyKey) {
            return ScraperProbeResult(
                providerId = scraper.id,
                providerName = providerName,
                outcome = ProviderOutcome.Skipped("debrid-not-configured"),
                latencyMs = 0L,
                linkCount = 0,
                detail = "Debrid not configured",
                targetLabel = target.label,
            )
        }
        val tracker = ScrapeErrorTracker()
        val startedMs = System.currentTimeMillis()
        val timeoutMs = scraper.budgetMs + EXTRA_OUTER_TIMEOUT_MS
        val run = try {
            withTimeoutOrNull(timeoutMs) {
                runScraper(scraper, target.request, tracker)
            }
        } catch (e: CancellationException) {
            throw e
        }
        val latencyMs = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)
        if (run == null) {
            val detail = tracker.lastDetail?.trim()?.takeIf { it.isNotEmpty() }
                ?: "Timed out after ${timeoutMs / 1000}s"
            return ScraperProbeResult(
                providerId = scraper.id,
                providerName = providerName,
                outcome = ProviderOutcome.Timeout,
                latencyMs = latencyMs,
                linkCount = 0,
                detail = detail,
                targetLabel = target.label,
            )
        }
        val playable = try {
            playableResults(scraper, target.request, run.results, debridConfig)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val detail = e.message?.trim()?.takeIf { it.isNotEmpty() } ?: "Probe failed"
            return ScraperProbeResult(
                providerId = scraper.id,
                providerName = providerName,
                outcome = ProviderOutcome.NetworkError(detail),
                latencyMs = latencyMs,
                linkCount = 0,
                detail = detail,
                targetLabel = target.label,
            )
        }
        val mapped = playable
            .mapNotNull { it.toResolvedCandidate(scraper, 0) }
            .take(MAX_RESULTS_PER_SCRAPER)
        if (mapped.isNotEmpty()) {
            return ScraperProbeResult(
                providerId = scraper.id,
                providerName = providerName,
                outcome = ProviderOutcome.Success(mapped),
                latencyMs = latencyMs,
                linkCount = mapped.size,
                detail = null,
                targetLabel = target.label,
            )
        }
        val failure = failureOutcome(tracker, run.exception) ?: ProviderOutcome.Empty
        return ScraperProbeResult(
            providerId = scraper.id,
            providerName = providerName,
            outcome = failure,
            latencyMs = latencyMs,
            linkCount = 0,
            detail = failureDetail(failure, tracker),
            targetLabel = target.label,
        )
    }

    fun probeTargetLabels(): Map<String, String> = providers.associate { scraper ->
        scraper.id to ScraperProbeTargets.forScraper(scraper).label
    }

    /** Metadata for the Sources Hub provider manager (priority order preserved). */
    fun providerInfos(debridConfigured: Boolean = false): List<ScraperProviderInfo> = providers.map { scraper ->
        val requiresDebrid = scraper.id == TORRENTIO_SCRAPER_ID
        ScraperProviderInfo(
            id = scraper.id,
            name = displayName(scraper),
            description = scraper.description,
            budgetMs = scraper.budgetMs,
            isPriority = scraper.id in PRIORITY_IDS,
            isAnimeOnly = scraper.id in ANIME_ONLY_IDS,
            isLastResort = scraper.id in LAST_RESORT_IDS,
            requiresDebrid = requiresDebrid,
            isAvailable = if (requiresDebrid) debridConfigured else scraper.id !in UNAVAILABLE_IDS,
        )
    }

    private suspend fun resolveTorrentio(
        results: List<ScraperResult>,
        request: ScrapeRequest,
        config: DebridConfig,
    ): List<ScraperResult> {
        if (results.isEmpty()) return emptyList()
        val torrents = results.mapNotNull { result ->
            val hash = result.torrentHash() ?: return@mapNotNull null
            DebridTorrent(
                hash = hash,
                fileIdx = result.fileIdx,
                fileName = result.fileName,
                title = result.title,
                season = if (request.isMovie) null else request.season,
                episode = if (request.isMovie) null else request.episode,
            )
        }
        val resolved = debridResolver.resolveTorrents(config, torrents)
        if (resolved.isEmpty()) return emptyList()
        val byKey = resolved.associateBy {
            torrentKey(it.torrent.hash, it.torrent.fileIdx, it.torrent.fileName)
        }
        return results.mapNotNull { result ->
            val hash = result.torrentHash() ?: return@mapNotNull null
            val link = byKey[torrentKey(hash, result.fileIdx, result.fileName)]?.link ?: return@mapNotNull null
            val mime = videoMimeTypeForFileName(link.fileName) ?: result.mimeType
            result.copy(
                url = link.url,
                fileName = link.fileName ?: result.fileName,
                mimeType = mime,
                provider = "Torrentio · ${DebridProviders.shortName(link.providerId)}",
                type = when {
                    mime?.contains("matroska", ignoreCase = true) == true -> "mkv"
                    mime?.contains("webm", ignoreCase = true) == true -> "webm"
                    mime?.contains("mp4", ignoreCase = true) == true -> "mp4"
                    else -> "direct"
                },
            )
        }
    }

    private fun torrentKey(hash: String, fileIdx: Int?, fileName: String?): String =
        "${hash.lowercase()}:${fileIdx ?: -1}:${fileName.orEmpty()}"

    private fun ScraperResult.torrentHash(): String? {
        infoHash?.trim()?.lowercase()?.takeIf { HASH_REGEX.matches(it) }?.let { return it }
        return TORRENT_URL_REGEX.find(url.trim())?.groupValues?.get(1)?.lowercase()
            ?.takeIf { HASH_REGEX.matches(it) }
    }

    suspend fun scrape(scraper: NativeScraper, request: ScrapeRequest): List<ScraperResult> =
        try {
            withTimeoutOrNull(scraper.budgetMs) { scraper.getStreams(request) }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    suspend fun validateDebridKey(providerId: String, apiKey: String): Boolean =
        debridResolver.validate(providerId, apiKey)

    companion object {
        private const val MAX_RESULTS_PER_SCRAPER = 24
        private const val ANIME_CHECK_WAIT_MS = 6_000L
        private const val DEBRID_RESOLUTION_BUDGET_MS = 12_500L
        private const val EXTRA_OUTER_TIMEOUT_MS = 1_500L

        fun resultToCandidate(
            scraper: NativeScraper,
            result: ScraperResult,
            providerBoost: Int,
        ): ResolvedStreamCandidate? = result.toResolvedCandidate(scraper, providerBoost)

        val PRIORITY_IDS = setOf("streamflow-cncverse", "streamflow-hdhub")
        val ANIME_ONLY_IDS = setOf(
            "streamflow-animesalt",
            "streamflow-anizone",
            "streamflow-kickassanime",
            "streamflow-anikage",
            "streamflow-megaplay",
        )
        val LAST_RESORT_IDS = setOf(TORRENTIO_SCRAPER_ID)
        val UNAVAILABLE_IDS = emptySet<String>()
        private val HASH_REGEX = Regex("^[0-9a-f]{40}$")
        private val TORRENT_URL_REGEX = Regex("^torrent://([0-9a-fA-F]{40})(?:/.*)?$")
        private val EXCLUDED_FORWARD_HEADERS = setOf(
            "referer",
            "origin",
            "user-agent",
            "cookie",
            "host",
            "connection",
            "content-length",
            "accept-encoding",
            "transfer-encoding",
        )

        private val QUALITY_4K = Regex("2160p|4k|uhd", RegexOption.IGNORE_CASE)

        /**
         * Priority order: CNCVerse > HdHub > VidRock > Vidy > MovieBox > HDhub4u > 4KHDHub >
         * VegaMovies > Hindmoviez > MoviesDrive > Punkflix > PurStream > 111477 > MoveNerds >
         * 4Movies > LMScript > DesiFlix > VidLink > KickAssAnime > MegaPlay > AnimeSalt > AniZone > AniKage >
         * Internet Archive.
         * Torrentio is registered as a disabled-by-default last-resort provider resolved via configured debrid.
         *
         * NetMirror is intentionally disabled: its CDN currently serves an anti-abuse "too much traffic"
         * placeholder clip instead of real content, so it would only surface unplayable links.
         */
        fun defaultProviders(http: ScraperHttp): List<NativeScraper> = listOf(
            CncVerseScraper(http),
            HdHubScraper(http),
            VidRockScraper(http),
            VidyScraper(http),
            MovieBoxScraper(http),
            // NetMirrorScraper(http), // Disabled: CDN serves "too much traffic" placeholder video.
            Hdhub4uScraper(http),
            FourKHdHubScraper(http),
            VegaMoviesScraper(http),
            HindmoviezScraper(http),
            MoviesDriveScraper(http),
            PunkflixScraper(http),
            PurStreamScraper(http),
            Addon111477Scraper(http),
            MoveNerdsScraper(http),
            FourMoviesScraper(http),
            LmScriptScraper(http),
            DesiFlixScraper(http),
            VidLinkScraper(http),
            KickAssAnimeScraper(http),
            MegaPlayScraper(http),
            AnimeSaltScraper(http),
            AniZoneScraper(http),
            AniKageScraper(http),
            ArchiveOrgScraper(http),
            TorrentioScraper(http),
        )

        fun displayName(scraper: NativeScraper): String =
            scraper.name.substringAfter("· ").trim().ifBlank { scraper.name }

        internal fun ScraperResult.toResolvedCandidate(
            scraper: NativeScraper,
            providerBoost: Int,
        ): ResolvedStreamCandidate? {
            val cleanUrl = url.trim()
            if (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true)) {
                return null
            }
            val sourceName = provider?.takeIf { it.isNotBlank() }?.trim() ?: displayName(scraper)
            val hintMime = mimeType?.trim()?.takeIf { it.isNotEmpty() }
            val format = PlaybackCompatibilityChecker.classifyFormat(cleanUrl, hintMime)
            if (format == StreamFormat.BLOB_OR_MSE || format == StreamFormat.PROTECTED_DRM) return null

            val formatLabel = typeLabel(type, format)
            val qualityLabel = quality
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("Unknown", ignoreCase = true) }
                ?.let { if (QUALITY_4K.containsMatchIn(it)) "4K" else it }

            val headers = headers.orEmpty()
            fun header(name: String): String? = headers.entries
                .firstOrNull { it.key.equals(name, ignoreCase = true) }
                ?.value
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            val referer = header("Referer")
            val origin = header("Origin")
            val userAgent = header("User-Agent")
            val cookie = header("Cookie")
            val extraHeaders = headers.filterKeys { key ->
                key.lowercase() !in EXCLUDED_FORWARD_HEADERS
            }

            val subtitleTracks = subtitles.mapNotNull { sub ->
                val subUrl = sub.url.trim()
                if (!subUrl.startsWith("http://", ignoreCase = true) && !subUrl.startsWith("https://", ignoreCase = true)) {
                    return@mapNotNull null
                }
                val lang = sub.lang.trim().takeIf { it.isNotEmpty() }
                val subHeaders = sub.headers
                    ?.entries
                    ?.mapNotNull { (k, v) ->
                        val ck = k.trim()
                        val cv = v.trim()
                        if (ck.isEmpty() || cv.isEmpty() || ck.lowercase() in EXCLUDED_FORWARD_HEADERS) {
                            null
                        } else {
                            ck to cv
                        }
                    }
                    ?.toMap()
                    .orEmpty()
                DetectedSubtitleTrack(
                    url = subUrl,
                    label = sub.label?.trim()?.takeIf { it.isNotEmpty() } ?: lang?.uppercase() ?: "Subtitle",
                    language = lang,
                    mimeType = subtitleMimeType(subUrl, sub.mimeType),
                    headers = subHeaders,
                )
            }

            val rawName = name
            val rawSize = size
            val hasMultiAudio = StreamScoring.detectMultiAudio(title, rawName, language)
            val resultSubtitleCount = subtitleCount
            val subtitleParts = buildList {
                if (hasMultiAudio) add("Multi-Audio")
                rawName?.trim()?.takeIf { it.isNotEmpty() && !it.equals(title, ignoreCase = true) }?.let(::add)
                language?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
                rawSize?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            }.distinct()

            return ResolvedStreamCandidate(
                id = "${scraper.id}-${cleanUrl.hashCode()}",
                sourceId = scraper.id,
                sourceName = sourceName,
                title = title.trim().ifBlank { name?.trim()?.ifBlank { sourceName } ?: sourceName },
                subtitle = subtitleParts.joinToString(" · ").takeIf { it.isNotEmpty() },
                url = cleanUrl,
                qualityLabel = qualityLabel,
                formatLabel = formatLabel,
                priorityScore = StreamScoring.score(qualityLabel, format, hasMultiAudio) + providerBoost,
                refererUrl = referer,
                originUrl = origin,
                userAgent = userAgent,
                cookieHeader = cookie,
                extraHeaders = extraHeaders,
                subtitleTracks = subtitleTracks,
                decisionState = PlaybackDecisionState.COMPATIBLE_STREAM_DETECTED,
                language = language?.trim()?.takeIf { it.isNotEmpty() },
                size = rawSize?.trim()?.takeIf { it.isNotEmpty() },
                mimeType = hintMime,
                hasMultiAudio = hasMultiAudio,
                subtitleCount = resultSubtitleCount,
            )
        }

        private fun typeLabel(rawType: String?, format: StreamFormat): String = when (rawType?.lowercase()) {
            "hls" -> "HLS"
            "dash" -> "DASH"
            "mp4" -> "MP4"
            "mkv" -> "MKV"
            "webm" -> "WebM"
            "direct" -> when (format) {
                StreamFormat.HLS -> "HLS"
                StreamFormat.DASH -> "DASH"
                StreamFormat.MP4 -> "MP4"
                StreamFormat.WEBM -> "WebM"
                StreamFormat.MKV -> "MKV"
                else -> "Direct"
            }
            else -> when (format) {
                StreamFormat.HLS -> "HLS"
                StreamFormat.DASH -> "DASH"
                StreamFormat.MP4 -> "MP4"
                StreamFormat.WEBM -> "WebM"
                StreamFormat.MKV -> "MKV"
                else -> "Stream"
            }
        }

        private fun subtitleMimeType(url: String, declared: String? = null): String {
            val hint = declared?.trim()?.takeIf { it.isNotEmpty() }
            val inferred = com.streamflow.app.player.SubtitleMimeType.infer(url, hint)
            // A declared VTT/ASS/SSA type wins over the SRT default for extensionless URLs.
            if (inferred == com.streamflow.app.player.SubtitleMimeType.APPLICATION_SUBRIP &&
                hint != null &&
                hint != com.streamflow.app.player.SubtitleMimeType.APPLICATION_SUBRIP
            ) {
                return hint
            }
            return inferred
        }
    }
}
