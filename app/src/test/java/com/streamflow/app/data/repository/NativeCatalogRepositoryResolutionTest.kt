package com.streamflow.app.data.repository

import com.streamflow.app.core.database.NativeSourceDao
import com.streamflow.app.core.database.NativeSourceEntity
import com.streamflow.app.core.database.WatchlistDao
import com.streamflow.app.core.database.WatchlistEntity
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent
import com.streamflow.app.integrations.scrapers.NativeScraper
import com.streamflow.app.integrations.scrapers.NativeScrapers
import com.streamflow.app.integrations.scrapers.ScrapeRequest
import com.streamflow.app.integrations.scrapers.ScraperResult
import com.streamflow.app.playback.SourceResolutionUpdate
import com.streamflow.app.playback.SourceResolver
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeCatalogRepositoryResolutionTest {

    private fun content() = StreamContent(
        id = "tmdb-100",
        title = "Test Movie",
        contentType = ContentType.MOVIE,
        sourceId = "tmdb",
        sourceName = "TMDB",
        tmdbId = 100,
    )

    private fun result() = ScraperResult(
        title = "Test 1080p",
        url = "https://cdn.example.com/test.m3u8",
        quality = "1080p",
        provider = "Test",
        type = "hls",
    )

    private fun repository(
        scraper: NativeScraper,
        clock: () -> Long = { System.currentTimeMillis() },
    ): NativeCatalogRepository = LocalNativeCatalogRepository(
        watchlistDao = FakeWatchlistDao(),
        nativeSourceDao = FakeNativeSourceDao(),
        nativeScrapers = NativeScrapers(providers = listOf(scraper)),
        sourceResolver = SourceResolver(),
        clock = clock,
    )

    @Test
    fun resolutionSessionSurvivesCollectorDropAndReusesTerminalCache() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val scraper = object : NativeScraper {
            override val id = "test-session"
            override val name = "Test Session"
            override val description = "test"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                calls.incrementAndGet()
                release.await()
                return listOf(result())
            }
        }
        val repository = repository(scraper)
        val content = content()

        val firstUpdates = mutableListOf<SourceResolutionUpdate>()
        val firstJob = launch {
            repository.resolveStreams(content, emptyList(), 1, 1).collect { firstUpdates += it }
        }
        withTimeout(3_000L) {
            while (firstUpdates.isEmpty()) delay(10L)
        }
        firstJob.cancel()

        val secondUpdates = mutableListOf<SourceResolutionUpdate>()
        val secondJob = launch {
            repository.resolveStreams(content, emptyList(), 1, 1).collect { secondUpdates += it }
        }
        delay(60L)
        release.complete(Unit)
        withTimeout(3_000L) { secondJob.join() }

        assertEquals("provider must run once across collector drop", 1, calls.get())
        val finalUpdate = secondUpdates.last()
        assertFalse(finalUpdate.isSearching)
        assertEquals(1, finalUpdate.candidates.size)

        val cached = withTimeout(3_000L) {
            repository.resolveStreams(content, emptyList(), 1, 1).toList()
        }
        assertEquals(1, cached.size)
        assertFalse(cached.single().isSearching)
        assertEquals(1, calls.get())
    }

    @Test
    fun evictingResolutionCancelsInFlightSessionAndRestartsFresh() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val scraper = object : NativeScraper {
            override val id = "test-evict"
            override val name = "Test Evict"
            override val description = "test"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                val call = calls.incrementAndGet()
                if (call == 1) {
                    started.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        cancelled.complete(Unit)
                    }
                }
                return listOf(result())
            }
        }
        val repository = repository(scraper)
        val content = content()

        val updates = mutableListOf<SourceResolutionUpdate>()
        val job = launch {
            repository.resolveStreams(content, emptyList(), 1, 1).collect { updates += it }
        }
        withTimeout(3_000L) { started.await() }
        repository.evictResolutionCacheFor(content)
        withTimeout(3_000L) { cancelled.await() }
        withTimeout(3_000L) { job.join() }
        assertTrue(updates.isNotEmpty())
        assertFalse(updates.last().isSearching)

        val fresh = withTimeout(3_000L) {
            repository.resolveStreams(content, emptyList(), 1, 1).toList()
        }
        assertFalse(fresh.last().isSearching)
        assertEquals(1, fresh.last().candidates.size)
        assertEquals(2, calls.get())
    }

    @Test
    fun emptyAndSuccessfulResolutionsAreCachedUntilTheirTtlsExpire() = runBlocking {
        var now = 1_000L
        val emptyCalls = AtomicInteger()
        val emptyScraper = object : NativeScraper {
            override val id = "test-empty-cache"
            override val name = "Test Empty"
            override val description = "test"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                emptyCalls.incrementAndGet()
                return emptyList()
            }
        }
        val emptyRepository = repository(emptyScraper) { now }
        val content = content()

        val firstEmpty = emptyRepository.resolveStreams(content, emptyList(), 1, 1).toList()
        assertTrue(firstEmpty.last().candidates.isEmpty())
        assertFalse(firstEmpty.last().isSearching)
        assertEquals(1, emptyCalls.get())

        emptyRepository.resolveStreams(content, emptyList(), 1, 1).toList()
        assertEquals("empty result cached for short TTL", 1, emptyCalls.get())

        now += 31_000L
        emptyRepository.resolveStreams(content, emptyList(), 1, 1).toList()
        assertEquals("expired empty cache reruns", 2, emptyCalls.get())

        now = 1_000L
        val successCalls = AtomicInteger()
        val successScraper = object : NativeScraper {
            override val id = "test-success-cache"
            override val name = "Test Success"
            override val description = "test"
            override val budgetMs = 5_000L
            override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> {
                successCalls.incrementAndGet()
                return listOf(result())
            }
        }
        val successRepository = repository(successScraper) { now }
        val firstSuccess = successRepository.resolveStreams(content, emptyList(), 1, 1).toList()
        assertEquals(1, firstSuccess.last().candidates.size)
        assertEquals(1, successCalls.get())

        successRepository.resolveStreams(content, emptyList(), 1, 1).toList()
        assertEquals("success cached within TTL", 1, successCalls.get())

        now += 5 * 60_000L + 1L
        successRepository.resolveStreams(content, emptyList(), 1, 1).toList()
        assertEquals("expired success cache reruns", 2, successCalls.get())
    }

    private class FakeWatchlistDao : WatchlistDao {
        private val items = MutableStateFlow<List<WatchlistEntity>>(emptyList())
        override fun observeAll(): Flow<List<WatchlistEntity>> = items
        override suspend fun getAll(): List<WatchlistEntity> = items.value
        override suspend fun upsert(item: WatchlistEntity) {
            items.value = items.value.filterNot { it.contentId == item.contentId } + item
        }
        override suspend fun deleteById(contentId: String) {
            items.value = items.value.filterNot { it.contentId == contentId }
        }
    }

    private class FakeNativeSourceDao : NativeSourceDao {
        private val items = MutableStateFlow<List<NativeSourceEntity>>(emptyList())
        override fun observeAll(): Flow<List<NativeSourceEntity>> = items
        override suspend fun getAll(): List<NativeSourceEntity> = items.value
        override suspend fun upsert(source: NativeSourceEntity) {
            items.value = items.value.filterNot { it.id == source.id } + source
        }
        override suspend fun deleteById(id: String) {
            items.value = items.value.filterNot { it.id == id }
        }
    }
}
