package com.streamflow.app.data.model

enum class UserAgentMode(val label: String, val description: String) {
    DESKTOP("Desktop (TV Default)", "Loads full desktop layouts best suited for 16:9 TVs"),
    MOBILE("Mobile", "Loads compact mobile web layouts"),
}

data class BrowserPreferences(
    val userAgentMode: UserAgentMode = UserAgentMode.DESKTOP,
    val blockPopups: Boolean = true,
    val clearCacheOnExit: Boolean = false,
    val tvPerformanceMode: Boolean = true,
)
