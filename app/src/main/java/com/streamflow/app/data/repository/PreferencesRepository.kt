package com.streamflow.app.data.repository

import com.streamflow.app.core.datastore.PreferencesDataStore
import com.streamflow.app.data.model.AppThemeMode
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.DefaultVideoQuality
import com.streamflow.app.data.model.PreferredAudioLanguage
import com.streamflow.app.data.model.PreferredSubtitleLanguage
import com.streamflow.app.data.model.SubtitleStylePreset
import com.streamflow.app.data.model.SubtitleTextScale
import com.streamflow.app.data.model.UserAgentMode
import kotlinx.coroutines.flow.Flow

interface PreferencesRepository {
    fun observePreferences(): Flow<BrowserPreferences>
    suspend fun setUserAgentMode(mode: UserAgentMode)
    suspend fun setBlockPopups(enabled: Boolean)
    suspend fun setClearCacheOnExit(enabled: Boolean)
    suspend fun setTvPerformanceMode(enabled: Boolean)
    suspend fun setThemeMode(mode: AppThemeMode)
    suspend fun setDefaultVideoQuality(quality: DefaultVideoQuality)
    suspend fun setPreferredAudioLanguage(language: PreferredAudioLanguage)
    suspend fun setPreferredSubtitleLanguage(language: PreferredSubtitleLanguage)
    suspend fun setSubtitleTextScale(scale: SubtitleTextScale)
    suspend fun setSubtitleStylePreset(preset: SubtitleStylePreset)
    suspend fun setAutoLaunchNativePlayer(enabled: Boolean)
    suspend fun setLowRenderMode(enabled: Boolean)
    suspend fun setScreenTransitions(enabled: Boolean) {}
    suspend fun setSidebarHintShown(shown: Boolean) {}
    suspend fun setScraperEnabled(scraperId: String, enabled: Boolean)
    suspend fun setDebridApiKey(providerId: String, apiKey: String)
    suspend fun setPreferredDebridProvider(providerId: String)
    suspend fun setPluginEnabled(pluginId: String, enabled: Boolean)
    suspend fun addSearchQuery(query: String) {}
    suspend fun removeSearchQuery(query: String) {}
    suspend fun clearSearchHistory() {}
    suspend fun setSeriesTrackPreference(
        seriesKey: String,
        audioLabel: String? = null,
        subtitleLabel: String? = null,
    ) {}
    suspend fun setTraktCredentials(clientId: String, clientSecret: String) {}
    suspend fun traktCredentials(): Pair<String, String>? = null
    suspend fun saveTraktSession(
        accessToken: String,
        refreshToken: String,
        expiresAtMillis: Long,
        username: String?,
    ) {}
    suspend fun clearTraktSession() {}
    suspend fun readTraktSession(): PreferencesDataStore.TraktStoredSession? = null
}

class LocalPreferencesRepository(
    private val dataStore: PreferencesDataStore,
) : PreferencesRepository {

    override fun observePreferences(): Flow<BrowserPreferences> = dataStore.preferencesFlow

    override suspend fun setUserAgentMode(mode: UserAgentMode) {
        dataStore.setUserAgentMode(mode)
    }

    override suspend fun setBlockPopups(enabled: Boolean) {
        dataStore.setBlockPopups(enabled)
    }

    override suspend fun setClearCacheOnExit(enabled: Boolean) {
        dataStore.setClearCacheOnExit(enabled)
    }

    override suspend fun setTvPerformanceMode(enabled: Boolean) {
        dataStore.setTvPerformanceMode(enabled)
    }

    override suspend fun setThemeMode(mode: AppThemeMode) {
        dataStore.setThemeMode(mode)
    }

    override suspend fun setDefaultVideoQuality(quality: DefaultVideoQuality) {
        dataStore.setDefaultVideoQuality(quality)
    }

    override suspend fun setPreferredAudioLanguage(language: PreferredAudioLanguage) {
        dataStore.setPreferredAudioLanguage(language)
    }

    override suspend fun setPreferredSubtitleLanguage(language: PreferredSubtitleLanguage) {
        dataStore.setPreferredSubtitleLanguage(language)
    }

    override suspend fun setSubtitleTextScale(scale: SubtitleTextScale) {
        dataStore.setSubtitleTextScale(scale)
    }

    override suspend fun setSubtitleStylePreset(preset: SubtitleStylePreset) {
        dataStore.setSubtitleStylePreset(preset)
    }

    override suspend fun setAutoLaunchNativePlayer(enabled: Boolean) {
        dataStore.setAutoLaunchNativePlayer(enabled)
    }

    override suspend fun setLowRenderMode(enabled: Boolean) {
        dataStore.setLowRenderMode(enabled)
    }

    override suspend fun setScreenTransitions(enabled: Boolean) {
        dataStore.setScreenTransitions(enabled)
    }

    override suspend fun setSidebarHintShown(shown: Boolean) {
        dataStore.setSidebarHintShown(shown)
    }

    override suspend fun setScraperEnabled(scraperId: String, enabled: Boolean) {
        dataStore.setScraperEnabled(scraperId, enabled)
    }

    override suspend fun setDebridApiKey(providerId: String, apiKey: String) {
        dataStore.setDebridApiKey(providerId, apiKey)
    }

    override suspend fun setPreferredDebridProvider(providerId: String) {
        dataStore.setPreferredDebridProvider(providerId)
    }

    override suspend fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        dataStore.setPluginEnabled(pluginId, enabled)
    }

    override suspend fun addSearchQuery(query: String) {
        dataStore.addSearchQuery(query)
    }

    override suspend fun removeSearchQuery(query: String) {
        dataStore.removeSearchQuery(query)
    }

    override suspend fun clearSearchHistory() {
        dataStore.clearSearchHistory()
    }

    override suspend fun setSeriesTrackPreference(
        seriesKey: String,
        audioLabel: String?,
        subtitleLabel: String?,
    ) {
        dataStore.setSeriesTrackPreference(seriesKey, audioLabel, subtitleLabel)
    }

    override suspend fun setTraktCredentials(clientId: String, clientSecret: String) {
        dataStore.setTraktCredentials(clientId, clientSecret)
    }

    override suspend fun traktCredentials(): Pair<String, String>? = dataStore.traktCredentials()

    override suspend fun saveTraktSession(
        accessToken: String,
        refreshToken: String,
        expiresAtMillis: Long,
        username: String?,
    ) {
        dataStore.saveTraktSession(accessToken, refreshToken, expiresAtMillis, username)
    }

    override suspend fun clearTraktSession() {
        dataStore.clearTraktSession()
    }

    override suspend fun readTraktSession(): PreferencesDataStore.TraktStoredSession? =
        dataStore.readTraktSession()
}
