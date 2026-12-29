package com.streamflow.app.playback

import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight per-provider circuit breaker used by [SourceResolver].
 *
 * Providers that throw, time out, or otherwise fail [failureThreshold] consecutive times are
 * skipped for [cooldownMs] so every playback attempt doesn't re-wait on a dead scraper/addon.
 * A single successful response closes the circuit immediately.
 */
class ProviderHealthTracker(
    private val failureThreshold: Int = DEFAULT_FAILURE_THRESHOLD,
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private data class State(
        val consecutiveFailures: Int = 0,
        val openUntilMs: Long = 0L,
    )

    private val states = ConcurrentHashMap<String, State>()

    fun isOpen(providerId: String, nowMs: Long = clock()): Boolean {
        val state = states[providerId] ?: return false
        if (state.openUntilMs <= 0L) return false
        if (nowMs >= state.openUntilMs) {
            // Cooldown elapsed: allow a half-open trial request.
            states.remove(providerId)
            return false
        }
        return true
    }

    fun recordSuccess(providerId: String) {
        states.remove(providerId)
    }

    fun recordFailure(providerId: String, nowMs: Long = clock()) {
        states.compute(providerId) { _, existing ->
            val failures = (existing?.consecutiveFailures ?: 0) + 1
            val openUntil = if (failures >= failureThreshold.coerceAtLeast(1)) {
                nowMs + cooldownMs
            } else {
                0L
            }
            State(consecutiveFailures = failures, openUntilMs = openUntil)
        }
    }

    fun consecutiveFailures(providerId: String): Int = states[providerId]?.consecutiveFailures ?: 0

    fun reset() {
        states.clear()
    }

    companion object {
        const val DEFAULT_FAILURE_THRESHOLD = 3
        const val DEFAULT_COOLDOWN_MS = 2 * 60_000L
        val shared: ProviderHealthTracker = ProviderHealthTracker()
    }
}
