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
    private val NON_VIDEO_PLAYLIST_HINTS = listOf("audio", "subtitle", "subtitles", "caption", "vtt", "thumb", "sprite")
    private val VARIANT_PLAYLIST_HINTS = listOf(
        "chunklist", "index-v", "2160p", "1440p", "1080p", "720p", "480p", "360p", "240p", "video_", "prog_index",
    )
    private val MASTER_PLAYLIST_HINTS = listOf("master", "playlist", "manifest")
    private val THUMBNAIL_VTT_HINTS = listOf("thumb", "sprite", "preview", "storyboard", "trickplay", "bif")

    /**
     * Returns true for playable direct HTTP(S) non-DRM media streams, excluding short HLS/DASH fragments
     * and audio/subtitle-only sub-playlists.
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
        val fileName = path.substringAfterLast('/')
        if ((path.contains(".m3u8") || path.contains(".mpd")) &&
            NON_VIDEO_PLAYLIST_HINTS.any { hint -> fileName.contains(hint) }
        ) {
            return false
        }

        val query = uri.query?.lowercase().orEmpty()
        if (DIRECT_MEDIA_EXTENSIONS.any { ext -> path.endsWith(ext) }) return true
        if (path.contains(".m3u8") || path.contains(".mpd")) return true
        if (query.contains("format=m3u8") || query.contains("mime=video")) return true
        return false
    }

    /**
     * Priority score for stream selection so a true adaptive master playlist (.m3u8/.mpd)
     * with all video qualities is NEVER overwritten by a single-resolution variant sub-playlist.
     */
    fun streamPriorityScore(rawUrl: String?): Int {
        if (rawUrl.isNullOrBlank()) return 0
        val lower = rawUrl.lowercase()
        val path = try {
            URI(rawUrl.trim()).path?.lowercase().orEmpty()
        } catch (_: Exception) {
            lower
        }
        val isPlaylist = path.contains(".m3u8") || path.contains(".mpd") || lower.contains("format=m3u8")
        if (!isPlaylist) return 1
        if (path.contains(".mpd") || MASTER_PLAYLIST_HINTS.any { path.contains(it) }) return 4
        if (VARIANT_PLAYLIST_HINTS.any { path.contains(it) }) return 2
        return 3
    }

    fun isMasterPlaylist(rawUrl: String?): Boolean = streamPriorityScore(rawUrl) >= 3

    /**
     * Detects external sidecar subtitle tracks (.vtt, .srt, .ass, .ssa, .ttml),
     * excluding video scrubbing thumbnail VTT sprites.
     */
    fun detectSubtitleTrack(rawUrl: String?): DetectedSubtitleTrack? {
        if (!BrowserPolicy.isNavigationAllowed(rawUrl)) return null
        val trimmed = rawUrl!!.trim()
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return null
        }
        val path = uri.path?.lowercase().orEmpty()
        val lower = trimmed.lowercase()
        if (THUMBNAIL_VTT_HINTS.any { hint -> lower.contains(hint) }) return null

        val mimeType = when {
            path.endsWith(".vtt") || lower.contains(".vtt?") -> "text/vtt"
            path.endsWith(".srt") || lower.contains(".srt?") -> "application/x-subrip"
            path.endsWith(".ass") || path.endsWith(".ssa") -> "text/x-ssa"
            path.endsWith(".ttml") || path.endsWith(".dfxp") -> "application/ttml+xml"
            else -> return null
        }

        val fileName = path.substringAfterLast('/').substringBeforeLast('.')
        val (langCode, label) = inferSubtitleLanguage(fileName, lower)
        return DetectedSubtitleTrack(
            url = trimmed,
            label = label,
            language = langCode,
            mimeType = mimeType,
        )
    }

    private fun inferSubtitleLanguage(fileName: String, fullLowerUrl: String): Pair<String?, String> {
        val haystack = "$fileName $fullLowerUrl"
        val patterns = listOf(
            Triple("en", "English", Regex("(^|[^a-z])(en|eng|english)([^a-z]|$)")),
            Triple("hi", "Hindi", Regex("(^|[^a-z])(hi|hin|hindi)([^a-z]|$)")),
            Triple("ur", "Urdu", Regex("(^|[^a-z])(ur|urd|urdu)([^a-z]|$)")),
            Triple("es", "Spanish", Regex("(^|[^a-z])(es|spa|spanish|espanol)([^a-z]|$)")),
            Triple("ar", "Arabic", Regex("(^|[^a-z])(ar|ara|arabic)([^a-z]|$)")),
            Triple("fr", "French", Regex("(^|[^a-z])(fr|fre|fra|french)([^a-z]|$)")),
            Triple("de", "German", Regex("(^|[^a-z])(de|ger|deu|german)([^a-z]|$)")),
            Triple("ja", "Japanese", Regex("(^|[^a-z])(ja|jpn|japanese)([^a-z]|$)")),
            Triple("ko", "Korean", Regex("(^|[^a-z])(ko|kor|korean)([^a-z]|$)")),
            Triple("pt", "Portuguese", Regex("(^|[^a-z])(pt|por|portuguese)([^a-z]|$)")),
        )
        for ((code, name, regex) in patterns) {
            if (regex.containsMatchIn(haystack)) return code to name
        }
        val cleanName = fileName
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .take(20)
            .replaceFirstChar { it.uppercase() }
            .ifBlank { "External Subtitles" }
        return null to cleanName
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
