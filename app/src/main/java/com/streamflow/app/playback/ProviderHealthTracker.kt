package com.streamflow.app.playback

import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/** Typed provider outcome used by [SourceResolver] and [ProviderHealthTracker]. */
enum class ProviderOutcomeKind {
    SUCCESS,
    EMPTY,
    SKIPPED,
    TIMEOUT,
    HTTP_ERROR,
    NETWORK_ERROR,
}

data class ProviderDiagnosticEntry(
    val outcome: ProviderOutcomeKind,
    val latencyMs: Long,
    val candidateCount: Int,
    val timestampMs: Long,
)

/**
 * Bounded, secret-free in-memory diagnostics snapshot for a single provider.
 * Intentionally excludes stream URLs, cookies, auth headers, and API keys.
 */
data class ProviderDiagnostics(
    val providerId: String,
    val lastOutcome: ProviderOutcomeKind?,
    val lastLatencyMs: Long,
    val lastCandidateCount: Int,
    val successCount: Int,
    val emptyCount: Int,
    val timeoutCount: Int,
    val errorCount: Int,
    val consecutiveFailures: Int,
    val isCircuitOpen: Boolean,
    val recentOutcomes: List<ProviderDiagnosticEntry>,
    val lastDetail: String? = null,
)

/**
 * Lightweight per-provider circuit breaker with explicit half-open trial handling,
 * exponential backoff, and bounded in-memory outcome diagnostics.
 *
 * - [recordSuccess] resets the failure streak and closes the circuit immediately.
 * - [recordEmpty] is neutral (neither resets nor increments the failure streak).
 * - [recordFailure] increments failures; failing a half-open trial reopens immediately with backoff.
 */
class ProviderHealthTracker(
    private val failureThreshold: Int = DEFAULT_FAILURE_THRESHOLD,
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    private val maxCooldownMs: Long = DEFAULT_MAX_COOLDOWN_MS,
    private val jitterFraction: Double = 0.0,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val randomDouble: () -> Double = { Math.random() },
) {
    private data class State(
        val consecutiveFailures: Int = 0,
        val openUntilMs: Long = 0L,
        val tripCount: Int = 0,
        val halfOpenInFlight: Boolean = false,
    )

    private class DiagBucket {
        var lastOutcome: ProviderOutcomeKind? = null
        var lastLatencyMs: Long = 0L
        var lastCandidateCount: Int = 0
        var successCount: Int = 0
        var emptyCount: Int = 0
        var timeoutCount: Int = 0
        var errorCount: Int = 0
        var lastDetail: String? = null
        val recent: ArrayDeque<ProviderDiagnosticEntry> = ArrayDeque(MAX_RECENT_OUTCOMES)
    }

    private val states = ConcurrentHashMap<String, State>()
    private val diagnostics = ConcurrentHashMap<String, DiagBucket>()

    fun isOpen(providerId: String, nowMs: Long = clock()): Boolean {
        val state = states[providerId] ?: return false
        if (state.openUntilMs <= 0L) return false
        if (nowMs >= state.openUntilMs) {
            // Cooldown elapsed: allow a single half-open trial without erasing failure state.
            return state.halfOpenInFlight
        }
        return true
    }

    /**
     * Checks whether [providerId] may execute right now and atomically reserves the half-open
     * trial slot if its cooldown has elapsed, preventing concurrent trial requests.
     */
    fun tryAcquireExecution(providerId: String, nowMs: Long = clock()): Boolean {
        var allowed = true
        states.compute(providerId) { _, existing ->
            when {
                existing == null -> {
                    allowed = true
                    null
                }
                existing.openUntilMs <= 0L -> {
                    allowed = true
                    existing
                }
                nowMs < existing.openUntilMs -> {
                    allowed = false
                    existing
                }
                existing.halfOpenInFlight -> {
                    allowed = false
                    existing
                }
                else -> {
                    allowed = true
                    existing.copy(halfOpenInFlight = true)
                }
            }
        }
        return allowed
    }

    fun recordSuccess(providerId: String) {
        states.remove(providerId)
    }

    /** Empty/no-match results are neutral: neither reset failure streak nor trip the breaker. */
    fun recordEmpty(providerId: String) {
        states.computeIfPresent(providerId) { _, existing ->
            if (existing.halfOpenInFlight) {
                existing.copy(halfOpenInFlight = false)
            } else {
                existing
            }
        }
    }

    fun recordFailure(
        providerId: String,
        nowMs: Long = clock(),
        baseCooldownOverrideMs: Long? = null,
    ) {
        states.compute(providerId) { _, existing ->
            val prev = existing ?: State()
            val failures = prev.consecutiveFailures + 1
            val wasHalfOpen = prev.halfOpenInFlight
            val shouldOpen = wasHalfOpen || failures >= failureThreshold.coerceAtLeast(1)
            val nextTripCount = if (shouldOpen) prev.tripCount + 1 else prev.tripCount
            val openUntil = if (shouldOpen) {
                val base = (baseCooldownOverrideMs ?: cooldownMs).coerceAtLeast(1L)
                val shift = min((nextTripCount - 1).coerceAtLeast(0), MAX_BACKOFF_EXPONENT)
                val rawDelay = min(base * (1L shl shift), maxCooldownMs.coerceAtLeast(base))
                val jitter = if (jitterFraction > 0.0) {
                    val delta = (randomDouble() * 2.0 - 1.0) * jitterFraction
                    (rawDelay * (1.0 + delta)).toLong().coerceAtLeast(1L)
                } else {
                    rawDelay
                }
                nowMs + jitter
            } else {
                0L
            }
            State(
                consecutiveFailures = failures,
                openUntilMs = openUntil,
                tripCount = nextTripCount,
                halfOpenInFlight = false,
            )
        }
    }

    /** Releases a half-open reservation if execution was cancelled before recording an outcome. */
    fun releaseHalfOpen(providerId: String) {
        states.computeIfPresent(providerId) { _, existing ->
            if (existing.halfOpenInFlight) existing.copy(halfOpenInFlight = false) else existing
        }
    }

    fun recordDiagnostic(
        providerId: String,
        outcome: ProviderOutcomeKind,
        latencyMs: Long,
        candidateCount: Int,
        nowMs: Long = clock(),
        detail: String? = null,
    ) {
        val bucket = diagnostics.computeIfAbsent(providerId) { DiagBucket() }
        synchronized(bucket) {
            bucket.lastOutcome = outcome
            bucket.lastLatencyMs = latencyMs.coerceAtLeast(0L)
            bucket.lastCandidateCount = candidateCount.coerceAtLeast(0)
            bucket.lastDetail = detail?.trim()?.takeIf { it.isNotEmpty() }
            when (outcome) {
                ProviderOutcomeKind.SUCCESS -> bucket.successCount++
                ProviderOutcomeKind.EMPTY, ProviderOutcomeKind.SKIPPED -> bucket.emptyCount++
                ProviderOutcomeKind.TIMEOUT -> bucket.timeoutCount++
                ProviderOutcomeKind.HTTP_ERROR, ProviderOutcomeKind.NETWORK_ERROR -> bucket.errorCount++
            }
            if (bucket.recent.size >= MAX_RECENT_OUTCOMES) bucket.recent.removeFirst()
            bucket.recent.addLast(
                ProviderDiagnosticEntry(
                    outcome = outcome,
                    latencyMs = latencyMs.coerceAtLeast(0L),
                    candidateCount = candidateCount.coerceAtLeast(0),
                    timestampMs = nowMs,
                ),
            )
        }
    }

    fun diagnosticsSnapshot(providerId: String, nowMs: Long = clock()): ProviderDiagnostics? {
        val bucket = diagnostics[providerId] ?: return null
        return synchronized(bucket) {
            ProviderDiagnostics(
                providerId = providerId,
                lastOutcome = bucket.lastOutcome,
                lastLatencyMs = bucket.lastLatencyMs,
                lastCandidateCount = bucket.lastCandidateCount,
                successCount = bucket.successCount,
                emptyCount = bucket.emptyCount,
                timeoutCount = bucket.timeoutCount,
                errorCount = bucket.errorCount,
                consecutiveFailures = consecutiveFailures(providerId),
                isCircuitOpen = isOpen(providerId, nowMs),
                recentOutcomes = bucket.recent.toList(),
                lastDetail = bucket.lastDetail,
            )
        }
    }

    fun allDiagnostics(nowMs: Long = clock()): List<ProviderDiagnostics> =
        diagnostics.keys.sorted().mapNotNull { diagnosticsSnapshot(it, nowMs) }

    fun consecutiveFailures(providerId: String): Int = states[providerId]?.consecutiveFailures ?: 0

    fun reset() {
        states.clear()
        diagnostics.clear()
    }

    /** Clears health diagnostics while preserving playback circuit-breaker state. */
    fun clearDiagnostics() {
        diagnostics.clear()
    }

    companion object {
        const val DEFAULT_FAILURE_THRESHOLD = 3
        const val DEFAULT_COOLDOWN_MS = 2 * 60_000L
        const val DEFAULT_TIMEOUT_COOLDOWN_MS = 3 * 60_000L
        const val DEFAULT_MAX_COOLDOWN_MS = 15 * 60_000L
        private const val MAX_BACKOFF_EXPONENT = 4
        private const val MAX_RECENT_OUTCOMES = 10
        val shared: ProviderHealthTracker = ProviderHealthTracker(jitterFraction = 0.15)
    }
}
