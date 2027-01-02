package com.streamflow.app.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.streamflow.app.BuildConfig
import com.streamflow.app.core.backup.BackupPreferences
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.data.model.AppThemeMode
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.DefaultVideoQuality
import com.streamflow.app.data.model.PreferredAudioLanguage
import com.streamflow.app.data.model.PreferredSubtitleLanguage
import com.streamflow.app.data.model.SubtitleStylePreset
import com.streamflow.app.data.model.SubtitleTextScale
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.integrations.debrid.DebridProviders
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
    private val defaultThemeMode = when (defaultFormFactor) {
        DeviceFormFactor.MOBILE -> AppThemeMode.AMOLED_BLACK
        DeviceFormFactor.TV -> AppThemeMode.APPLE_TV_CHARCOAL
    }
    private val defaultClearCacheOnExit = defaultFormFactor == DeviceFormFactor.TV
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
            val themeMode = AppThemeMode.entries.find { it.name == themeName } ?: defaultThemeMode
            val defaultQuality = DefaultVideoQuality.entries.find { it.name == prefs[KEY_DEFAULT_QUALITY] }
                ?: DefaultVideoQuality.AUTO
            val preferredAudio = PreferredAudioLanguage.entries.find { it.name == prefs[KEY_PREFERRED_AUDIO] }
                ?: PreferredAudioLanguage.AUTO
            val preferredSubtitle = PreferredSubtitleLanguage.entries.find { it.name == prefs[KEY_PREFERRED_SUBTITLE] }
                ?: PreferredSubtitleLanguage.ENGLISH
            val subtitleScale = SubtitleTextScale.entries.find { it.name == prefs[KEY_SUBTITLE_SCALE] }
                ?: SubtitleTextScale.MEDIUM
            val subtitleStyle = SubtitleStylePreset.entries.find { it.name == prefs[KEY_SUBTITLE_STYLE] }
                ?: SubtitleStylePreset.WHITE_TRANSLUCENT
            BrowserPreferences(
                userAgentMode = userAgent,
                blockPopups = prefs[KEY_BLOCK_POPUPS] ?: true,
                clearCacheOnExit = prefs[KEY_CLEAR_CACHE_ON_EXIT] ?: defaultClearCacheOnExit,
                tvPerformanceMode = prefs[KEY_TV_PERFORMANCE_MODE] ?: defaultTvPerformanceMode,
                lowRenderMode = prefs[KEY_LOW_RENDER_MODE] ?: false,
                screenTransitions = prefs[KEY_SCREEN_TRANSITIONS] ?: true,
                sidebarHintShown = prefs[KEY_SIDEBAR_HINT_SHOWN] ?: false,
                themeMode = themeMode,
                defaultVideoQuality = defaultQuality,
                preferredAudioLanguage = preferredAudio,
                preferredSubtitleLanguage = preferredSubtitle,
                subtitleTextScale = subtitleScale,
                subtitleStylePreset = subtitleStyle,
                autoLaunchNativePlayer = prefs[KEY_AUTO_LAUNCH_NATIVE_PLAYER] ?: true,
                tmdbApiKey = BuildConfig.TMDB_API_KEY,
                disabledScraperIds = prefs[KEY_DISABLED_SCRAPER_IDS]
                    ?: setOf(com.streamflow.app.integrations.scrapers.TORRENTIO_SCRAPER_ID),
                debridApiKeys = readDebridApiKeys(prefs),
                preferredDebridProviderId = DebridProviders.byId(prefs[KEY_PREFERRED_DEBRID_PROVIDER])?.id.orEmpty(),
                enabledPluginIds = prefs[KEY_ENABLED_PLUGIN_IDS].orEmpty(),
                pluginStateJson = prefs[KEY_PLUGIN_STATE_JSON].orEmpty(),
                searchHistory = prefs[KEY_SEARCH_HISTORY]
                    ?.split('\n')
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    .orEmpty(),
                seriesAudioTrackPrefs = parseSeriesTrackPrefs(prefs[KEY_SERIES_AUDIO_PREFS]),
                seriesSubtitleTrackPrefs = parseSeriesTrackPrefs(prefs[KEY_SERIES_SUBTITLE_PREFS]),
                hasTraktCredentials = !prefs[KEY_TRAKT_CLIENT_ID].isNullOrBlank() &&
                    !prefs[KEY_TRAKT_CLIENT_SECRET].isNullOrBlank(),
                traktConnected = !prefs[KEY_TRAKT_ACCESS_TOKEN].isNullOrBlank(),
                traktUsername = prefs[KEY_TRAKT_USERNAME]?.takeIf { it.isNotBlank() },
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

    suspend fun setScreenTransitions(enabled: Boolean) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_SCREEN_TRANSITIONS] = enabled
        }
    }

    suspend fun setSidebarHintShown(shown: Boolean) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_SIDEBAR_HINT_SHOWN] = shown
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

    suspend fun setScraperEnabled(scraperId: String, enabled: Boolean) {
        context.streamFlowDataStore.edit { prefs ->
            val current = prefs[KEY_DISABLED_SCRAPER_IDS]
                ?: setOf(com.streamflow.app.integrations.scrapers.TORRENTIO_SCRAPER_ID)
            prefs[KEY_DISABLED_SCRAPER_IDS] = if (enabled) current - scraperId else current + scraperId
        }
    }

    suspend fun setDebridApiKey(providerId: String, apiKey: String) {
        val provider = DebridProviders.byId(providerId) ?: return
        val key = debridPreferenceKey(provider.id) ?: return
        context.streamFlowDataStore.edit { prefs ->
            val hadAnyKey = DebridProviders.all.any { candidate ->
                val candidateKey = debridPreferenceKey(candidate.id)
                candidateKey != null && prefs[candidateKey]?.isNotBlank() == true
            }
            val hadKeyForProvider = prefs[key]?.isNotBlank() == true
            val trimmed = apiKey.trim()
            prefs[key] = trimmed
            val hasKeyForProvider = trimmed.isNotEmpty()
            val hasAnyKey = if (hasKeyForProvider) {
                true
            } else {
                DebridProviders.all.any { candidate ->
                    val candidateKey = debridPreferenceKey(candidate.id)
                    candidateKey != null && prefs[candidateKey]?.isNotBlank() == true
                }
            }
            val disabled = prefs[KEY_DISABLED_SCRAPER_IDS]
                ?: setOf(com.streamflow.app.integrations.scrapers.TORRENTIO_SCRAPER_ID)
            prefs[KEY_DISABLED_SCRAPER_IDS] = when {
                hasAnyKey && !hadAnyKey -> disabled - com.streamflow.app.integrations.scrapers.TORRENTIO_SCRAPER_ID
                !hasAnyKey && hadAnyKey -> disabled + com.streamflow.app.integrations.scrapers.TORRENTIO_SCRAPER_ID
                else -> disabled
            }
            if (hasKeyForProvider) {
                val preferred = DebridProviders.byId(prefs[KEY_PREFERRED_DEBRID_PROVIDER])?.id
                if (preferred == null) prefs[KEY_PREFERRED_DEBRID_PROVIDER] = provider.id
            } else if (hadKeyForProvider) {
                val preferred = DebridProviders.byId(prefs[KEY_PREFERRED_DEBRID_PROVIDER])?.id
                if (preferred == provider.id || preferred == null) {
                    val next = DebridProviders.all.firstOrNull { candidate ->
                        val candidateKey = debridPreferenceKey(candidate.id)
                        candidateKey != null && prefs[candidateKey]?.isNotBlank() == true
                    }
                    prefs[KEY_PREFERRED_DEBRID_PROVIDER] = next?.id.orEmpty()
                }
            }
        }
    }

    suspend fun setPreferredDebridProvider(providerId: String) {
        context.streamFlowDataStore.edit { prefs ->
            val provider = DebridProviders.byId(providerId) ?: return@edit
            val key = debridPreferenceKey(provider.id) ?: return@edit
            if (prefs[key]?.isNotBlank() == true) {
                prefs[KEY_PREFERRED_DEBRID_PROVIDER] = provider.id
            }
        }
    }

    suspend fun setPluginEnabled(pluginId: String, enabled: Boolean) {
        context.streamFlowDataStore.edit { prefs ->
            val current = prefs[KEY_ENABLED_PLUGIN_IDS].orEmpty()
            prefs[KEY_ENABLED_PLUGIN_IDS] = if (enabled) current + pluginId else current - pluginId
        }
    }

    suspend fun getPluginStateJson(): String = preferencesFlow.first().pluginStateJson

    suspend fun setPluginStateJson(raw: String) {
        context.streamFlowDataStore.edit { prefs ->
            if (raw.isBlank()) prefs.remove(KEY_PLUGIN_STATE_JSON) else prefs[KEY_PLUGIN_STATE_JSON] = raw
        }
    }

    private fun readDebridApiKeys(prefs: Preferences): Map<String, String> =
        DebridProviders.all.mapNotNull { provider ->
            val key = debridPreferenceKey(provider.id) ?: return@mapNotNull null
            val value = prefs[key]?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            provider.id to value
        }.toMap()

    private fun debridPreferenceKey(providerId: String): Preferences.Key<String>? = when (providerId) {
        DebridProviders.RealDebrid.id -> KEY_DEBRID_REAL_DEBRID_API_KEY
        DebridProviders.Premiumize.id -> KEY_DEBRID_PREMIUMIZE_API_KEY
        DebridProviders.Torbox.id -> KEY_DEBRID_TORBOX_API_KEY
        else -> null
    }

    suspend fun addSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        context.streamFlowDataStore.edit { prefs ->
            val current = prefs[KEY_SEARCH_HISTORY]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            val updated = (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) })
                .take(MAX_SEARCH_HISTORY)
            prefs[KEY_SEARCH_HISTORY] = updated.joinToString("\n")
        }
    }

    suspend fun removeSearchQuery(query: String) {
        val clean = query.trim()
        context.streamFlowDataStore.edit { prefs ->
            val current = prefs[KEY_SEARCH_HISTORY]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() && !it.equals(clean, ignoreCase = true) }
                .orEmpty()
            prefs[KEY_SEARCH_HISTORY] = current.joinToString("\n")
        }
    }

    suspend fun clearSearchHistory() {
        context.streamFlowDataStore.edit { prefs ->
            prefs.remove(KEY_SEARCH_HISTORY)
        }
    }

    suspend fun setSeriesTrackPreference(
        seriesKey: String,
        audioLabel: String? = null,
        subtitleLabel: String? = null,
    ) {
        val key = seriesKey.trim()
        if (key.isEmpty()) return
        context.streamFlowDataStore.edit { prefs ->
            if (audioLabel != null) {
                val updated = updateSeriesTrackPrefSet(prefs[KEY_SERIES_AUDIO_PREFS], key, audioLabel)
                if (updated.isEmpty()) prefs.remove(KEY_SERIES_AUDIO_PREFS) else prefs[KEY_SERIES_AUDIO_PREFS] = updated
            }
            if (subtitleLabel != null) {
                val updated = updateSeriesTrackPrefSet(prefs[KEY_SERIES_SUBTITLE_PREFS], key, subtitleLabel)
                if (updated.isEmpty()) prefs.remove(KEY_SERIES_SUBTITLE_PREFS) else prefs[KEY_SERIES_SUBTITLE_PREFS] = updated
            }
        }
    }

    /**
     * Applies only non-secret preferences from an imported backup. TMDB/Debrid keys and plugin
     * runtime state are intentionally never touched by restore.
     */
    suspend fun applyBackupPreferences(backup: BackupPreferences) {
        context.streamFlowDataStore.edit { prefs ->
            backup.userAgentMode?.let { name ->
                UserAgentMode.entries.find { it.name == name }?.let { prefs[KEY_USER_AGENT_MODE] = it.name }
            }
            backup.blockPopups?.let { prefs[KEY_BLOCK_POPUPS] = it }
            backup.clearCacheOnExit?.let { prefs[KEY_CLEAR_CACHE_ON_EXIT] = it }
            backup.tvPerformanceMode?.let { prefs[KEY_TV_PERFORMANCE_MODE] = it }
            backup.lowRenderMode?.let { prefs[KEY_LOW_RENDER_MODE] = it }
            backup.screenTransitions?.let { prefs[KEY_SCREEN_TRANSITIONS] = it }
            backup.themeMode?.let { name ->
                AppThemeMode.entries.find { it.name == name }?.let { prefs[KEY_THEME_MODE] = it.name }
            }
            backup.defaultVideoQuality?.let { name ->
                DefaultVideoQuality.entries.find { it.name == name }?.let { prefs[KEY_DEFAULT_QUALITY] = it.name }
            }
            backup.preferredAudioLanguage?.let { name ->
                PreferredAudioLanguage.entries.find { it.name == name }
                    ?.let { prefs[KEY_PREFERRED_AUDIO] = it.name }
            }
            backup.preferredSubtitleLanguage?.let { name ->
                PreferredSubtitleLanguage.entries.find { it.name == name }
                    ?.let { prefs[KEY_PREFERRED_SUBTITLE] = it.name }
            }
            backup.subtitleTextScale?.let { name ->
                SubtitleTextScale.entries.find { it.name == name }
                    ?.let { prefs[KEY_SUBTITLE_SCALE] = it.name }
            }
            backup.subtitleStylePreset?.let { name ->
                SubtitleStylePreset.entries.find { it.name == name }
                    ?.let { prefs[KEY_SUBTITLE_STYLE] = it.name }
            }
            backup.autoLaunchNativePlayer?.let { prefs[KEY_AUTO_LAUNCH_NATIVE_PLAYER] = it }
            backup.disabledScraperIds?.let { ids ->
                prefs[KEY_DISABLED_SCRAPER_IDS] = ids.filter { it.isNotBlank() }.take(64).toSet()
            }
            backup.enabledPluginIds?.let { ids ->
                val cleaned = ids.filter { it.isNotBlank() }.take(64).toSet()
                if (cleaned.isEmpty()) prefs.remove(KEY_ENABLED_PLUGIN_IDS) else prefs[KEY_ENABLED_PLUGIN_IDS] = cleaned
            }
            backup.searchHistory?.let { history ->
                val cleaned = history.map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_SEARCH_HISTORY)
                if (cleaned.isEmpty()) prefs.remove(KEY_SEARCH_HISTORY) else prefs[KEY_SEARCH_HISTORY] = cleaned.joinToString("\n")
            }
            if (backup.seriesAudioTrackPrefs.isNotEmpty()) {
                var updated = emptySet<String>()
                backup.seriesAudioTrackPrefs.entries.take(MAX_SERIES_TRACK_PREFS).forEach { (seriesKey, label) ->
                    updated = updateSeriesTrackPrefSet(updated, seriesKey, label)
                }
                if (updated.isEmpty()) prefs.remove(KEY_SERIES_AUDIO_PREFS) else prefs[KEY_SERIES_AUDIO_PREFS] = updated
            }
            if (backup.seriesSubtitleTrackPrefs.isNotEmpty()) {
                var updated = emptySet<String>()
                backup.seriesSubtitleTrackPrefs.entries.take(MAX_SERIES_TRACK_PREFS).forEach { (seriesKey, label) ->
                    updated = updateSeriesTrackPrefSet(updated, seriesKey, label)
                }
                if (updated.isEmpty()) prefs.remove(KEY_SERIES_SUBTITLE_PREFS) else prefs[KEY_SERIES_SUBTITLE_PREFS] = updated
            }
        }
    }

    suspend fun setTraktCredentials(clientId: String, clientSecret: String) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_TRAKT_CLIENT_ID] = clientId.trim()
            prefs[KEY_TRAKT_CLIENT_SECRET] = clientSecret.trim()
        }
    }

    /** Returns (clientId, clientSecret) or null when the user has not configured a Trakt app yet. */
    suspend fun traktCredentials(): Pair<String, String>? {
        val prefs = context.streamFlowDataStore.data.catch { emit(emptyPreferences()) }.first()
        val id = prefs[KEY_TRAKT_CLIENT_ID]?.trim().orEmpty()
        val secret = prefs[KEY_TRAKT_CLIENT_SECRET]?.trim().orEmpty()
        return if (id.isNotEmpty() && secret.isNotEmpty()) id to secret else null
    }

    suspend fun saveTraktSession(
        accessToken: String,
        refreshToken: String,
        expiresAtMillis: Long,
        username: String?,
    ) {
        context.streamFlowDataStore.edit { prefs ->
            prefs[KEY_TRAKT_ACCESS_TOKEN] = accessToken
            prefs[KEY_TRAKT_REFRESH_TOKEN] = refreshToken
            prefs[KEY_TRAKT_EXPIRES_AT] = expiresAtMillis
            if (!username.isNullOrBlank()) prefs[KEY_TRAKT_USERNAME] = username
        }
    }

    suspend fun clearTraktSession() {
        context.streamFlowDataStore.edit { prefs ->
            prefs.remove(KEY_TRAKT_ACCESS_TOKEN)
            prefs.remove(KEY_TRAKT_REFRESH_TOKEN)
            prefs.remove(KEY_TRAKT_EXPIRES_AT)
            prefs.remove(KEY_TRAKT_USERNAME)
        }
    }

    suspend fun readTraktSession(): TraktStoredSession? {
        val prefs = context.streamFlowDataStore.data.catch { emit(emptyPreferences()) }.first()
        val clientId = prefs[KEY_TRAKT_CLIENT_ID]?.trim().orEmpty()
        val clientSecret = prefs[KEY_TRAKT_CLIENT_SECRET]?.trim().orEmpty()
        val accessToken = prefs[KEY_TRAKT_ACCESS_TOKEN]?.trim().orEmpty()
        if (clientId.isEmpty() || clientSecret.isEmpty() || accessToken.isEmpty()) return null
        return TraktStoredSession(
            clientId = clientId,
            clientSecret = clientSecret,
            accessToken = accessToken,
            refreshToken = prefs[KEY_TRAKT_REFRESH_TOKEN]?.trim().orEmpty(),
            expiresAtMillis = prefs[KEY_TRAKT_EXPIRES_AT] ?: 0L,
            username = prefs[KEY_TRAKT_USERNAME]?.takeIf { it.isNotBlank() },
        )
    }

    data class TraktStoredSession(
        val clientId: String,
        val clientSecret: String,
        val accessToken: String,
        val refreshToken: String,
        val expiresAtMillis: Long,
        val username: String?,
    )

    private fun parseSeriesTrackPrefs(raw: Set<String>?): Map<String, String> {
        if (raw.isNullOrEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        raw.forEach { entry ->
            val idx = entry.indexOf(SERIES_PREF_DELIMITER)
            if (idx > 0 && idx < entry.length - 1) {
                val key = entry.substring(0, idx)
                val value = entry.substring(idx + 1)
                if (key.isNotBlank() && value.isNotBlank()) result[key] = value
            }
        }
        return result
    }

    private fun updateSeriesTrackPrefSet(existing: Set<String>?, key: String, value: String): Set<String> {
        val map = LinkedHashMap(parseSeriesTrackPrefs(existing))
        val cleanValue = value.trim()
        if (cleanValue.isEmpty()) map.remove(key) else map[key] = cleanValue
        while (map.size > MAX_SERIES_TRACK_PREFS) {
            val oldest = map.keys.firstOrNull() ?: break
            map.remove(oldest)
        }
        return map.entries.mapTo(LinkedHashSet()) { "${it.key}$SERIES_PREF_DELIMITER${it.value}" }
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
        private val KEY_DISABLED_SCRAPER_IDS = stringSetPreferencesKey("disabled_scraper_ids")
        private val KEY_LOW_RENDER_MODE = booleanPreferencesKey("low_render_mode")
        private val KEY_SCREEN_TRANSITIONS = booleanPreferencesKey("screen_transitions")
        private val KEY_SIDEBAR_HINT_SHOWN = booleanPreferencesKey("sidebar_hint_shown")
        private val KEY_PRELOADED_SEEDED = booleanPreferencesKey("preloaded_seeded")
        private val KEY_PRELOADED_SEED_VERSION = intPreferencesKey("preloaded_seed_version")
        private val KEY_DEBRID_REAL_DEBRID_API_KEY = stringPreferencesKey("debrid_realdebrid_api_key")
        private val KEY_DEBRID_PREMIUMIZE_API_KEY = stringPreferencesKey("debrid_premiumize_api_key")
        private val KEY_DEBRID_TORBOX_API_KEY = stringPreferencesKey("debrid_torbox_api_key")
        private val KEY_PREFERRED_DEBRID_PROVIDER = stringPreferencesKey("preferred_debrid_provider_id")
        private val KEY_ENABLED_PLUGIN_IDS = stringSetPreferencesKey("enabled_plugin_ids")
        private val KEY_PLUGIN_STATE_JSON = stringPreferencesKey("plugin_state_json")
        private val KEY_SEARCH_HISTORY = stringPreferencesKey("search_history")
        private val KEY_SERIES_AUDIO_PREFS = stringSetPreferencesKey("series_audio_track_prefs")
        private val KEY_SERIES_SUBTITLE_PREFS = stringSetPreferencesKey("series_subtitle_track_prefs")
        private val KEY_TRAKT_CLIENT_ID = stringPreferencesKey("trakt_client_id")
        private val KEY_TRAKT_CLIENT_SECRET = stringPreferencesKey("trakt_client_secret")
        private val KEY_TRAKT_ACCESS_TOKEN = stringPreferencesKey("trakt_access_token")
        private val KEY_TRAKT_REFRESH_TOKEN = stringPreferencesKey("trakt_refresh_token")
        private val KEY_TRAKT_EXPIRES_AT = androidx.datastore.preferences.core.longPreferencesKey("trakt_expires_at")
        private val KEY_TRAKT_USERNAME = stringPreferencesKey("trakt_username")
        private const val SERIES_PREF_DELIMITER = '\u001F'
        private const val MAX_SERIES_TRACK_PREFS = 150
        private const val MAX_SEARCH_HISTORY = 12
    }
}
