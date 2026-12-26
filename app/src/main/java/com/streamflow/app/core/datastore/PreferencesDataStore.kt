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
import com.streamflow.app.data.model.DefaultVideoQuality
import com.streamflow.app.data.model.PreferredAudioLanguage
import com.streamflow.app.data.model.PreferredSubtitleLanguage
import com.streamflow.app.data.model.SubtitleStylePreset
import com.streamflow.app.data.model.SubtitleTextScale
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
            val defaultQuality = DefaultVideoQuality.entries.find { it.name == prefs[KEY_DEFAULT_QUALITY] }
                ?: DefaultVideoQuality.AUTO
            val preferredAudio = PreferredAudioLanguage.entries.find { it.name == prefs[KEY_PREFERRED_AUDIO] }
                ?: PreferredAudioLanguage.AUTO
            val preferredSubtitle = PreferredSubtitleLanguage.entries.find { it.name == prefs[KEY_PREFERRED_SUBTITLE] }
                ?: PreferredSubtitleLanguage.OFF
            val subtitleScale = SubtitleTextScale.entries.find { it.name == prefs[KEY_SUBTITLE_SCALE] }
                ?: SubtitleTextScale.MEDIUM
            val subtitleStyle = SubtitleStylePreset.entries.find { it.name == prefs[KEY_SUBTITLE_STYLE] }
                ?: SubtitleStylePreset.WHITE_TRANSLUCENT
            BrowserPreferences(
                userAgentMode = userAgent,
                blockPopups = prefs[KEY_BLOCK_POPUPS] ?: true,
                clearCacheOnExit = prefs[KEY_CLEAR_CACHE_ON_EXIT] ?: false,
                tvPerformanceMode = prefs[KEY_TV_PERFORMANCE_MODE] ?: defaultTvPerformanceMode,
                lowRenderMode = prefs[KEY_LOW_RENDER_MODE] ?: false,
                themeMode = themeMode,
                defaultVideoQuality = defaultQuality,
                preferredAudioLanguage = preferredAudio,
                preferredSubtitleLanguage = preferredSubtitle,
                subtitleTextScale = subtitleScale,
                subtitleStylePreset = subtitleStyle,
                autoLaunchNativePlayer = prefs[KEY_AUTO_LAUNCH_NATIVE_PLAYER] ?: true,
                tmdbApiKey = prefs[KEY_TMDB_API_KEY].orEmpty(),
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

    suspend fun setLowRenderMode(enabled: Boolean) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_LOW_RENDER_MODE] = enabled
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    suspend fun setDefaultVideoQuality(quality: DefaultVideoQuality) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_DEFAULT_QUALITY] = quality.name
        }
    }

    suspend fun setPreferredAudioLanguage(language: PreferredAudioLanguage) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_PREFERRED_AUDIO] = language.name
        }
    }

    suspend fun setPreferredSubtitleLanguage(language: PreferredSubtitleLanguage) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_PREFERRED_SUBTITLE] = language.name
        }
    }

    suspend fun setSubtitleTextScale(scale: SubtitleTextScale) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_SUBTITLE_SCALE] = scale.name
        }
    }

    suspend fun setSubtitleStylePreset(preset: SubtitleStylePreset) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_SUBTITLE_STYLE] = preset.name
        }
    }

    suspend fun setAutoLaunchNativePlayer(enabled: Boolean) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_AUTO_LAUNCH_NATIVE_PLAYER] = enabled
        }
    }

    suspend fun setTmdbApiKey(apiKey: String) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_TMDB_API_KEY] = apiKey.trim()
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
        private val KEY_DEFAULT_QUALITY = stringPreferencesKey("default_video_quality")
        private val KEY_PREFERRED_AUDIO = stringPreferencesKey("preferred_audio_language")
        private val KEY_PREFERRED_SUBTITLE = stringPreferencesKey("preferred_subtitle_language")
        private val KEY_SUBTITLE_SCALE = stringPreferencesKey("subtitle_text_scale")
        private val KEY_SUBTITLE_STYLE = stringPreferencesKey("subtitle_style_preset")
        private val KEY_AUTO_LAUNCH_NATIVE_PLAYER = booleanPreferencesKey("auto_launch_native_player")
        private val KEY_TMDB_API_KEY = stringPreferencesKey("tmdb_api_key")
        private val KEY_LOW_RENDER_MODE = booleanPreferencesKey("low_render_mode")
        private val KEY_PRELOADED_SEEDED = booleanPreferencesKey("preloaded_seeded")
        private val KEY_PRELOADED_SEED_VERSION = intPreferencesKey("preloaded_seed_version")
    }
}
