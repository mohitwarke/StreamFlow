package com.streamflow.app.data.model

enum class UserAgentMode(val label: String, val description: String) {
    DESKTOP("Desktop (TV Default)", "Loads full desktop layouts best suited for 16:9 TVs"),
    MOBILE("Mobile", "Loads compact mobile web layouts"),
}

enum class AppThemeMode(val label: String, val description: String) {
    AMOLED_BLACK("Pure Black (OLED)", "Pure #000000 black background (mobile default)"),
    APPLE_TV_CHARCOAL("Charcoal", "Static #111114 deep cinema graphite background (TV default)"),
    DARK_SLATE("Deep Slate", "Deep #0C1118 navy-slate dark background"),
    WARM_OBSIDIAN("Warm Obsidian", "Warm #120E0D theater charcoal background"),
}

enum class WebsiteRenderMode(val label: String, val description: String) {
    LITE_WEB("Lite Web", "Optimized WebView with Mali GPU saver & ad blocking (recommended for 2 GB RAM TVs)"),
    ORIGINAL_WEB("Original Web", "Unmodified website layout, animations, and effects"),
    NATIVE("Native", "Uses a native source adapter when available, falling back to Lite Web"),
}

enum class DefaultVideoQuality(val label: String, val maxHeight: Int?) {
    AUTO("Auto", null),
    Q_1080P("Up to 1080p", 1080),
    Q_720P("Up to 720p (Low-RAM)", 720),
    Q_480P("Up to 480p (Data Saver)", 480),
}

enum class PreferredAudioLanguage(val label: String, val languageCode: String?) {
    AUTO("Auto (Stream Default)", null),
    ENGLISH("English", "en"),
    HINDI("Hindi", "hi"),
    URDU("Urdu", "ur"),
    SPANISH("Spanish", "es"),
    JAPANESE("Japanese", "ja"),
    ARABIC("Arabic", "ar"),
}

enum class PreferredSubtitleLanguage(val label: String, val languageCode: String?) {
    OFF("Off", null),
    ENGLISH("English", "en"),
    HINDI("Hindi", "hi"),
    URDU("Urdu", "ur"),
    SPANISH("Spanish", "es"),
    ARABIC("Arabic", "ar"),
}

enum class SubtitleTextScale(val label: String, val fractionalSize: Float) {
    SMALL("Small", 0.042f),
    MEDIUM("Medium", 0.055f),
    LARGE("Large", 0.072f),
}

enum class SubtitleStylePreset(val label: String) {
    WHITE_TRANSLUCENT("White on Dark"),
    YELLOW_BLACK("Yellow on Black"),
    WHITE_OUTLINE("White Outlined"),
}

data class BrowserPreferences(
    val userAgentMode: UserAgentMode = UserAgentMode.DESKTOP,
    val blockPopups: Boolean = true,
    val clearCacheOnExit: Boolean = false,
    val tvPerformanceMode: Boolean = true,
    val lowRenderMode: Boolean = false,
    val screenTransitions: Boolean = true,
    val sidebarHintShown: Boolean = false,
    val themeMode: AppThemeMode = AppThemeMode.APPLE_TV_CHARCOAL,
    val defaultVideoQuality: DefaultVideoQuality = DefaultVideoQuality.AUTO,
    val preferredAudioLanguage: PreferredAudioLanguage = PreferredAudioLanguage.AUTO,
    val preferredSubtitleLanguage: PreferredSubtitleLanguage = PreferredSubtitleLanguage.ENGLISH,
    val subtitleTextScale: SubtitleTextScale = SubtitleTextScale.MEDIUM,
    val subtitleStylePreset: SubtitleStylePreset = SubtitleStylePreset.WHITE_TRANSLUCENT,
    val autoLaunchNativePlayer: Boolean = true,
    val tmdbApiKey: String = "",
    val disabledScraperIds: Set<String> = setOf(com.streamflow.app.integrations.scrapers.TORRENTIO_SCRAPER_ID),
    val debridApiKeys: Map<String, String> = emptyMap(),
    val preferredDebridProviderId: String = "",
    val enabledPluginIds: Set<String> = emptySet(),
    val pluginStateJson: String = "",
    val searchHistory: List<String> = emptyList(),
    val seriesAudioTrackPrefs: Map<String, String> = emptyMap(),
    val seriesSubtitleTrackPrefs: Map<String, String> = emptyMap(),
    val hasTraktCredentials: Boolean = false,
    val traktConnected: Boolean = false,
    val traktUsername: String? = null,
) {
    fun savedAudioTrackFor(seriesKey: String?): String? =
        seriesKey?.takeIf { it.isNotBlank() }?.let { seriesAudioTrackPrefs[it] }

    fun savedSubtitleTrackFor(seriesKey: String?): String? =
        seriesKey?.takeIf { it.isNotBlank() }?.let { seriesSubtitleTrackPrefs[it] }

    val hasTmdbApiKey: Boolean
        get() = tmdbApiKey.isNotBlank()

    val hasDebridKey: Boolean
        get() = debridApiKeys.values.any { it.isNotBlank() }
}
