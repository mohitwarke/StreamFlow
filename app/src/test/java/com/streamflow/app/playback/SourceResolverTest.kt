package com.streamflow.app.playback

import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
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
    fun retriesEmptyProviderOnceAndRunsLastResortOnlyWhenRegularFindsNothing() = runTest {
        val retryCalls = AtomicInteger(0)
        val lastResortCalls = AtomicInteger(0)
        val retryable = object : StreamCandidateProvider {
            override val providerId = "retry"
            override val displayName = "Retry"
            override val budgetMs = 2_000L
            override val supportsRetry = true
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> {
                if (retryCalls.getAndIncrement() == 0) return emptyList()
                return listOf(candidate("retry", "https://cdn.example.com/retry.m3u8", 50))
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

        val withRegular = SourceResolver(maxConcurrency = 2)
            .resolve(listOf(retryable, lastResort)).toList()
        assertEquals(2, retryCalls.get())
        assertEquals(0, lastResortCalls.get())
        assertEquals("https://cdn.example.com/retry.m3u8", withRegular.last().candidates.first().url)
        assertEquals(2, withRegular.last().completedSources)
        assertFalse(withRegular.last().isSearching)

        val emptyRegular = object : StreamCandidateProvider {
            override val providerId = "empty"
            override val displayName = "Empty"
            override val budgetMs = 2_000L
            override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> = emptyList()
        }
        val fallbackUpdates = SourceResolver(maxConcurrency = 2)
            .resolve(listOf(emptyRegular, lastResort)).toList()
        assertEquals(1, lastResortCalls.get())
        assertEquals("https://cdn.example.com/last.m3u8", fallbackUpdates.last().candidates.first().url)
        assertEquals(2, fallbackUpdates.last().completedSources)
        assertFalse(fallbackUpdates.last().isSearching)
    }

    @Test
    fun holdsLowerTierResultsUntilPriorityTierCompletes() = runTest {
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
        assertEquals("https://cdn.example.com/priority.m3u8", firstWithCandidate.candidates.first().url)
        assertEquals(1, firstWithCandidate.completedSources)
        assertEquals(
            listOf("https://cdn.example.com/priority.m3u8", "https://cdn.example.com/lower.m3u8"),
            updates.last().candidates.map { it.url },
        )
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
