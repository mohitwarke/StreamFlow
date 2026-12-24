package com.streamflow.app.data.repository

import com.streamflow.app.core.datastore.PreferencesDataStore
import com.streamflow.app.data.model.AppThemeMode
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.UserAgentMode
import kotlinx.coroutines.flow.Flow

interface PreferencesRepository {
    fun observePreferences(): Flow<BrowserPreferences>
    suspend fun setUserAgentMode(mode: UserAgentMode)
    suspend fun setBlockPopups(enabled: Boolean)
    suspend fun setClearCacheOnExit(enabled: Boolean)
    suspend fun setTvPerformanceMode(enabled: Boolean)
    suspend fun setThemeMode(mode: AppThemeMode)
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
}
