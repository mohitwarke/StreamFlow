package com.streamflow.app.playback

import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

interface StreamCandidateProvider {
    val providerId: String
    val displayName: String
    val budgetMs: Long get() = 8_000L

    /** Priority-tier providers resolve before lower-tier results are exposed. */
    val isPriority: Boolean get() = false

    /** Last-resort providers run only when no regular source produced a candidate. */
    val isLastResort: Boolean get() = false

    /** Allows one bounded second attempt after all regular first attempts finish. */
    val supportsRetry: Boolean get() = false

    suspend fun fetchCandidates(): List<ResolvedStreamCandidate>
}

data class SourceResolutionUpdate(
    val candidates: List<ResolvedStreamCandidate> = emptyList(),
    val completedSources: Int = 0,
    val totalSources: Int = 0,
    val isSearching: Boolean = false,
)

/**
 * Parallel, bounded stream resolver adapted for 2 GB RAM Android TVs:
 * - Runs up to [maxConcurrency] regular sources simultaneously.
 * - Enforces per-source timeout budgets so slow/offline sources never stall playback.
 * - Priority-tier results (CNCVerse / HdHub) are held ahead of lower tiers for up to [PRIORITY_WAIT_MS].
 * - Empty retry-capable sources get one second attempt (max [SECOND_ASKS_AT_ONCE]) after the first round.
 * - Last-resort sources (Torrentio) run only when every regular source produced nothing.
 * - Emits deduplicated, priority-ranked results incrementally as each source completes.
 */
class SourceResolver(
    private val maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
    private val health: ProviderHealthTracker = ProviderHealthTracker(),
) {
    fun resolve(providers: List<StreamCandidateProvider>): Flow<SourceResolutionUpdate> = channelFlow {
        if (providers.isEmpty()) {
            send(SourceResolutionUpdate(isSearching = false))
            return@channelFlow
        }

        val now = System.currentTimeMillis()
        val (healthyProviders, openProviders) = providers.partition { !health.isOpen(it.providerId, now) }
        val skippedCount = openProviders.size
        val total = providers.size
        val regular = healthyProviders.filterNot { it.isLastResort }
        val lastResort = healthyProviders.filter { it.isLastResort }
        val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
        val retrySemaphore = Semaphore(SECOND_ASKS_AT_ONCE)
        val mutex = Mutex()
        val collected = linkedMapOf<String, ResolvedStreamCandidate>()

        val priorityCount = regular.count { it.isPriority }
        val priorityPending = AtomicInteger(priorityCount)
        val priorityDone = CompletableDeferred<Unit>().also {
            if (priorityCount == 0) it.complete(Unit)
        }
        val firstRoundLeft = AtomicInteger(regular.size)
        val firstRoundDone = CompletableDeferred<Unit>().also {
            if (regular.isEmpty()) it.complete(Unit)
        }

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
        var completed = skippedCount

        suspend fun execute(provider: StreamCandidateProvider): List<ResolvedStreamCandidate> = try {
            semaphore.withPermit {
                val result = withTimeoutOrNull(provider.budgetMs.coerceAtLeast(500L)) {
                    provider.fetchCandidates()
                }
                if (result == null) {
                    // Timed out: mark failure so repeated hangs open the provider circuit breaker.
                    health.recordFailure(provider.providerId)
                    emptyList()
                } else {
                    health.recordSuccess(provider.providerId)
                    result
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            health.recordFailure(provider.providerId)
            emptyList()
        }

        suspend fun publish(results: List<ResolvedStreamCandidate>?, advanceBy: Int) {
            val snapshot = mutex.withLock {
                results?.forEach { item ->
                    val existing = collected[item.url]
                    if (existing == null || item.priorityScore > existing.priorityScore) {
                        collected[item.url] = item
                    }
                }
                completed += advanceBy
                SourceResolutionUpdate(
                    candidates = collected.values
                        .sortedWith(
                            compareBy<ResolvedStreamCandidate> { SourceHealthProbe.isRecentlyFailed(it.url) }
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

        val jobs = regular.map { provider ->
            launch {
                var results = execute(provider)
                if (provider.isPriority && priorityPending.decrementAndGet() <= 0) {
                    priorityDone.complete(Unit)
                }
                if (firstRoundLeft.decrementAndGet() <= 0) {
                    firstRoundDone.complete(Unit)
                }
                if (results.isEmpty() && provider.supportsRetry && firstRoundLeft.get() <= 0) {
                    results = withTimeoutOrNull(SECOND_ASK_LIMIT_MS) {
                        retrySemaphore.withPermit { execute(provider) }
                    }.orEmpty()
                } else if (results.isEmpty() && provider.supportsRetry) {
                    withTimeoutOrNull(FIRST_ROUND_WAIT_MS) { firstRoundDone.await() }
                    results = withTimeoutOrNull(SECOND_ASK_LIMIT_MS) {
                        retrySemaphore.withPermit { execute(provider) }
                    }.orEmpty()
                }
                if (results.isNotEmpty() && !provider.isPriority) {
                    withTimeoutOrNull(PRIORITY_WAIT_MS) { priorityDone.await() }
                }
                publish(results, 1)
            }
        }
        jobs.joinAll()

        if (lastResort.isNotEmpty()) {
            val hasRegularResults = mutex.withLock { collected.isNotEmpty() }
            if (hasRegularResults) {
                publish(null, lastResort.size)
            } else {
                for (provider in lastResort) {
                    publish(execute(provider), 1)
                }
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_CONCURRENCY = 4
        const val SECOND_ASKS_AT_ONCE = 4
        const val PRIORITY_WAIT_MS = 7_000L
        const val FIRST_ROUND_WAIT_MS = 10_000L
        const val SECOND_ASK_LIMIT_MS = 12_000L
        private const val MAX_RESULTS = 40
    }
}
