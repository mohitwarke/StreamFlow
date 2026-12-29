package com.streamflow.app.data.repository

import com.streamflow.app.core.database.HistoryDao
import com.streamflow.app.core.database.HistoryEntity
import com.streamflow.app.core.database.PlaybackProgressDao
import com.streamflow.app.core.database.PlaybackProgressEntity
import com.streamflow.app.core.database.WebsiteDao
import com.streamflow.app.core.database.WebsiteEntity
import com.streamflow.app.core.datastore.SeedStateStore
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteRenderMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalWebsiteRepositoryTest {

    @Test
    fun ensurePreloadedWebsitesSeedsOnceIncludingCineJoyAndDoesNotReseedAfterDeletion() = runTest {
        val websiteDao = FakeWebsiteDao()
        val historyDao = FakeHistoryDao()
        val progressDao = FakePlaybackProgressDao()
        val seedStore = FakeSeedStateStore()
        var currentTime = 10_000L
        val repository = LocalWebsiteRepository(websiteDao, historyDao, progressDao, seedStore) { currentTime }

        repository.ensurePreloadedWebsites()

        val initialWebsites = repository.observeWebsites().first()
        assertTrue(initialWebsites.any { it.url == "https://cinejoy.pk/" && it.isPreloaded && it.category == WebsiteCategory.STREAMING })
        assertTrue(initialWebsites.any { it.url == "https://flixer.gd/" && it.isPreloaded && it.category == WebsiteCategory.STREAMING })
        assertTrue(initialWebsites.any { it.url == "https://www.youtube.com/" && it.isPreloaded && it.category == WebsiteCategory.OFFICIAL })
        assertTrue(initialWebsites.any { it.url == "https://tubitv.com/" && it.isPreloaded && it.category == WebsiteCategory.OFFICIAL })
        assertTrue(initialWebsites.any { it.url == "https://catflix.mov/" && it.isPreloaded })
        assertTrue(initialWebsites.any { it.url == "https://shuttletv.pk/" && it.isPreloaded })
        assertEquals(LocalWebsiteRepository.CURRENT_SEED_VERSION, seedStore.version)

        // Delete all websites and verify preloaded sites are not forcibly re-added on next startup
        initialWebsites.forEach { repository.deleteWebsite(it.id) }
        assertEquals(0, repository.observeWebsites().first().size)

        repository.ensurePreloadedWebsites()
        assertEquals(0, repository.observeWebsites().first().size)
    }

    @Test
    fun addWebsiteNormalizesValidUrlAndRejectsUnsafeScheme() = runTest {
        val repository = LocalWebsiteRepository(
            websiteDao = FakeWebsiteDao(),
            historyDao = FakeHistoryDao(),
            playbackProgressDao = FakePlaybackProgressDao(),
            seedStateStore = FakeSeedStateStore(),
        )

        val validResult = repository.addWebsite(
            name = "My Stream",
            rawUrl = "example.tv",
            category = WebsiteCategory.CUSTOM,
            isFavorite = true,
        )
        assertTrue(validResult.isSuccess)
        val added = validResult.getOrThrow()
        assertEquals("https://example.tv", added.url)
        assertTrue(added.isFavorite)

        val unsafeResult = repository.addWebsite(
            name = "Bad",
            rawUrl = "javascript:alert(1)",
            category = WebsiteCategory.CUSTOM,
            isFavorite = false,
        )
        assertTrue(unsafeResult.isFailure)
        assertEquals(1, repository.observeWebsites().first().size)
    }

    @Test
    fun updateFavoriteVisitAndClearHistoryPersistProperly() = runTest {
        var currentTime = 50_000L
        val repository = LocalWebsiteRepository(
            websiteDao = FakeWebsiteDao(),
            historyDao = FakeHistoryDao(),
            playbackProgressDao = FakePlaybackProgressDao(),
            seedStateStore = FakeSeedStateStore(),
            clock = { currentTime },
        )

        val added = repository.addWebsite(
            name = "CineJoy",
            rawUrl = "cinejoy.pk",
            category = WebsiteCategory.STREAMING,
            isFavorite = false,
        ).getOrThrow()

        repository.setFavorite(added.id, true)
        assertTrue(repository.observeWebsites().first().single().isFavorite)

        val updated = repository.updateWebsite(
            id = added.id,
            name = "CineJoy HD",
            rawUrl = "https://cinejoy.pk/movies",
            category = WebsiteCategory.STREAMING,
            isFavorite = true,
        )
        assertTrue(updated.isSuccess)
        assertEquals("CineJoy HD", repository.observeWebsites().first().single().name)

        currentTime = 99_000L
        repository.recordVisit(added.id, "CineJoy HD", "https://cinejoy.pk/movies")
        assertEquals(99_000L, repository.observeWebsites().first().single().lastVisitedAt)
        val history = repository.observeHistory().first()
        assertEquals(1, history.size)
        assertEquals("https://cinejoy.pk/movies", history.first().url)

        // Repeated visit to same URL should deduplicate and move to the newest timestamp
        currentTime = 120_000L
        repository.recordVisit(added.id, "CineJoy HD", "https://cinejoy.pk/movies")
        val dedupedHistory = repository.observeHistory().first()
        assertEquals(1, dedupedHistory.size)
        assertEquals(120_000L, dedupedHistory.first().visitedAt)

        repository.clearHistory()
        assertTrue(repository.observeHistory().first().isEmpty())
        assertNull(repository.observeWebsites().first().single().lastVisitedAt)
        assertNotNull(repository.observeWebsites().first().single())
    }

    @Test
    fun continueWatchingSavesResumesAndRemovesWhenCompleted() = runTest {
        var currentTime = 1_000L
        val repository = LocalWebsiteRepository(
            websiteDao = FakeWebsiteDao(),
            historyDao = FakeHistoryDao(),
            playbackProgressDao = FakePlaybackProgressDao(),
            seedStateStore = FakeSeedStateStore(),
            clock = { currentTime },
        )

        val movieUrl = "https://cinejoy.pk/movies/interstellar"
        // Below 10s threshold should not pollute Continue Watching
        repository.savePlaybackProgress("site-cinejoy", "Interstellar", movieUrl, null, 5_000L, 6_000_000L)
        assertTrue(repository.observeContinueWatching().first().isEmpty())

        // In-progress position should persist and be queryable for resume
        currentTime = 2_000L
        repository.savePlaybackProgress("site-cinejoy", "Interstellar", movieUrl, "https://cdn/master.m3u8", 1_200_000L, 6_000_000L)
        val saved = repository.getPlaybackProgress("$movieUrl/")
        assertNotNull(saved)
        assertEquals(1_200_000L, saved!!.positionMs)
        assertEquals(1, repository.observeContinueWatching().first().size)

        // Watching >= 94% marks completed and removes from Continue Watching
        currentTime = 3_000L
        repository.savePlaybackProgress("site-cinejoy", "Interstellar", movieUrl, null, 5_800_000L, 6_000_000L)
        assertTrue(repository.observeContinueWatching().first().isEmpty())
        assertNull(repository.getPlaybackProgress(movieUrl))
    }

    @Test
    fun websiteRenderModePersistsAcrossAddAndUpdate() = runTest {
        val repository = LocalWebsiteRepository(
            websiteDao = FakeWebsiteDao(),
            historyDao = FakeHistoryDao(),
            playbackProgressDao = FakePlaybackProgressDao(),
            seedStateStore = FakeSeedStateStore(),
        )
        val added = repository.addWebsite(
            name = "Original Site",
            rawUrl = "example.com",
            category = WebsiteCategory.STREAMING,
            isFavorite = false,
            renderMode = WebsiteRenderMode.ORIGINAL_WEB,
        ).getOrThrow()
        assertEquals(WebsiteRenderMode.ORIGINAL_WEB, repository.observeWebsites().first().single().renderMode)

        repository.updateWebsite(
            id = added.id,
            name = "Lite Site",
            rawUrl = "https://example.com",
            category = WebsiteCategory.STREAMING,
            isFavorite = false,
            renderMode = WebsiteRenderMode.LITE_WEB,
        )
        assertEquals(WebsiteRenderMode.LITE_WEB, repository.observeWebsites().first().single().renderMode)
    }

    @Test
    fun deduplicatesNativeContinueWatchingAcrossMultipleSourceProxies() = runTest {
        var tick = 1_000L
        val repository = LocalWebsiteRepository(
            websiteDao = FakeWebsiteDao(),
            historyDao = FakeHistoryDao(),
            playbackProgressDao = FakePlaybackProgressDao(),
            seedStateStore = FakeSeedStateStore(),
            clock = { ++tick },
        )

        repository.savePlaybackProgress(
            websiteId = null,
            title = "Inception",
            pageUrl = "https://proxy-a.example.com/stream.m3u8",
            streamUrl = "https://proxy-a.example.com/stream.m3u8",
            positionMs = 120_000L,
            durationMs = 7_200_000L,
        )
        repository.savePlaybackProgress(
            websiteId = null,
            title = "Inception",
            pageUrl = "streamflow://native/movie-27205",
            streamUrl = "https://proxy-b.example.com/stream.m3u8",
            positionMs = 360_000L,
            durationMs = 7_200_000L,
        )

        val entries = repository.observeContinueWatching().first()
        assertEquals(1, entries.size)
        assertEquals("Inception", entries.single().title)
        assertEquals(360_000L, entries.single().positionMs)
        assertEquals("https://proxy-b.example.com/stream.m3u8", entries.single().streamUrl)
    }
}

private class FakeSeedStateStore : SeedStateStore {
    var version = 0
    override suspend fun getPreloadedSeedVersion(): Int = version
    override suspend fun setPreloadedSeedVersion(version: Int) {
        this.version = version
    }
}

private class FakeWebsiteDao : WebsiteDao {
    private val items = MutableStateFlow<List<WebsiteEntity>>(emptyList())

    override fun observeAll(): Flow<List<WebsiteEntity>> =
        items.map { list -> list.sortedByDescending { it.createdAt } }

    override suspend fun getAll(): List<WebsiteEntity> =
        items.value.sortedByDescending { it.createdAt }

    override suspend fun getById(id: String): WebsiteEntity? = items.value.find { it.id == id }

    override suspend fun count(): Int = items.value.size

    override suspend fun insert(website: WebsiteEntity) {
        items.value = items.value.filterNot { it.id == website.id } + website
    }

    override suspend fun insertAll(websites: List<WebsiteEntity>) {
        val existingIds = items.value.map { it.id }.toSet()
        items.value = items.value + websites.filterNot { it.id in existingIds }
    }

    override suspend fun updateMetadata(
        id: String,
        name: String,
        url: String,
        category: String,
        isFavorite: Boolean,
        faviconUrl: String?,
        preferredUserAgent: String?,
        renderMode: String,
    ) {
        items.value = items.value.map { entity ->
            if (entity.id == id) {
                entity.copy(
                    name = name,
                    url = url,
                    category = category,
                    isFavorite = isFavorite,
                    faviconUrl = faviconUrl,
                    preferredUserAgent = preferredUserAgent,
                    renderMode = renderMode,
                )
            } else {
                entity
            }
        }
    }

    override suspend fun setFavorite(id: String, isFavorite: Boolean) {
        items.value = items.value.map { if (it.id == id) it.copy(isFavorite = isFavorite) else it }
    }

    override suspend fun updateLastVisited(id: String, visitedAt: Long) {
        items.value = items.value.map { if (it.id == id) it.copy(lastVisitedAt = visitedAt) else it }
    }

    override suspend fun clearAllLastVisited() {
        items.value = items.value.map { it.copy(lastVisitedAt = null) }
    }

    override suspend fun deleteById(id: String) {
        items.value = items.value.filterNot { it.id == id }
    }
}

private class FakeHistoryDao : HistoryDao {
    private val entries = MutableStateFlow<List<HistoryEntity>>(emptyList())

    override fun observeRecent(limit: Int): Flow<List<HistoryEntity>> =
        entries.map { list -> list.sortedByDescending { it.visitedAt }.take(limit) }

    override suspend fun getAll(): List<HistoryEntity> =
        entries.value.sortedByDescending { it.visitedAt }

    override suspend fun insert(entry: HistoryEntity) {
        entries.value = entries.value.filterNot { it.id == entry.id } + entry
    }

    override suspend fun deleteByUrl(url: String) {
        entries.value = entries.value.filterNot { it.url == url }
    }

    override suspend fun clearAll() {
        entries.value = emptyList()
    }

    override suspend fun pruneOld(keepCount: Int) {
        entries.value = entries.value.sortedByDescending { it.visitedAt }.take(keepCount)
    }
}

private class FakePlaybackProgressDao : PlaybackProgressDao {
    private val items = MutableStateFlow<List<PlaybackProgressEntity>>(emptyList())

    override fun observeRecent(limit: Int): Flow<List<PlaybackProgressEntity>> =
        items.map { list -> list.sortedByDescending { it.updatedAt }.take(limit) }

    override suspend fun getAll(): List<PlaybackProgressEntity> =
        items.value.sortedByDescending { it.updatedAt }

    override suspend fun getByMediaKey(mediaKey: String): PlaybackProgressEntity? =
        items.value.find { it.mediaKey == mediaKey }

    override suspend fun upsert(entry: PlaybackProgressEntity) {
        items.value = items.value.filterNot { it.mediaKey == entry.mediaKey } + entry
    }

    override suspend fun deleteByMediaKey(mediaKey: String) {
        items.value = items.value.filterNot { it.mediaKey == mediaKey }
    }

    override suspend fun deleteDuplicateNativeEntries(keepMediaKey: String, title: String) {
        val norm = title.trim().lowercase()
        items.value = items.value.filterNot {
            it.websiteId == null && it.mediaKey != keepMediaKey && it.title.trim().lowercase() == norm
        }
    }

    override suspend fun clearAll() {
        items.value = emptyList()
    }

    override suspend fun pruneOld(keepCount: Int) {
        items.value = items.value.sortedByDescending { it.updatedAt }.take(keepCount)
    }
}
