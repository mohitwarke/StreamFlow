package com.streamflow.app.data.model

enum class UserAgentMode(val label: String, val description: String) {
    DESKTOP("Desktop (TV Default)", "Loads full desktop layouts best suited for 16:9 TVs"),
    MOBILE("Mobile", "Loads compact mobile web layouts"),
}

enum class AppThemeMode(val label: String, val description: String) {
    AMOLED_BLACK("AMOLED Black (Default)", "Pure #000000 black background for high contrast and OLED/TV screens"),
    DARK_SLATE("Dark Slate", "Deep navy-slate dark theme"),
}

data class BrowserPreferences(
    val userAgentMode: UserAgentMode = UserAgentMode.DESKTOP,
    val blockPopups: Boolean = true,
    val clearCacheOnExit: Boolean = false,
    val tvPerformanceMode: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.AMOLED_BLACK,
)
