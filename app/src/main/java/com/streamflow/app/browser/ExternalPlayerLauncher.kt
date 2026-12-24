package com.streamflow.app.browser

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URI

object ExternalPlayerLauncher {

    private const val VLC_PACKAGE = "org.videolan.vlc"

    private val DIRECT_MEDIA_EXTENSIONS = listOf(".m3u8", ".mpd", ".mp4", ".webm", ".mkv")

    /**
     * Returns true only for direct HTTP(S) non-DRM media URLs (HLS/DASH/MP4/WebM/MKV).
     */
    fun isDirectMediaUrl(rawUrl: String?): Boolean {
        if (!BrowserPolicy.isNavigationAllowed(rawUrl)) return false
        val path = try {
            URI(rawUrl!!.trim()).path?.lowercase().orEmpty()
        } catch (_: Exception) {
            return false
        }
        return DIRECT_MEDIA_EXTENSIONS.any { ext -> path.endsWith(ext) }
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
     * Returns true if an external player Activity was started.
     */
    fun launch(
        context: Context,
        mediaUrl: String,
        title: String,
        userAgent: String,
    ): Boolean {
        if (!BrowserPolicy.isNavigationAllowed(mediaUrl)) return false
        val uri = Uri.parse(mediaUrl)
        val mime = mimeTypeFor(mediaUrl)

        val baseIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            putExtra("title", title)
            putExtra("headers", arrayOf("User-Agent", userAgent))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val vlcIntent = Intent(baseIntent).apply { setPackage(VLC_PACKAGE) }
        if (vlcIntent.resolveActivity(context.packageManager) != null) {
            return runCatching {
                context.startActivity(vlcIntent)
                true
            }.getOrDefault(false)
        }

        if (baseIntent.resolveActivity(context.packageManager) != null) {
            val chooser = Intent.createChooser(baseIntent, "Open video with").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(chooser)
                true
            }.getOrDefault(false)
        }

        return false
    }
}
