package com.streamflow.app.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun comparesSemanticVersionsCorrectly() {
        assertTrue(AppUpdateChecker.compareVersions("0.16.4", "0.16.3") > 0)
        assertTrue(AppUpdateChecker.compareVersions("v1.0.0", "0.16.9") > 0)
        assertEquals(0, AppUpdateChecker.compareVersions("v0.16.3", "0.16.3"))
        assertTrue(AppUpdateChecker.compareVersions("0.16.2", "0.16.3") < 0)
    }

    @Test
    fun parsesUpdateAvailableWithApkAsset() {
        val json = """
            {
              "tag_name": "v0.17.0",
              "html_url": "https://github.com/mohitwarke/StreamFlow/releases/tag/v0.17.0",
              "body": "Bug fixes and faster startup",
              "assets": [
                {
                  "name": "StreamFlow-v0.17.0.apk",
                  "browser_download_url": "https://github.com/mohitwarke/StreamFlow/releases/download/v0.17.0/StreamFlow-v0.17.0.apk"
                },
                {
                  "name": "StreamFlow-v0.17.0.apk.sha256",
                  "browser_download_url": "https://github.com/mohitwarke/StreamFlow/releases/download/v0.17.0/StreamFlow-v0.17.0.apk.sha256"
                }
              ]
            }
        """.trimIndent()

        val result = AppUpdateChecker.parseLatestRelease(json, "0.16.3")
        assertTrue(result is AppUpdateResult.UpdateAvailable)
        val available = result as AppUpdateResult.UpdateAvailable
        assertEquals("0.17.0", available.latestVersion)
        assertEquals("0.16.3", available.currentVersion)
        assertEquals("Bug fixes and faster startup", available.releaseNotes)
        assertTrue(available.apkDownloadUrl!!.endsWith(".apk"))
        assertTrue(available.apkSha256Url!!.endsWith(".apk.sha256"))
    }

    @Test
    fun returnsUpToDateWhenVersionMatchesOrIsNewer() {
        val json = """{ "tag_name": "v0.16.3", "html_url": "https://example.com" }"""
        val result = AppUpdateChecker.parseLatestRelease(json, "0.16.3")
        assertTrue(result is AppUpdateResult.UpToDate)
    }
}
