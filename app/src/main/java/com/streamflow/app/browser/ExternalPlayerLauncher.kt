package com.streamflow.app.browser

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URI

object ExternalPlayerLauncher {

    private const val VLC_PACKAGE = "org.videolan.vlc"

    private val DIRECT_MEDIA_EXTENSIONS = listOf(".m3u8", ".mpd", ".mp4", ".webm", ".mkv")

    /**
     * Returns true for direct HTTP(S) non-DRM media stream URLs (HLS/DASH/MP4/WebM/MKV).
     */
    fun isDirectMediaUrl(rawUrl: String?): Boolean {
        if (!BrowserPolicy.isNavigationAllowed(rawUrl)) return false
        val uri = try {
            URI(rawUrl!!.trim())
        } catch (_: Exception) {
            return false
        }
        val path = uri.path?.lowercase().orEmpty()
        val query = uri.query?.lowercase().orEmpty()
        if (DIRECT_MEDIA_EXTENSIONS.any { ext -> path.endsWith(ext) }) return true
        if (path.contains(".m3u8") || path.contains(".mpd") || path.contains(".mp4")) return true
        if (query.contains("format=m3u8") || query.contains("mime=video")) return true
        return false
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
     * Hands off a direct non-DRM media stream to VLC if installed, or Android's video player chooser.
     * Uses wildcard video MIME type so VLC, MX Player, Nova, and other Android video players always appear.
     */
    fun launch(
        context: Context,
        mediaUrl: String,
        title: String,
        userAgent: String,
    ): Boolean {
        if (!BrowserPolicy.isNavigationAllowed(mediaUrl)) return false
        val uri = Uri.parse(mediaUrl)

        val baseIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            putExtra("title", title)
            putExtra("headers", arrayOf("User-Agent", userAgent))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val vlcIntent = Intent(baseIntent).apply { setPackage(VLC_PACKAGE) }
        try {
            context.startActivity(vlcIntent)
            return true
        } catch (_: ActivityNotFoundException) {
            // VLC not installed; fall back to system video player chooser.
        } catch (_: Exception) {
            // Fall back to system chooser.
        }

        return try {
            val chooser = Intent.createChooser(baseIntent, "Open video with").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }
}
