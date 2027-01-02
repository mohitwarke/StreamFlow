package com.streamflow.app.integrations.scrapers

import com.streamflow.app.integrations.debrid.DebridConfig
import com.streamflow.app.playback.ProviderHealthTracker
import com.streamflow.app.playback.ProviderOutcome
import com.streamflow.app.playback.ProviderOutcomeKind
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Fixed live lookup target used for direct Sources Hub smoke probes. */
data class ScraperProbeTarget(
    val label: String,
    val request: ScrapeRequest,
)

/** Result of one direct Sources Hub smoke probe against a provider's real scraper chain. */
data class ScraperProbeResult(
    val providerId: String,
    val providerName: String,
    val outcome: ProviderOutcome,
    val latencyMs: Long,
    val linkCount: Int,
    val detail: String? = null,
    val targetLabel: String = "",
) {
    val outcomeKind: ProviderOutcomeKind
        get() = when (outcome) {
            is ProviderOutcome.Success -> ProviderOutcomeKind.SUCCESS
            ProviderOutcome.Empty -> ProviderOutcomeKind.EMPTY
            is ProviderOutcome.Skipped -> ProviderOutcomeKind.SKIPPED
            ProviderOutcome.Timeout -> ProviderOutcomeKind.TIMEOUT
            is ProviderOutcome.HttpError -> ProviderOutcomeKind.HTTP_ERROR
            is ProviderOutcome.NetworkError -> ProviderOutcomeKind.NETWORK_ERROR
        }
}

object ScraperProbeTargets {
    val DEFAULT = ScraperProbeTarget(
        label = "Dune: Part Two (2024)",
        request = ScrapeRequest(
            tmdbId = "693134",
            mediaType = "movie",
            season = 1,
            episode = 1,
            title = "Dune: Part Two",
            year = 2024,
            imdbId = "tt15239678",
            bypassCache = true,
        ),
    )

    val ANIME = ScraperProbeTarget(
        label = "Jujutsu Kaisen S01E01 (2020)",
        request = ScrapeRequest(
            tmdbId = "95479",
            mediaType = "tv",
            season = 1,
            episode = 1,
            title = "Jujutsu Kaisen",
            year = 2020,
            bypassCache = true,
        ),
    )

    val ARCHIVE = ScraperProbeTarget(
        label = "5 Fingers (1952)",
        request = ScrapeRequest(
            tmdbId = "59087",
            mediaType = "movie",
            season = 1,
            episode = 1,
            title = "5 Fingers",
            year = 1952,
            bypassCache = true,
        ),
    )

    fun forScraper(scraper: NativeScraper): ScraperProbeTarget = when (scraper.id) {
        "streamflow-archiveorg" -> ARCHIVE
        in NativeScrapers.ANIME_ONLY_IDS -> ANIME
        else -> DEFAULT
    }
}

/**
 * Runs direct Sources Hub provider smoke probes. Each probe exercises the provider's real scraper
 * chain on a fixed target with bounded concurrency. Only [ProviderHealthTracker.recordDiagnostic]
 * is written, so probe results never alter playback circuit-breaker state.
 */
class ScraperProbeRunner(
    private val nativeScrapers: NativeScrapers,
    private val healthTracker: ProviderHealthTracker = ProviderHealthTracker.shared,
) {
    fun targetLabels(): Map<String, String> = nativeScrapers.providers.associate { scraper ->
        scraper.id to ScraperProbeTargets.forScraper(scraper).label
    }

    suspend fun probe(
        providerId: String,
        debridConfig: DebridConfig = DebridConfig.NONE,
    ): ScraperProbeResult? {
        val scraper = nativeScrapers.providers.firstOrNull { it.id == providerId } ?: return null
        val result = try {
            withContext(Dispatchers.Default) {
                nativeScrapers.probeScraper(scraper, debridConfig)
            }
        } catch (e: CancellationException) {
            throw e
        }
        healthTracker.recordDiagnostic(
            providerId = result.providerId,
            outcome = result.outcomeKind,
            latencyMs = result.latencyMs,
            candidateCount = result.linkCount,
            detail = result.detail,
        )
        return result
    }

    suspend fun probeAll(
        providerIds: Collection<String>? = null,
        debridConfig: DebridConfig = DebridConfig.NONE,
        concurrency: Int = DEFAULT_CONCURRENCY,
        onResult: suspend (ScraperProbeResult) -> Unit = {},
    ): List<ScraperProbeResult> = coroutineScope {
        val idSet = providerIds?.toSet()
        val targets = nativeScrapers.providers.filter { idSet == null || it.id in idSet }
        val semaphore = Semaphore(concurrency.coerceAtLeast(1))
        val results = Collections.synchronizedList(ArrayList<ScraperProbeResult>())
        targets.map { scraper ->
            launch(Dispatchers.Default) {
                val result = semaphore.withPermit {
                    nativeScrapers.probeScraper(scraper, debridConfig)
                }
                healthTracker.recordDiagnostic(
                    providerId = result.providerId,
                    outcome = result.outcomeKind,
                    latencyMs = result.latencyMs,
                    candidateCount = result.linkCount,
                    detail = result.detail,
                )
                results += result
                onResult(result)
            }
        }.joinAll()
        results.toList()
    }

    companion object {
        const val DEFAULT_CONCURRENCY = 4
    }
}
