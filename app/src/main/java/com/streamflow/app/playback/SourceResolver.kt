package com.streamflow.app.playback

import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/** Typed provider execution outcome separating real failures from empty/skipped results. */
sealed interface ProviderOutcome {
    data class Success(val candidates: List<ResolvedStreamCandidate>) : ProviderOutcome
    data object Empty : ProviderOutcome
    data class Skipped(val reason: String? = null) : ProviderOutcome
    data object Timeout : ProviderOutcome
    data class HttpError(val statusCode: Int, val message: String? = null) : ProviderOutcome
    data class NetworkError(val message: String? = null) : ProviderOutcome
}

val ProviderOutcome.isTransientFailure: Boolean
    get() = when (this) {
        is ProviderOutcome.NetworkError -> true
        is ProviderOutcome.HttpError -> statusCode == 429 || statusCode >= 500
        else -> false
    }

interface StreamCandidateProvider {
    val providerId: String
    val displayName: String
    val budgetMs: Long get() = 8_000L

    /** Priority-tier providers rank ahead of lower-tier candidates when published. */
    val isPriority: Boolean get() = false

    /** Last-resort providers run only when no regular source produced a candidate. */
    val isLastResort: Boolean get() = false

    /** Low-priority plugin providers run inside a separate bounded pool. */
    val isPlugin: Boolean get() = false

    /** Anime-only providers can be skipped or deprioritized before scheduling. */
    val isAnimeOnly: Boolean get() = false

    /**
     * Allows one bounded retry strictly on transient errors (network / HTTP 429 / 5xx).
     * Timeouts and plain [ProviderOutcome.Empty] results are never retried blindly.
     */
    val supportsRetry: Boolean get() = false

    /** Opt-in retry for empty results only when justified by diagnostics. */
    val supportsEmptyRetry: Boolean get() = false

    suspend fun fetchCandidates(): List<ResolvedStreamCandidate> = emptyList()

    suspend fun fetchOutcome(): ProviderOutcome {
        val candidates = fetchCandidates()
        return if (candidates.isEmpty()) ProviderOutcome.Empty else ProviderOutcome.Success(candidates)
    }
}

data class SourceResolutionUpdate(
    val candidates: List<ResolvedStreamCandidate> = emptyList(),
    val completedSources: Int = 0,
    val totalSources: Int = 0,
    val isSearching: Boolean = false,
)

/**
 * Parallel, bounded stream resolver adapted for 2 GB RAM Android TVs:
 * - Runs regular sources, plugins, and retries in separate bounded permit pools.
 * - Owns per-provider timeout budgets so hangs record [ProviderOutcomeKind.TIMEOUT] cleanly.
 * - Publishes candidates immediately as each source completes (priority boosts ranking only).
 * - Retries strictly on transient failures (never on timeout or plain empty by default).
 * - Merges duplicate URLs so subtitles and non-null headers/cookies survive across providers.
 * - Last-resort sources (Torrentio) run only when every regular source produced nothing.
 */
class SourceResolver(
    private val maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
    private val maxPluginConcurrency: Int = DEFAULT_MAX_PLUGIN_CONCURRENCY,
    private val health: ProviderHealthTracker = ProviderHealthTracker(),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val providerStaggerMs: Long = DEFAULT_PROVIDER_STAGGER_MS,
) {
    fun resolve(providers: List<StreamCandidateProvider>): Flow<SourceResolutionUpdate> = channelFlow {
        if (providers.isEmpty()) {
            send(SourceResolutionUpdate(isSearching = false))
            return@channelFlow
        }

        val now = clock()
        // Reserve half-open slots for regular providers only; last-resort providers acquire lazily
        // only when regular sources produce nothing so skipped providers never leak reservations.
        val regularCandidates = providers.filterNot { it.isLastResort }
        val lastResortCandidates = providers.filter { it.isLastResort }
        val regular = mutableListOf<StreamCandidateProvider>()
        var skippedCount = 0
        for (provider in regularCandidates) {
            if (health.tryAcquireExecution(provider.providerId, now)) {
                regular.add(provider)
            } else {
                skippedCount++
            }
        }
        val lastResort = lastResortCandidates.filter { !health.isOpen(it.providerId, now) }
        skippedCount += (lastResortCandidates.size - lastResort.size)
        val total = providers.size
        // Schedule priority and faster-budget providers ahead of heavier ones to avoid head-of-line blocking.
        regular.sortWith(
            compareByDescending<StreamCandidateProvider> { it.isPriority }
                .thenBy { it.isPlugin }
                .thenBy { it.isAnimeOnly }
                .thenBy { it.budgetMs },
        )

        val mainSemaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
        val pluginSemaphore = Semaphore(maxPluginConcurrency.coerceAtLeast(1))
        val retrySemaphore = Semaphore(MAX_RETRIES_AT_ONCE)
        val mutex = Mutex()
        val collected = linkedMapOf<String, ResolvedStreamCandidate>()
        var completed = skippedCount

        send(
            SourceResolutionUpdate(
                candidates = emptyList(),
                completedSources = skippedCount,
                totalSources = total,
                isSearching = total > skippedCount,
            ),
        )
        if (regular.isEmpty() && lastResort.isEmpty()) {
            send(
                SourceResolutionUpdate(
                    candidates = emptyList(),
                    completedSources = total,
                    totalSources = total,
                    isSearching = false,
                ),
            )
            return@channelFlow
        }

        fun recordOutcome(provider: StreamCandidateProvider, outcome: ProviderOutcome, latencyMs: Long) {
            val nowMs = clock()
            when (outcome) {
                is ProviderOutcome.Success -> {
                    health.recordSuccess(provider.providerId)
                    health.recordDiagnostic(
                        provider.providerId,
                        ProviderOutcomeKind.SUCCESS,
                        latencyMs,
                        outcome.candidates.size,
                        nowMs,
                    )
                }
                ProviderOutcome.Empty -> {
                    health.recordEmpty(provider.providerId)
                    health.recordDiagnostic(
                        provider.providerId,
                        ProviderOutcomeKind.EMPTY,
                        latencyMs,
                        0,
                        nowMs,
                    )
                }
                is ProviderOutcome.Skipped -> {
                    health.releaseHalfOpen(provider.providerId)
                    health.recordDiagnostic(
                        provider.providerId,
                        ProviderOutcomeKind.SKIPPED,
                        latencyMs,
                        0,
                        nowMs,
                        detail = outcome.reason,
                    )
                }
                ProviderOutcome.Timeout -> {
                    health.recordFailure(
                        provider.providerId,
                        nowMs = nowMs,
                        baseCooldownOverrideMs = ProviderHealthTracker.DEFAULT_TIMEOUT_COOLDOWN_MS,
                    )
                    health.recordDiagnostic(
                        provider.providerId,
                        ProviderOutcomeKind.TIMEOUT,
                        latencyMs,
                        0,
                        nowMs,
                    )
                }
                is ProviderOutcome.HttpError -> {
                    // Only transient server/rate-limit errors (429 / 5xx) trip the circuit breaker; 4xx do not.
                    if (outcome.isTransientFailure) {
                        health.recordFailure(provider.providerId, nowMs = nowMs)
                    } else {
                        health.recordEmpty(provider.providerId)
                    }
                    health.recordDiagnostic(
                        provider.providerId,
                        ProviderOutcomeKind.HTTP_ERROR,
                        latencyMs,
                        0,
                        nowMs,
                        detail = outcome.message?.takeIf { it.isNotBlank() } ?: "HTTP ${outcome.statusCode}",
                    )
                }
                is ProviderOutcome.NetworkError -> {
                    health.recordFailure(provider.providerId, nowMs = nowMs)
                    health.recordDiagnostic(
                        provider.providerId,
                        ProviderOutcomeKind.NETWORK_ERROR,
                        latencyMs,
                        0,
                        nowMs,
                        detail = outcome.message?.takeIf { it.isNotBlank() },
                    )
                }
            }
        }

        suspend fun execute(
            provider: StreamCandidateProvider,
            permitPool: Semaphore,
        ): ProviderOutcome {
            var outcomeRecorded = false
            return try {
                permitPool.withPermit {
                    val startMs = clock()
                    val result = withTimeoutOrNull(provider.budgetMs.coerceAtLeast(500L)) {
                        provider.fetchOutcome()
                    } ?: ProviderOutcome.Timeout
                    val latencyMs = (clock() - startMs).coerceAtLeast(0L)
                    recordOutcome(provider, result, latencyMs)
                    outcomeRecorded = true
                    result
                }
            } catch (e: CancellationException) {
                if (!outcomeRecorded) health.releaseHalfOpen(provider.providerId)
                throw e
            } catch (e: Exception) {
                val err = ProviderOutcome.NetworkError(e.message)
                recordOutcome(provider, err, 0L)
                outcomeRecorded = true
                err
            }
        }

        suspend fun publish(results: List<ResolvedStreamCandidate>?, advanceBy: Int) {
            val snapshot = mutex.withLock {
                results?.forEach { incoming ->
                    val key = candidateMergeKey(incoming, collected)
                    val existing = collected[key]
                    collected[key] = if (existing == null) {
                        incoming
                    } else {
                        mergeCandidates(existing, incoming)
                    }
                }
                completed += advanceBy
                SourceResolutionUpdate(
                    candidates = collected.values
                        .sortedWith(
                            compareBy<ResolvedStreamCandidate> { SourceHealthProbe.isRecentlyFailed(it) }
                                .thenByDescending { it.hasMultiAudio }
                                .thenByDescending { it.priorityScore },
                        )
                        .take(MAX_RESULTS),
                    completedSources = completed,
                    totalSources = total,
                    isSearching = completed < total,
                )
            }
            send(snapshot)
        }

        val retryJobs = mutableListOf<kotlinx.coroutines.Job>()
        val retryMutex = Mutex()

        val completedOutcomes = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val firstPassJobs = regular.mapIndexed { index, provider ->
            launch {
                try {
                    // Stagger regular provider starts slightly (in sorted priority order) so a burst of
                    // parallel requests does not trigger provider rate limits (e.g. CNCVerse HTTP 429).
                    // The delay sits outside the provider's own timeout budget.
                    if (index > 0 && providerStaggerMs > 0L) delay(index * providerStaggerMs)
                    val pool = if (provider.isPlugin) pluginSemaphore else mainSemaphore
                    val outcome = execute(provider, pool)
                    completedOutcomes.add(provider.providerId)
                    val firstCandidates = (outcome as? ProviderOutcome.Success)?.candidates
                    // Advance progress immediately when the first attempt completes; never wait behind retries.
                    val shouldRetry = (outcome.isTransientFailure && provider.supportsRetry) ||
                        (outcome is ProviderOutcome.Empty && provider.supportsEmptyRetry)
                    publish(firstCandidates, advanceBy = if (shouldRetry) 0 else 1)

                    if (shouldRetry) {
                        val job = launch {
                            val retryOutcome = withTimeoutOrNull(RETRY_LIMIT_MS) {
                                // Dedicated retry pool never competes with queued first attempts.
                                execute(provider, retrySemaphore)
                            } ?: ProviderOutcome.Timeout.also {
                                recordOutcome(provider, it, RETRY_LIMIT_MS)
                            }
                            val retryCandidates = (retryOutcome as? ProviderOutcome.Success)?.candidates
                            publish(retryCandidates, advanceBy = 1)
                        }
                        retryMutex.withLock { retryJobs.add(job) }
                    }
                } finally {
                    if (provider.providerId !in completedOutcomes) {
                        health.releaseHalfOpen(provider.providerId)
                    }
                }
            }
        }
        try {
            firstPassJobs.joinAll()
            val pendingRetries = retryMutex.withLock { retryJobs.toList() }
            pendingRetries.joinAll()
        } finally {
            // Release any half-open reservation that never entered execute() due to cancellation.
            for (provider in regular) {
                if (provider.providerId !in completedOutcomes) {
                    health.releaseHalfOpen(provider.providerId)
                }
            }
        }

        if (lastResort.isNotEmpty()) {
            val hasRegularResults = mutex.withLock { collected.isNotEmpty() }
            if (hasRegularResults) {
                publish(null, lastResort.size)
            } else {
                for (provider in lastResort) {
                    if (!health.tryAcquireExecution(provider.providerId, clock())) {
                        publish(null, 1)
                        continue
                    }
                    var executed = false
                    try {
                        val outcome = execute(provider, mainSemaphore)
                        executed = true
                        publish((outcome as? ProviderOutcome.Success)?.candidates, 1)
                    } finally {
                        if (!executed) health.releaseHalfOpen(provider.providerId)
                    }
                }
            }
        }
    }

    private fun candidateMergeKey(
        incoming: ResolvedStreamCandidate,
        collected: Map<String, ResolvedStreamCandidate>,
    ): String {
        val url = incoming.url.trim()
        val existingExact = collected[url]
        if (existingExact != null && headersCompatible(existingExact, incoming)) return url
        val scope = headerScopeKey(incoming)
        val scopedKey = if (scope.isEmpty()) url else "$url|$scope"
        if (collected.containsKey(scopedKey)) return scopedKey
        // Merge into an existing entry with identical URL if one side lacks Origin/Referer headers
        // (preserves header enrichment without letting conflicting providers overwrite each other).
        val compatibleKey = collected.entries.firstOrNull { (k, existing) ->
            (k == url || k.startsWith("$url|")) && headersCompatible(existing, incoming)
        }?.key
        return compatibleKey ?: scopedKey
    }

    private fun headersCompatible(
        a: ResolvedStreamCandidate,
        b: ResolvedStreamCandidate,
    ): Boolean {
        val refA = normalizedOriginOrHost(effectiveHeader(a.refererUrl, a.extraHeaders, "Referer"))
        val refB = normalizedOriginOrHost(effectiveHeader(b.refererUrl, b.extraHeaders, "Referer"))
        if (refA != null && refB != null && refA != refB) return false
        val origA = normalizedOriginOrHost(effectiveHeader(a.originUrl, a.extraHeaders, "Origin"))
        val origB = normalizedOriginOrHost(effectiveHeader(b.originUrl, b.extraHeaders, "Origin"))
        if (origA != null && origB != null && origA != origB) return false
        return true
    }

    private fun headerScopeKey(candidate: ResolvedStreamCandidate): String {
        val ref = normalizedOriginOrHost(effectiveHeader(candidate.refererUrl, candidate.extraHeaders, "Referer")).orEmpty()
        val orig = normalizedOriginOrHost(effectiveHeader(candidate.originUrl, candidate.extraHeaders, "Origin")).orEmpty()
        return if (ref.isEmpty() && orig.isEmpty()) "" else "ref=$ref|orig=$orig"
    }

    private fun effectiveHeader(
        explicit: String?,
        extraHeaders: Map<String, String>,
        name: String,
    ): String? = explicit?.trim()?.takeIf { it.isNotEmpty() }
        ?: extraHeaders.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }
            ?.value?.trim()?.takeIf { it.isNotEmpty() }

    private fun normalizedOriginOrHost(raw: String?): String? {
        val cleaned = raw?.trim()?.trimEnd('/')?.lowercase().orEmpty()
        if (cleaned.isEmpty()) return null
        return runCatching {
            val uri = java.net.URI(cleaned)
            val host = uri.host?.lowercase()
            if (!host.isNullOrBlank()) host else cleaned
        }.getOrDefault(cleaned)
    }

    private fun mergeCandidates(
        existing: ResolvedStreamCandidate,
        incoming: ResolvedStreamCandidate,
    ): ResolvedStreamCandidate {
        val primary = if (incoming.priorityScore > existing.priorityScore) incoming else existing
        val secondary = if (primary === incoming) existing else incoming
        val mergedSubs = (primary.subtitleTracks + secondary.subtitleTracks)
            .distinctBy { it.url }
        val mergedHeaders = LinkedHashMap<String, String>(secondary.extraHeaders.size + primary.extraHeaders.size).apply {
            putAll(secondary.extraHeaders)
            putAll(primary.extraHeaders)
        }
        val mergedSourceNames = (
            listOf(primary.sourceName) + primary.mergedSourceNames +
                listOf(secondary.sourceName) + secondary.mergedSourceNames
            )
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .filterNot { it == primary.sourceName.trim() }
        return primary.copy(
            mergedSourceNames = mergedSourceNames,
            refererUrl = primary.refererUrl ?: secondary.refererUrl,
            originUrl = primary.originUrl ?: secondary.originUrl,
            cookieHeader = primary.cookieHeader ?: secondary.cookieHeader,
            userAgent = primary.userAgent ?: secondary.userAgent,
            mimeType = primary.mimeType ?: secondary.mimeType,
            language = primary.language ?: secondary.language,
            size = primary.size ?: secondary.size,
            subtitleTracks = mergedSubs,
            subtitleCount = maxOf(primary.subtitleCount, secondary.subtitleCount),
            extraHeaders = mergedHeaders,
            hasMultiAudio = primary.hasMultiAudio || secondary.hasMultiAudio,
        )
    }

    companion object {
        const val DEFAULT_MAX_CONCURRENCY = 4
        const val DEFAULT_MAX_PLUGIN_CONCURRENCY = 2
        const val MAX_RETRIES_AT_ONCE = 2
        const val RETRY_LIMIT_MS = 10_000L
        const val DEFAULT_PROVIDER_STAGGER_MS = 30L
        private const val MAX_RESULTS = 50
    }
}
