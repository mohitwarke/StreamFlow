package com.streamflow.app.playback

import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderHealthTrackerTest {

    @Test
    fun opensCircuitAfterThresholdAllowsSingleHalfOpenTrialAndBacksOffOnFailure() {
        var now = 1_000L
        val tracker = ProviderHealthTracker(failureThreshold = 3, cooldownMs = 60_000L, clock = { now })

        tracker.recordFailure("scraper-a")
        tracker.recordFailure("scraper-a")
        assertFalse(tracker.isOpen("scraper-a"))
        assertEquals(2, tracker.consecutiveFailures("scraper-a"))

        // Empty is neutral: does not reset or increment streak.
        tracker.recordEmpty("scraper-a")
        assertEquals(2, tracker.consecutiveFailures("scraper-a"))
        assertFalse(tracker.isOpen("scraper-a"))

        tracker.recordFailure("scraper-a")
        assertTrue(tracker.isOpen("scraper-a"))
        assertFalse(tracker.tryAcquireExecution("scraper-a"))

        // Cooldown elapsed: exactly one half-open trial is admitted.
        now += 60_000L
        assertFalse(tracker.isOpen("scraper-a"))
        assertEquals(3, tracker.consecutiveFailures("scraper-a"))
        assertTrue(tracker.tryAcquireExecution("scraper-a"))
        assertFalse(tracker.tryAcquireExecution("scraper-a"))

        // Failed trial reopens immediately with exponential backoff (2x = 120s).
        tracker.recordFailure("scraper-a")
        assertTrue(tracker.isOpen("scraper-a"))
        now += 60_000L
        assertTrue(tracker.isOpen("scraper-a"))
        now += 60_000L
        assertTrue(tracker.tryAcquireExecution("scraper-a"))

        // Success closes and resets streak.
        tracker.recordSuccess("scraper-a")
        assertEquals(0, tracker.consecutiveFailures("scraper-a"))
        assertFalse(tracker.isOpen("scraper-a"))
    }

    @Test
    fun successResetsFailureStreak() {
        val tracker = ProviderHealthTracker(failureThreshold = 2, cooldownMs = 10_000L)
        tracker.recordFailure("p")
        tracker.recordSuccess("p")
        tracker.recordFailure("p")
        assertFalse(tracker.isOpen("p"))
    }

    @Test
    fun emptyDuringHalfOpenTrialReleasesSlotWithoutResettingFailureStreak() {
        var now = 1_000L
        val tracker = ProviderHealthTracker(failureThreshold = 1, cooldownMs = 60_000L, clock = { now })
        tracker.recordFailure("p")
        assertTrue(tracker.isOpen("p"))
        now += 60_000L
        assertTrue(tracker.tryAcquireExecution("p"))
        assertTrue(tracker.isOpen("p"))

        tracker.recordEmpty("p")
        assertFalse(tracker.isOpen("p"))
        assertEquals(1, tracker.consecutiveFailures("p"))
    }

    @Test
    fun resolverSkipsOpenProvidersButKeepsCountingCompleted() = runTest {
        val tracker = ProviderHealthTracker(failureThreshold = 1, cooldownMs = 60_000L)
        tracker.recordFailure("dead")
        var deadCalls = 0
        val dead = object : StreamCandidateProvider {
            override val providerId = "dead"
            override val displayName = "Dead"
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> {
                deadCalls++
                return emptyList()
            }
        }
        val healthy = object : StreamCandidateProvider {
            override val providerId = "healthy"
            override val displayName = "Healthy"
            override suspend fun fetchCandidates() = listOf(
                ResolvedStreamCandidate(
                    id = "s",
                    sourceId = "healthy",
                    sourceName = "Healthy",
                    title = "Stream",
                    url = "https://cdn.example.com/stream.m3u8",
                    formatLabel = "HLS",
                    priorityScore = 50,
                ),
            )
        }

        val updates = SourceResolver(maxConcurrency = 2, health = tracker)
            .resolve(listOf(dead, healthy))
            .toList()

        assertEquals(0, deadCalls)
        val finalUpdate = updates.last()
        assertFalse(finalUpdate.isSearching)
        assertEquals(2, finalUpdate.completedSources)
        assertEquals(1, finalUpdate.candidates.size)
    }

    @Test
    fun resolverSnapshotExposesSkipReasonAndLatestLookupHealth() = runTest {
        val tracker = ProviderHealthTracker()
        val skipped = object : StreamCandidateProvider {
            override val providerId = "anime-only"
            override val displayName = "Anime Only"
            override suspend fun fetchOutcome(): ProviderOutcome = ProviderOutcome.Skipped("not-anime")
        }

        SourceResolver(maxConcurrency = 1, health = tracker)
            .resolve(listOf(skipped))
            .toList()

        val diagnostics = tracker.diagnosticsSnapshot("anime-only")
        assertNotNull(diagnostics)
        assertEquals(ProviderOutcomeKind.SKIPPED, diagnostics?.lastOutcome)
        assertEquals("not-anime", diagnostics?.lastDetail)
        assertEquals(1, diagnostics?.emptyCount)
        assertNull(tracker.diagnosticsSnapshot("missing"))
    }

    @Test
    fun diagnosticDetailIsClearedBySuccessAndResetClearsHistory() {
        val tracker = ProviderHealthTracker(clock = { 1_000L })
        tracker.recordDiagnostic(
            providerId = "p",
            outcome = ProviderOutcomeKind.HTTP_ERROR,
            latencyMs = 120L,
            candidateCount = 0,
            detail = "HTTP 503",
        )
        assertEquals("HTTP 503", tracker.diagnosticsSnapshot("p")?.lastDetail)
        tracker.recordDiagnostic(
            providerId = "p",
            outcome = ProviderOutcomeKind.SUCCESS,
            latencyMs = 80L,
            candidateCount = 2,
            detail = "   ",
        )
        val afterSuccess = tracker.diagnosticsSnapshot("p")
        assertEquals(ProviderOutcomeKind.SUCCESS, afterSuccess?.lastOutcome)
        assertEquals(2, afterSuccess?.lastCandidateCount)
        assertNull(afterSuccess?.lastDetail)
        tracker.reset()
        assertNull(tracker.diagnosticsSnapshot("p"))
    }

    @Test
    fun clearDiagnosticsPreservesCircuitBreakerState() {
        val tracker = ProviderHealthTracker(
            failureThreshold = 2,
            cooldownMs = 60_000L,
            clock = { 1_000L },
        )
        tracker.recordFailure("p", nowMs = 1_000L)
        tracker.recordFailure("p", nowMs = 1_000L)
        tracker.recordDiagnostic(
            providerId = "p",
            outcome = ProviderOutcomeKind.TIMEOUT,
            latencyMs = 120L,
            candidateCount = 0,
            detail = "upstream timed out",
        )
        assertTrue(tracker.isOpen("p"))
        assertNotNull(tracker.diagnosticsSnapshot("p"))

        tracker.clearDiagnostics()

        assertNull(tracker.diagnosticsSnapshot("p"))
        assertEquals(2, tracker.consecutiveFailures("p"))
        assertTrue(tracker.isOpen("p"))
    }

    @Test
    fun resolverOpensCircuitAfterRepeatedFailures() = runTest {
        val tracker = ProviderHealthTracker(failureThreshold = 2, cooldownMs = 60_000L)
        val failing = object : StreamCandidateProvider {
            override val providerId = "flaky"
            override val displayName = "Flaky"
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> {
                error("boom")
            }
        }
        val resolver = SourceResolver(maxConcurrency = 1, health = tracker)
        resolver.resolve(listOf(failing)).toList()
        resolver.resolve(listOf(failing)).toList()
        assertTrue(tracker.isOpen("flaky"))
    }
}
