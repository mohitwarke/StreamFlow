package com.streamflow.app.core.common

import android.webkit.WebView

data class WebViewDiagnosticsInfo(
    val packageName: String,
    val versionName: String,
    val majorVersion: Int?,
) {
    val isOutdatedForModernSpas: Boolean
        get() = majorVersion != null && majorVersion < 90

    val summary: String
        get() = "$versionName ($packageName)"
}

object WebViewDiagnostics {

    fun inspect(): WebViewDiagnosticsInfo {
        val pkg = runCatching { WebView.getCurrentWebViewPackage() }.getOrNull()
        val packageName = pkg?.packageName ?: "Unknown"
        val versionName = pkg?.versionName ?: "Unknown"
        val major = versionName.substringBefore('.').toIntOrNull()
        return WebViewDiagnosticsInfo(
            packageName = packageName,
            versionName = versionName,
            majorVersion = major,
        )
    }
}
