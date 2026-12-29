package com.streamflow.app.core.common

import com.streamflow.app.BuildConfig
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed class AppUpdateResult {
    data class UpToDate(val currentVersion: String) : AppUpdateResult()

    data class UpdateAvailable(
        val currentVersion: String,
        val latestVersion: String,
        val releaseNotes: String?,
        val releaseUrl: String,
        val apkDownloadUrl: String?,
        val apkSha256Url: String? = null,
    ) : AppUpdateResult()

    data class NoReleasesFound(val currentVersion: String) : AppUpdateResult()

    data class Error(val message: String) : AppUpdateResult()
}

/**
 * Lightweight zero-dependency GitHub Releases update checker.
 */
object AppUpdateChecker {
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/mohitwarke/StreamFlow/releases/latest"
    private const val TIMEOUT_MS = 8_000

    suspend fun checkLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): AppUpdateResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "StreamFlow/$currentVersion")
            }
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val body = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
                    parseLatestRelease(body, currentVersion)
                }
                HttpURLConnection.HTTP_NOT_FOUND -> AppUpdateResult.NoReleasesFound(currentVersion)
                else -> AppUpdateResult.Error("Update server returned HTTP $code")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            AppUpdateResult.Error("Couldn't reach GitHub to check for updates.")
        } finally {
            connection?.disconnect()
        }
    }

    internal fun parseLatestRelease(
        rawJson: String,
        currentVersion: String,
    ): AppUpdateResult {
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: return AppUpdateResult.Error("Invalid update response.")
        val rawTag = root.optString("tag_name").trim()
        val latestVersion = normalizeVersion(rawTag)
        if (latestVersion.isEmpty()) {
            return AppUpdateResult.Error("Latest release tag is missing.")
        }
        val releaseUrl = root.optString("html_url").trim()
            .ifBlank { "https://github.com/mohitwarke/StreamFlow/releases/latest" }
        val notes = root.optString("body").trim().takeIf { it.isNotEmpty() }

        var apkUrl: String? = null
        var sha256Url: String? = null
        val assets = root.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name").lowercase()
                val downloadUrl = asset.optString("browser_download_url").trim()
                if (!downloadUrl.startsWith("https://", ignoreCase = true)) continue
                if (apkUrl == null && name.endsWith(".apk")) {
                    apkUrl = downloadUrl
                } else if (sha256Url == null && (name.endsWith(".apk.sha256") || name.endsWith(".sha256"))) {
                    sha256Url = downloadUrl
                }
            }
        }

        return if (compareVersions(latestVersion, normalizeVersion(currentVersion)) > 0) {
            AppUpdateResult.UpdateAvailable(
                currentVersion = normalizeVersion(currentVersion),
                latestVersion = latestVersion,
                releaseNotes = notes,
                releaseUrl = releaseUrl,
                apkDownloadUrl = apkUrl,
                apkSha256Url = sha256Url,
            )
        } else {
            AppUpdateResult.UpToDate(normalizeVersion(currentVersion))
        }
    }

    internal fun normalizeVersion(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
    }

    internal fun compareVersions(a: String, b: String): Int {
        val partsA = normalizeVersion(a).split('.').map { it.toIntOrNull() ?: 0 }
        val partsB = normalizeVersion(b).split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
