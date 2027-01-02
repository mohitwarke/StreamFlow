package com.streamflow.app.playback

import com.streamflow.app.browser.DetectedSubtitleTrack
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceResolverTest {

    @Test
    fun emitsIncrementallyRanksByPriorityAndIsolatesFailures() = runTest {
        val fastProvider = object : StreamCandidateProvider {
            override val providerId = "fast"
            override val displayName = "Fast"
            override val budgetMs = 2_000L
            override suspend fun fetchCandidates() = listOf(
                ResolvedStreamCandidate(
                    id = "s1",
                    sourceId = "fast",
                    sourceName = "Fast",
                    title = "720p Stream",
                    url = "https://cdn.example.com/720.m3u8",
                    qualityLabel = "720P",
                    formatLabel = "HLS",
                    priorityScore = 45,
                ),
            )
        }

        val higherQualityProvider = object : StreamCandidateProvider {
            override val providerId = "hq"
            override val displayName = "HQ"
            override val budgetMs = 2_000L
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> {
                delay(50L)
                return listOf(
                    ResolvedStreamCandidate(
                        id = "s2",
                        sourceId = "hq",
                        sourceName = "HQ",
                        title = "4K Stream",
                        url = "https://cdn.example.com/4k.m3u8",
                        qualityLabel = "4K",
                        formatLabel = "HLS",
                        priorityScore = 65,
                    ),
                )
            }
        }

        val failingProvider = object : StreamCandidateProvider {
            override val providerId = "bad"
            override val displayName = "Bad"
            override val budgetMs = 1_000L
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> {
                throw RuntimeException("boom")
            }
        }

        val resolver = SourceResolver(maxConcurrency = 3)
        val updates = resolver.resolve(listOf(fastProvider, higherQualityProvider, failingProvider)).toList()

        assertTrue(updates.first().isSearching)
        val finalUpdate = updates.last()
        assertFalse(finalUpdate.isSearching)
        assertEquals(3, finalUpdate.completedSources)
        assertEquals(2, finalUpdate.candidates.size)
        assertEquals("4K", finalUpdate.candidates.first().qualityLabel)
        assertEquals("720P", finalUpdate.candidates.last().qualityLabel)
    }

    @Test
    fun retriesTransientFailureOnceDoesNotRetryTimeoutOrPlainEmptyAndRunsLastResortOnlyWhenEmpty() = runTest {
        val retryCalls = AtomicInteger(0)
        val timeoutCalls = AtomicInteger(0)
        val emptyCalls = AtomicInteger(0)
        val lastResortCalls = AtomicInteger(0)

        val transientRetryable = object : StreamCandidateProvider {
            override val providerId = "retry"
            override val displayName = "Retry"
            override val budgetMs = 2_000L
            override val supportsRetry = true
            override suspend fun fetchOutcome(): ProviderOutcome {
                return if (retryCalls.getAndIncrement() == 0) {
                    ProviderOutcome.NetworkError("reset")
                } else {
                    ProviderOutcome.Success(listOf(candidate("retry", "https://cdn.example.com/retry.m3u8", 50)))
                }
            }
        }
        val timingOut = object : StreamCandidateProvider {
            override val providerId = "timeout"
            override val displayName = "Timeout"
            override val budgetMs = 500L
            override val supportsRetry = true
            override suspend fun fetchOutcome(): ProviderOutcome {
                timeoutCalls.incrementAndGet()
                delay(1_500L)
                return ProviderOutcome.Empty
            }
        }
        val plainEmpty = object : StreamCandidateProvider {
            override val providerId = "empty"
            override val displayName = "Empty"
            override val budgetMs = 2_000L
            override val supportsRetry = true
            override suspend fun fetchOutcome(): ProviderOutcome {
                emptyCalls.incrementAndGet()
                return ProviderOutcome.Empty
            }
        }
        val lastResort = object : StreamCandidateProvider {
            override val providerId = "last"
            override val displayName = "Last"
            override val budgetMs = 2_000L
            override val isLastResort = true
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> {
                lastResortCalls.incrementAndGet()
                return listOf(candidate("last", "https://cdn.example.com/last.m3u8", 90))
            }
        }

        val withRegular = SourceResolver(maxConcurrency = 3)
            .resolve(listOf(transientRetryable, timingOut, plainEmpty, lastResort)).toList()
        assertEquals(2, retryCalls.get())
        assertEquals(1, timeoutCalls.get())
        assertEquals(1, emptyCalls.get())
        assertEquals(0, lastResortCalls.get())
        assertEquals("https://cdn.example.com/retry.m3u8", withRegular.last().candidates.first().url)
        assertEquals(4, withRegular.last().completedSources)
        assertFalse(withRegular.last().isSearching)

        val emptyOnly = object : StreamCandidateProvider {
            override val providerId = "empty-only"
            override val displayName = "EmptyOnly"
            override val budgetMs = 2_000L
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> = emptyList()
        }
        val fallbackUpdates = SourceResolver(maxConcurrency = 2)
            .resolve(listOf(emptyOnly, lastResort)).toList()
        assertEquals(1, lastResortCalls.get())
        assertEquals("https://cdn.example.com/last.m3u8", fallbackUpdates.last().candidates.first().url)
        assertEquals(2, fallbackUpdates.last().completedSources)
        assertFalse(fallbackUpdates.last().isSearching)
    }

    @Test
    fun publishesLowerTierImmediatelyAndRanksPriorityFirst() = runTest {
        val priority = object : StreamCandidateProvider {
            override val providerId = "priority"
            override val displayName = "Priority"
            override val budgetMs = 2_000L
            override val isPriority = true
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> {
                delay(100L)
                return listOf(candidate("priority", "https://cdn.example.com/priority.m3u8", 50))
            }
        }
        val lower = object : StreamCandidateProvider {
            override val providerId = "lower"
            override val displayName = "Lower"
            override val budgetMs = 2_000L
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> =
                listOf(candidate("lower", "https://cdn.example.com/lower.m3u8", 40))
        }

        val updates = SourceResolver(maxConcurrency = 2).resolve(listOf(lower, priority)).toList()
        val firstWithCandidate = updates.first { it.candidates.isNotEmpty() }
        assertEquals("https://cdn.example.com/lower.m3u8", firstWithCandidate.candidates.first().url)
        assertEquals(1, firstWithCandidate.completedSources)
        assertEquals(
            listOf("https://cdn.example.com/priority.m3u8", "https://cdn.example.com/lower.m3u8"),
            updates.last().candidates.map { it.url },
        )
    }

    @Test
    fun mergesDuplicateUrlsPreservingHeadersAndSubtitles() = runTest {
        val url = "https://cdn.example.com/shared.m3u8"
        val p1 = object : StreamCandidateProvider {
            override val providerId = "p1"
            override val displayName = "P1"
            override suspend fun fetchCandidates() = listOf(
                ResolvedStreamCandidate(
                    id = "c1",
                    sourceId = "p1",
                    sourceName = "P1",
                    title = "High Score",
                    url = url,
                    formatLabel = "HLS",
                    priorityScore = 80,
                    extraHeaders = mapOf("X-A" to "1"),
                ),
            )
        }
        val p2 = object : StreamCandidateProvider {
            override val providerId = "p2"
            override val displayName = "P2"
            override suspend fun fetchCandidates() = listOf(
                ResolvedStreamCandidate(
                    id = "c2",
                    sourceId = "p2",
                    sourceName = "P2",
                    title = "With Subs",
                    url = url,
                    formatLabel = "HLS",
                    priorityScore = 40,
                    refererUrl = "https://ref.example.com/",
                    cookieHeader = "sid=abc",
                    subtitleTracks = listOf(DetectedSubtitleTrack(url = "https://sub.example.com/en.vtt", label = "English", language = "en", mimeType = "text/vtt")),
                    extraHeaders = mapOf("X-B" to "2"),
                ),
            )
        }

        val updates = SourceResolver(maxConcurrency = 2).resolve(listOf(p1, p2)).toList()
        val merged = updates.last().candidates.single()
        assertEquals(80, merged.priorityScore)
        assertEquals("P1", merged.sourceName)
        assertEquals(listOf("P2"), merged.mergedSourceNames)
        assertEquals("P1 + P2", merged.displaySourceName)
        assertEquals("https://ref.example.com/", merged.refererUrl)
        assertEquals("sid=abc", merged.cookieHeader)
        assertEquals(1, merged.subtitleTracks.size)
        assertEquals(mapOf("X-B" to "2", "X-A" to "1"), merged.extraHeaders)
    }

    @Test
    fun keepsDuplicateUrlSeparateWhenRefererOrOriginConflicts() = runTest {
        val url = "https://cdn.example.com/shared.m3u8"
        val vidRock = object : StreamCandidateProvider {
            override val providerId = "vidrock"
            override val displayName = "VidRock"
            override suspend fun fetchCandidates() = listOf(
                ResolvedStreamCandidate(
                    id = "vr1",
                    sourceId = "vidrock",
                    sourceName = "VidRock",
                    title = "VidRock HLS",
                    url = url,
                    formatLabel = "HLS",
                    priorityScore = 80,
                    refererUrl = "https://vidrock.net/",
                    originUrl = "https://vidrock.net",
                ),
            )
        }
        val moveNerds = object : StreamCandidateProvider {
            override val providerId = "movenerds"
            override val displayName = "MoveNerds"
            override suspend fun fetchCandidates() = listOf(
                ResolvedStreamCandidate(
                    id = "mn1",
                    sourceId = "movenerds",
                    sourceName = "MoveNerds",
                    title = "MoveNerds HLS",
                    url = url,
                    formatLabel = "HLS",
                    priorityScore = 70,
                    refererUrl = "https://movenerds.space/",
                    originUrl = "https://movenerds.space",
                ),
            )
        }

        val updates = SourceResolver(maxConcurrency = 2).resolve(listOf(vidRock, moveNerds)).toList()
        val candidates = updates.last().candidates
        assertEquals(2, candidates.size)
        assertEquals("https://vidrock.net/", candidates.first { it.sourceId == "vidrock" }.refererUrl)
        assertEquals("https://movenerds.space/", candidates.first { it.sourceId == "movenerds" }.refererUrl)
    }

    @Test
    fun skippedLastResortDoesNotLeakHalfOpenReservation() = runTest {
        var now = 1_000L
        val tracker = ProviderHealthTracker(failureThreshold = 1, cooldownMs = 60_000L, clock = { now })
        tracker.recordFailure("last")
        now += 60_000L
        assertFalse(tracker.isOpen("last"))

        val regular = object : StreamCandidateProvider {
            override val providerId = "reg"
            override val displayName = "Reg"
            override suspend fun fetchCandidates() = listOf(candidate("reg", "https://cdn.example.com/reg.m3u8", 50))
        }
        var lastCalls = 0
        val lastResort = object : StreamCandidateProvider {
            override val providerId = "last"
            override val displayName = "Last"
            override val isLastResort = true
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> {
                lastCalls++
                return listOf(candidate("last", "https://cdn.example.com/last.m3u8", 40))
            }
        }

        SourceResolver(maxConcurrency = 2, health = tracker, clock = { now })
            .resolve(listOf(regular, lastResort)).toList()
        assertEquals(0, lastCalls)
        // Must still allow a half-open trial on the next run when regular sources come back empty.
        assertFalse(tracker.isOpen("last"))
        assertTrue(tracker.tryAcquireExecution("last"))
    }

    @Test
    fun client4xxHttpErrorDoesNotTripCircuitBreakerWhile5xxDoes() = runTest {
        val tracker = ProviderHealthTracker(failureThreshold = 1, cooldownMs = 60_000L)
        val clientErr = object : StreamCandidateProvider {
            override val providerId = "p404"
            override val displayName = "P404"
            override suspend fun fetchOutcome() = ProviderOutcome.HttpError(404, "not found")
        }
        val serverErr = object : StreamCandidateProvider {
            override val providerId = "p503"
            override val displayName = "P503"
            override suspend fun fetchOutcome() = ProviderOutcome.HttpError(503, "down")
        }

        SourceResolver(maxConcurrency = 2, health = tracker)
            .resolve(listOf(clientErr, serverErr)).toList()
        assertFalse(tracker.isOpen("p404"))
        assertTrue(tracker.isOpen("p503"))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun staggersProviderStartsInSortedOrderWithoutCountingDelayAgainstBudget() = runTest {
        val starts = mutableListOf<Pair<String, Long>>()
        fun provider(id: String, priority: Boolean = false) = object : StreamCandidateProvider {
            override val providerId = id
            override val displayName = id
            override val budgetMs = 2_000L
            override val isPriority = priority
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> {
                starts += id to currentTime
                delay(10L)
                return emptyList()
            }
        }
        val providers = listOf(provider("low"), provider("priority", priority = true), provider("mid"))

        SourceResolver(maxConcurrency = 3, providerStaggerMs = 30L)
            .resolve(providers)
            .toList()

        assertEquals(listOf("priority", "low", "mid"), starts.map { it.first })
        assertEquals(0L, starts[0].second)
        assertTrue(starts[1].second >= 30L)
        assertTrue(starts[2].second >= 60L)
    }

    private fun candidate(id: String, url: String, score: Int) = ResolvedStreamCandidate(
        id = id,
        sourceId = id,
        sourceName = id,
        title = id,
        url = url,
        formatLabel = "HLS",
        priorityScore = score,
    )
}
