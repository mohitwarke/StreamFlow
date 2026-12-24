package com.streamflow.app.browser

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URI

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
     * Hands off a direct non-DRM media stream to an external video player via Android's chooser
     * so the user can always see and pick VLC, MX Player, Nova, etc.
     */
    fun launch(
        context: Context,
        mediaUrl: String,
        title: String,
        refererUrl: String? = null,
        userAgent: String? = null,
    ): Boolean {
        if (!BrowserPolicy.isNavigationAllowed(mediaUrl)) return false
        val uri = Uri.parse(mediaUrl)

        val headersList = mutableListOf<String>()
        if (!refererUrl.isNullOrBlank()) {
            headersList.add("Referer")
            headersList.add(refererUrl)
        }
        if (!userAgent.isNullOrBlank()) {
            headersList.add("User-Agent")
            headersList.add(userAgent)
        }

        val targetIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndTypeAndNormalize(uri, "video/*")
            putExtra("title", title)
            if (!refererUrl.isNullOrBlank()) {
                putExtra("http-referrer", refererUrl)
                putExtra("Referer", refererUrl)
            }
            if (headersList.isNotEmpty()) {
                putExtra("headers", headersList.toTypedArray())
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            val chooser = Intent.createChooser(targetIntent, "Open video with").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }
}
