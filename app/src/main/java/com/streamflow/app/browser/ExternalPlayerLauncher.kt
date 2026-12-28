package com.streamflow.app.browser

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import java.net.URI

data class InstalledVideoPlayer(
    val label: String,
    val packageName: String,
    val activityName: String,
)

object ExternalPlayerLauncher {

    const val VLC_PACKAGE = "org.videolan.vlc"

    private val DIRECT_MEDIA_EXTENSIONS = listOf(".m3u8", ".mpd", ".mp4", ".webm", ".mkv")
    private val SEGMENT_HINTS = listOf("seg-", "segment", "chunk", "init.mp4", "frag", "bytestart=", "range=", ".ts", ".m4s", ".cmfv", ".cmfa")
    private val STATIC_ASSET_EXTENSIONS = listOf(
        ".js", ".mjs", ".css", ".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg", ".ico", ".woff", ".woff2", ".ttf", ".html", ".htm", ".json", ".key",
    )
    private val NON_VIDEO_PLAYLIST_HINTS = listOf("audio", "subtitle", "subtitles", "caption", "vtt", "thumb", "sprite")
    private val VARIANT_PLAYLIST_HINTS = listOf(
        "chunklist", "index-v", "2160p", "1440p", "1080p", "720p", "480p", "360p", "240p", "video_", "prog_index",
    )
    private val MASTER_PLAYLIST_HINTS = listOf("master", "playlist", "manifest", "m3u8-proxy", "hls-proxy")
    private val THUMBNAIL_VTT_HINTS = listOf("thumb", "sprite", "preview", "storyboard", "trickplay", "bif")

    /**
     * Returns true for playable direct HTTP(S) non-DRM media streams — including proxied HLS/DASH
     * endpoints used by multi-server streaming sites (e.g. /m3u8-proxy?url=...%2Fmaster.m3u8) —
     * while excluding short media segments, static assets, and audio/subtitle-only sub-playlists.
     */
    fun isDirectMediaUrl(rawUrl: String?): Boolean {
        if (!BrowserPolicy.isNavigationAllowed(rawUrl)) return false
        val trimmed = rawUrl?.trim() ?: return false
        val decodedLower = runCatching { java.net.URLDecoder.decode(trimmed, "UTF-8") }
            .getOrDefault(trimmed)
            .lowercase()

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return false
        }
        val path = uri.path?.lowercase().orEmpty()
        val fileName = path.substringAfterLast('/')
        if (STATIC_ASSET_EXTENSIONS.any { ext -> path.endsWith(ext) }) return false
        if (SEGMENT_HINTS.any { hint -> fileName.contains(hint) || decodedLower.contains(hint) }) {
            // Allow proxy URLs whose outer URL is a master playlist even if a param mentions segment
            if (!decodedLower.contains(".m3u8") && !decodedLower.contains(".mpd")) return false
            if (fileName.endsWith(".ts") || fileName.endsWith(".m4s") || fileName.contains("seg-")) return false
        }

        if ((decodedLower.contains(".m3u8") || decodedLower.contains(".mpd")) &&
            NON_VIDEO_PLAYLIST_HINTS.any { hint -> fileName.contains(hint) }
        ) {
            return false
        }

        val query = uri.query?.lowercase().orEmpty()
        if (DIRECT_MEDIA_EXTENSIONS.any { ext -> path.endsWith(ext) }) return true
        if (path.contains(".m3u8") || path.contains(".mpd")) return true
        if (path.contains("m3u8-proxy") || path.contains("hls-proxy")) return true
        if (path.contains("/hls/") && (fileName.contains("master") || fileName.contains("playlist") || fileName.contains("index"))) return true
        if (path.contains("/playlist") || path.contains("/manifest")) return true
        if (decodedLower.contains(".m3u8") || decodedLower.contains(".mpd")) return true
        if (query.contains("format=m3u8") || query.contains("ext=m3u8") ||
            query.contains("mime=video") || query.contains("type=hls") ||
            query.contains("mpegurl") || query.contains("dash+xml")
        ) {
            return true
        }
        return false
    }

    /**
     * Priority score for stream selection so a true adaptive master playlist (.m3u8/.mpd)
     * with all video qualities is preserved over single-resolution variant sub-playlists.
     */
    fun streamPriorityScore(rawUrl: String?): Int {
        if (rawUrl.isNullOrBlank()) return 0
        val decodedLower = runCatching { java.net.URLDecoder.decode(rawUrl.trim(), "UTF-8") }
            .getOrDefault(rawUrl)
            .lowercase()
        val path = try {
            URI(rawUrl.trim()).path?.lowercase().orEmpty()
        } catch (_: Exception) {
            decodedLower
        }
        val isPlaylist = decodedLower.contains(".m3u8") ||
            decodedLower.contains(".mpd") ||
            path.contains("m3u8-proxy") ||
            path.contains("hls-proxy") ||
            decodedLower.contains("format=m3u8")
        if (!isPlaylist) return 1
        if (decodedLower.contains(".mpd") || MASTER_PLAYLIST_HINTS.any { decodedLower.contains(it) }) return 4
        if (VARIANT_PLAYLIST_HINTS.any { decodedLower.contains(it) }) return 2
        return 3
    }

    /**
     * Decides whether a newly intercepted media URL should replace the previously detected stream.
     * - Allows switching across servers (different host or a brand-new master playlist of >= 3 priority)
     *   so multi-server sites (e.g. flixer.gd probing Server 1 -> Server 2) always track the active server.
     * - Still protects an active master playlist on the SAME host from being overwritten by its own
     *   single-resolution variant sub-playlist (e.g. 720p/index.m3u8).
     */
    fun shouldReplaceDetectedStream(previousUrl: String?, candidateUrl: String): Boolean {
        if (previousUrl.isNullOrBlank()) return true
        if (previousUrl == candidateUrl) return false

        val prevScore = streamPriorityScore(previousUrl)
        val newScore = streamPriorityScore(candidateUrl)
        if (newScore > prevScore) return true

        val prevHost = extractHost(previousUrl)
        val newHost = extractHost(candidateUrl)
        // Multi-server switch: a new master/top-level playlist OR a stream from a different server host
        // should replace the old server's stream.
        if (newScore >= 3) return true
        if (prevHost != null && newHost != null && prevHost != newHost) return true

        return false
    }

    private fun extractHost(rawUrl: String): String? {
        return try {
            URI(rawUrl.trim()).host?.lowercase()
        } catch (_: Exception) {
            null
        }
    }

    fun isMasterPlaylist(rawUrl: String?): Boolean = streamPriorityScore(rawUrl) >= 3

    /**
     * Detects external sidecar subtitle tracks (.vtt, .srt, .ass, .ssa, .ttml),
     * excluding video scrubbing thumbnail VTT sprites.
     */
    fun detectSubtitleTrack(rawUrl: String?): DetectedSubtitleTrack? {
        if (!BrowserPolicy.isNavigationAllowed(rawUrl)) return null
        val trimmed = rawUrl?.trim() ?: return null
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
            setDataAndType("https://example.com/video.mp4".toUri(), "video/*")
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
            .sortedBy { if (it.packageName == VLC_PACKAGE) "0_${it.label}" else "1_${it.label}" }
    }

    fun selectPreferredPlayer(players: List<InstalledVideoPlayer>): InstalledVideoPlayer? =
        players.firstOrNull { it.packageName == VLC_PACKAGE }

    fun launch(
        context: Context,
        stream: DetectedMediaStream,
        title: String,
        targetPlayer: InstalledVideoPlayer? = null,
    ): Boolean {
        if (!BrowserPolicy.isNavigationAllowed(stream.url)) return false
        val uri = stream.url.toUri()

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
