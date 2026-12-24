package com.streamflow.app.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.data.model.AppThemeMode
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.UserAgentMode
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.streamFlowDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "streamflow_preferences",
)

interface SeedStateStore {
    suspend fun getPreloadedSeedVersion(): Int
    suspend fun setPreloadedSeedVersion(version: Int)
}

class PreferencesDataStore(
    private val context: Context,
    defaultFormFactor: DeviceFormFactor,
) : SeedStateStore {

    private val defaultUserAgent = when (defaultFormFactor) {
        DeviceFormFactor.TV -> UserAgentMode.DESKTOP
        DeviceFormFactor.MOBILE -> UserAgentMode.MOBILE
    }
    private val defaultTvPerformanceMode = defaultFormFactor == DeviceFormFactor.TV

    val preferencesFlow: Flow<BrowserPreferences> = context.streamFlowDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val userAgentName = prefs[KEY_USER_AGENT_MODE]
            val userAgent = UserAgentMode.entries.find { it.name == userAgentName } ?: defaultUserAgent
            val themeName = prefs[KEY_THEME_MODE]
            val themeMode = AppThemeMode.entries.find { it.name == themeName } ?: AppThemeMode.AMOLED_BLACK
            BrowserPreferences(
                userAgentMode = userAgent,
                blockPopups = prefs[KEY_BLOCK_POPUPS] ?: true,
                clearCacheOnExit = prefs[KEY_CLEAR_CACHE_ON_EXIT] ?: false,
                tvPerformanceMode = prefs[KEY_TV_PERFORMANCE_MODE] ?: defaultTvPerformanceMode,
                themeMode = themeMode,
            )
        }

    suspend fun setUserAgentMode(mode: UserAgentMode) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_USER_AGENT_MODE] = mode.name
        }
    }

    suspend fun setBlockPopups(enabled: Boolean) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_BLOCK_POPUPS] = enabled
        }
    }

    suspend fun setClearCacheOnExit(enabled: Boolean) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_CLEAR_CACHE_ON_EXIT] = enabled
        }
    }

    suspend fun setTvPerformanceMode(enabled: Boolean) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_TV_PERFORMANCE_MODE] = enabled
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    override suspend fun getPreloadedSeedVersion(): Int {
        return context.streamFlowDataStore.data
            .catch { emit(emptyPreferences()) }
            .map { prefs ->
                prefs[KEY_PRELOADED_SEED_VERSION]
                    ?: if (prefs[KEY_PRELOADED_SEEDED] == true) 1 else 0
            }
            .first()
    }

    override suspend fun setPreloadedSeedVersion(version: Int) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_PRELOADED_SEED_VERSION] = version
            prefs[KEY_PRELOADED_SEEDED] = true
        }
    }

    companion object {
        private val KEY_USER_AGENT_MODE = stringPreferencesKey("user_agent_mode")
        private val KEY_BLOCK_POPUPS = booleanPreferencesKey("block_popups")
        private val KEY_CLEAR_CACHE_ON_EXIT = booleanPreferencesKey("clear_cache_on_exit")
        private val KEY_TV_PERFORMANCE_MODE = booleanPreferencesKey("tv_performance_mode")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_PRELOADED_SEEDED = booleanPreferencesKey("preloaded_seeded")
        private val KEY_PRELOADED_SEED_VERSION = intPreferencesKey("preloaded_seed_version")
    }
}
