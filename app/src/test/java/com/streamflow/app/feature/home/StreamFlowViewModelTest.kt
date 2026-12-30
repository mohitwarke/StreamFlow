package com.streamflow.app.feature.home

import com.streamflow.app.data.model.AppThemeMode
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.DefaultVideoQuality
import com.streamflow.app.data.model.HistoryEntry
import com.streamflow.app.data.model.PlaybackProgress
import com.streamflow.app.data.model.PreferredAudioLanguage
import com.streamflow.app.data.model.PreferredSubtitleLanguage
import com.streamflow.app.data.model.SubtitleStylePreset
import com.streamflow.app.data.model.SubtitleTextScale
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.data.model.WebsiteRenderMode
import com.streamflow.app.data.repository.PreferencesRepository
import com.streamflow.app.data.repository.WebsiteRepository
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StreamFlowViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val createdViewModels = mutableListOf<StreamFlowViewModel>()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        // Cancel all ViewModel scopes and drain in-flight Dispatchers.IO children BEFORE resetting
        // Dispatchers.Main so they never resume on a reset Main dispatcher in an unrelated test.
        createdViewModels.forEach { it.viewModelScope.cancel() }
        val deadline = System.currentTimeMillis() + 2_000L
        while (
            createdViewModels.any { it.viewModelScope.coroutineContext[kotlinx.coroutines.Job]?.isCompleted == false } &&
            System.currentTimeMillis() < deadline
        ) {
            testDispatcher.scheduler.advanceUntilIdle()
            Thread.sleep(10)
        }
        testDispatcher.scheduler.advanceUntilIdle()
        createdViewModels.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun websiteCrudAndPreferencesUpdateUiState() = runTest {
        val websiteRepo = FakeWebsiteRepository()
        val prefsRepo = FakePreferencesRepository()
        val viewModel = StreamFlowViewModel(websiteRepo, prefsRepo).also(createdViewModels::add)

        val collectJob = backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        assertTrue(websiteRepo.preloadedCalled)

        viewModel.addWebsite("CineJoy", "cinejoy.pk", WebsiteCategory.STREAMING, isFavorite = false)
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.websites.size)
        assertEquals("Added CineJoy", viewModel.uiState.value.statusMessage)

        val site = viewModel.uiState.value.websites.first()
        viewModel.toggleFavorite(site)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.websites.first().isFavorite)

        viewModel.recordPageVisit(site.id, site.name, site.url)
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.history.size)

        viewModel.toggleUserAgentMode()
        viewModel.toggleBlockPopups()
        viewModel.toggleClearCacheOnExit()
        viewModel.cycleDefaultVideoQuality()
        viewModel.cyclePreferredAudioLanguage()
        viewModel.cyclePreferredSubtitleLanguage()
        viewModel.cycleSubtitleTextScale()
        viewModel.cycleSubtitleStylePreset()
        advanceUntilIdle()

        val prefs = viewModel.uiState.value.preferences
        assertEquals(UserAgentMode.MOBILE, prefs.userAgentMode)
        assertFalse(prefs.blockPopups)
        assertTrue(prefs.clearCacheOnExit)
        assertEquals(DefaultVideoQuality.Q_1080P, prefs.defaultVideoQuality)
        assertEquals(PreferredAudioLanguage.ENGLISH, prefs.preferredAudioLanguage)
        assertEquals(PreferredSubtitleLanguage.ENGLISH, prefs.preferredSubtitleLanguage)
        assertEquals(SubtitleTextScale.LARGE, prefs.subtitleTextScale)
        assertEquals(SubtitleStylePreset.YELLOW_BLACK, prefs.subtitleStylePreset)

        viewModel.setScraperEnabled("streamflow-hdhub", false)
        advanceUntilIdle()
        assertTrue("streamflow-hdhub" in viewModel.uiState.value.preferences.disabledScraperIds)
        viewModel.setScraperEnabled("streamflow-hdhub", true)
        advanceUntilIdle()
        assertFalse("streamflow-hdhub" in viewModel.uiState.value.preferences.disabledScraperIds)

        viewModel.savePlaybackProgress(site.id, "Movie A", "https://cinejoy.pk/a", null, 30_000L, 120_000L)
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.continueWatching.size)

        viewModel.clearHistory()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.history.isEmpty())
        assertTrue(viewModel.uiState.value.continueWatching.isEmpty())

        collectJob.cancel()
    }
}

private class FakeWebsiteRepository : WebsiteRepository {
    var preloadedCalled = false
    private val websites = MutableStateFlow<List<WebsiteItem>>(emptyList())
    private val history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    private val progress = MutableStateFlow<List<PlaybackProgress>>(emptyList())

    override fun observeWebsites(): Flow<List<WebsiteItem>> = websites
    override fun observeHistory(limit: Int): Flow<List<HistoryEntry>> = history
    override fun observeContinueWatching(limit: Int): Flow<List<PlaybackProgress>> = progress

    override suspend fun ensurePreloadedWebsites() {
        preloadedCalled = true
    }

    override suspend fun addWebsite(
        name: String,
        rawUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
        preferredUserAgent: UserAgentMode?,
        renderMode: WebsiteRenderMode,
    ): Result<WebsiteItem> {
        val item = WebsiteItem(
            id = "id-${websites.value.size + 1}",
            name = name,
            url = if (rawUrl.startsWith("http")) rawUrl else "https://$rawUrl",
            category = category,
            isFavorite = isFavorite,
            preferredUserAgent = preferredUserAgent,
            renderMode = renderMode,
        )
        websites.value = listOf(item) + websites.value
        return Result.success(item)
    }

    override suspend fun updateWebsite(
        id: String,
        name: String,
        rawUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
        preferredUserAgent: UserAgentMode?,
        renderMode: WebsiteRenderMode,
    ): Result<WebsiteItem> {
        val updated = websites.value.first { it.id == id }.copy(
            name = name,
            url = rawUrl,
            category = category,
            isFavorite = isFavorite,
            preferredUserAgent = preferredUserAgent,
            renderMode = renderMode,
        )
        websites.value = websites.value.map { if (it.id == id) updated else it }
        return Result.success(updated)
    }

    override suspend fun deleteWebsite(id: String) {
        websites.value = websites.value.filterNot { it.id == id }
    }

    override suspend fun setFavorite(id: String, isFavorite: Boolean) {
        websites.value = websites.value.map { if (it.id == id) it.copy(isFavorite = isFavorite) else it }
    }

    override suspend fun recordVisit(websiteId: String?, title: String, url: String) {
        history.value = listOf(
            HistoryEntry("h-${history.value.size + 1}", websiteId, title, url, 1_000L),
        ) + history.value.filterNot { it.url == url }
    }

    override suspend fun savePlaybackProgress(
        websiteId: String?,
        title: String,
        pageUrl: String,
        streamUrl: String?,
        positionMs: Long,
        durationMs: Long,
    ) {
        val entry = PlaybackProgress(
            mediaKey = pageUrl,
            websiteId = websiteId,
            title = title,
            pageUrl = pageUrl,
            streamUrl = streamUrl,
            positionMs = positionMs,
            durationMs = durationMs,
            updatedAt = 2_000L,
        )
        progress.value = listOf(entry) + progress.value.filterNot { it.mediaKey == pageUrl }
    }

    override suspend fun getPlaybackProgress(pageUrl: String): PlaybackProgress? =
        progress.value.find { it.mediaKey == pageUrl }

    override suspend fun removePlaybackProgress(mediaKey: String) {
        progress.value = progress.value.filterNot { it.mediaKey == mediaKey }
    }

    override suspend fun clearHistory() {
        history.value = emptyList()
        progress.value = emptyList()
    }
}

private class FakePreferencesRepository : PreferencesRepository {
    private val prefs = MutableStateFlow(BrowserPreferences())

    override fun observePreferences(): Flow<BrowserPreferences> = prefs

    override suspend fun setUserAgentMode(mode: UserAgentMode) {
        prefs.value = prefs.value.copy(userAgentMode = mode)
    }

    override suspend fun setBlockPopups(enabled: Boolean) {
        prefs.value = prefs.value.copy(blockPopups = enabled)
    }

    override suspend fun setClearCacheOnExit(enabled: Boolean) {
        prefs.value = prefs.value.copy(clearCacheOnExit = enabled)
    }

    override suspend fun setTvPerformanceMode(enabled: Boolean) {
        prefs.value = prefs.value.copy(tvPerformanceMode = enabled)
    }

    override suspend fun setLowRenderMode(enabled: Boolean) {
        prefs.value = prefs.value.copy(lowRenderMode = enabled)
    }

    override suspend fun setThemeMode(mode: AppThemeMode) {
        prefs.value = prefs.value.copy(themeMode = mode)
    }

    override suspend fun setDefaultVideoQuality(quality: DefaultVideoQuality) {
        prefs.value = prefs.value.copy(defaultVideoQuality = quality)
    }

    override suspend fun setPreferredAudioLanguage(language: PreferredAudioLanguage) {
        prefs.value = prefs.value.copy(preferredAudioLanguage = language)
    }

    override suspend fun setPreferredSubtitleLanguage(language: PreferredSubtitleLanguage) {
        prefs.value = prefs.value.copy(preferredSubtitleLanguage = language)
    }

    override suspend fun setSubtitleTextScale(scale: SubtitleTextScale) {
        prefs.value = prefs.value.copy(subtitleTextScale = scale)
    }

    override suspend fun setSubtitleStylePreset(preset: SubtitleStylePreset) {
        prefs.value = prefs.value.copy(subtitleStylePreset = preset)
    }

    override suspend fun setAutoLaunchNativePlayer(enabled: Boolean) {
        prefs.value = prefs.value.copy(autoLaunchNativePlayer = enabled)
    }

    override suspend fun setScraperEnabled(scraperId: String, enabled: Boolean) {
        val current = prefs.value.disabledScraperIds
        val updated = if (enabled) current - scraperId else current + scraperId
        prefs.value = prefs.value.copy(disabledScraperIds = updated)
    }

    override suspend fun setDebridApiKey(providerId: String, apiKey: String) {
        val trimmed = apiKey.trim()
        val updated = prefs.value.debridApiKeys.toMutableMap()
        if (trimmed.isEmpty()) {
            updated.remove(providerId)
        } else {
            updated[providerId] = trimmed
        }
        val preferred = prefs.value.preferredDebridProviderId.takeIf { id ->
            id.isNotEmpty() && updated.containsKey(id)
        } ?: updated.keys.firstOrNull().orEmpty()
        prefs.value = prefs.value.copy(
            debridApiKeys = updated,
            preferredDebridProviderId = preferred,
        )
    }

    override suspend fun setPreferredDebridProvider(providerId: String) {
        if (prefs.value.debridApiKeys.containsKey(providerId)) {
            prefs.value = prefs.value.copy(preferredDebridProviderId = providerId)
        }
    }

    override suspend fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        val current = prefs.value.enabledPluginIds
        prefs.value = prefs.value.copy(
            enabledPluginIds = if (enabled) current + pluginId else current - pluginId,
        )
    }
}
