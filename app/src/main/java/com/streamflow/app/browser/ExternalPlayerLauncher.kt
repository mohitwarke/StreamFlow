package com.streamflow.app.browser

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import java.net.URI

data class InstalledVideoPlayer(
    val label: String,
    val packageName: String,
    val activityName: String,
)

object ExternalPlayerLauncher {

    private val DIRECT_MEDIA_EXTENSIONS = listOf(".m3u8", ".mpd", ".mp4", ".webm", ".mkv")
    private val SEGMENT_HINTS = listOf("seg-", "segment", "chunk", "init.mp4", "frag", "bytestart=", "range=")

    /**
     * Returns true for playable direct HTTP(S) non-DRM media streams, excluding short HLS/DASH fragments.
     */
    fun isDirectMediaUrl(rawUrl: String?): Boolean {
        if (!BrowserPolicy.isNavigationAllowed(rawUrl)) return false
        val trimmed = rawUrl!!.trim()
        val lower = trimmed.lowercase()
        if (SEGMENT_HINTS.any { hint -> lower.contains(hint) }) return false

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return false
        }
        val path = uri.path?.lowercase().orEmpty()
        val query = uri.query?.lowercase().orEmpty()
        if (DIRECT_MEDIA_EXTENSIONS.any { ext -> path.endsWith(ext) }) return true
        if (path.contains(".m3u8") || path.contains(".mpd")) return true
        if (query.contains("format=m3u8") || query.contains("mime=video")) return true
        return false
    }

    /**
     * Master playlists (.m3u8 / .mpd) take priority over standalone .mp4/.webm files so HLS/DASH
     * sub-segments don't overwrite the main playable stream URL.
     */
    fun isMasterPlaylist(rawUrl: String?): Boolean {
        val lower = rawUrl?.lowercase().orEmpty()
        return lower.contains(".m3u8") || lower.contains(".mpd")
    }

    fun mimeTypeFor(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains(".m3u8") -> "application/x-mpegURL"
            lower.contains(".mpd") -> "application/dash+xml"
            lower.contains(".webm") -> "video/webm"
            lower.contains(".mkv") -> "video/x-matroska"
            else -> "video/mp4"
        }
    }

    /**
     * Queries installed external video player apps so StreamFlow can show its own high-contrast
     * AMOLED picker dialog instead of Android TV's unreadable system chooser.
     */
    @Suppress("DEPRECATION")
    fun queryInstalledPlayers(context: Context): List<InstalledVideoPlayer> {
        val probe = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("https://example.com/video.mp4"), "video/*")
        }
        val pm = context.packageManager
        val resolved = runCatching {
            pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList())

        return resolved
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { info ->
                InstalledVideoPlayer(
                    label = info.loadLabel(pm).toString().ifBlank { info.activityInfo.packageName },
                    packageName = info.activityInfo.packageName,
                    activityName = info.activityInfo.name,
                )
            }
            .sortedBy { if (it.packageName == "org.videolan.vlc") "0_${it.label}" else "1_${it.label}" }
    }

    fun launch(
        context: Context,
        stream: DetectedMediaStream,
        title: String,
        targetPlayer: InstalledVideoPlayer? = null,
    ): Boolean {
        if (!BrowserPolicy.isNavigationAllowed(stream.url)) return false
        val uri = Uri.parse(stream.url)

        val headersList = mutableListOf<String>()
        if (!stream.refererUrl.isNullOrBlank()) {
            headersList.add("Referer")
            headersList.add(stream.refererUrl)
        }
        if (!stream.originUrl.isNullOrBlank()) {
            headersList.add("Origin")
            headersList.add(stream.originUrl)
        }
        if (!stream.cookieHeader.isNullOrBlank()) {
            headersList.add("Cookie")
            headersList.add(stream.cookieHeader)
        }
        headersList.add("User-Agent")
        headersList.add(stream.userAgent)

        val targetIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndTypeAndNormalize(uri, "video/*")
            putExtra("title", title)
            if (!stream.refererUrl.isNullOrBlank()) {
                putExtra("http-referrer", stream.refererUrl)
                putExtra("Referer", stream.refererUrl)
            }
            putExtra("headers", headersList.toTypedArray())
            if (targetPlayer != null) {
                component = ComponentName(targetPlayer.packageName, targetPlayer.activityName)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            if (targetPlayer != null) {
                context.startActivity(targetIntent)
            } else {
                val chooser = Intent.createChooser(targetIntent, "Open video with").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
