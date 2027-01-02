package com.streamflow.app.ui.discover

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

/** Extracts a YouTube video ID from standard watch, short, embed, or shorts URLs. */
internal fun extractYoutubeVideoId(url: String?): String? {
    val clean = url?.trim().orEmpty()
    if (clean.isEmpty()) return null
    val uri = runCatching { clean.toUri() }.getOrNull() ?: return null
    val host = uri.host?.lowercase().orEmpty()
    val raw = when {
        host.endsWith("youtu.be") -> uri.lastPathSegment
        host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com") -> {
            uri.getQueryParameter("v")
                ?: uri.pathSegments.let { segs ->
                    val idx = segs.indexOfFirst { it == "embed" || it == "shorts" || it == "v" }
                    if (idx >= 0 && idx + 1 < segs.size) segs[idx + 1] else null
                }
        }
        else -> null
    }
    return raw?.takeIf { YOUTUBE_VIDEO_ID_REGEX.matches(it) }
}

/** Builds ordered VIEW intent URIs: native YouTube app scheme first, then HTTPS web/SmartTube URL. */
internal fun buildTrailerLaunchUris(trailerUrl: String, videoId: String? = extractYoutubeVideoId(trailerUrl)): List<String> {
    val clean = trailerUrl.trim()
    if (clean.isEmpty()) return emptyList()
    return buildList {
        if (!videoId.isNullOrBlank()) {
            add("vnd.youtube:$videoId")
            add("https://www.youtube.com/watch?v=$videoId")
        }
        if (clean !in this) {
            add(clean)
        }
    }
}

/**
 * Launches a trailer directly in the native YouTube app (falling back to any compatible player
 * such as SmartTube, YouTube TV, or the system browser if `vnd.youtube:` is unavailable).
 * Returns true if an activity handled the launch.
 */
fun openTrailerInYoutubeApp(context: Context, trailerUrl: String): Boolean {
    val uris = buildTrailerLaunchUris(trailerUrl)
    for (candidate in uris) {
        val intent = Intent(Intent.ACTION_VIEW, candidate.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
            return true
        } catch (_: ActivityNotFoundException) {
            // Try next fallback URI.
        } catch (_: SecurityException) {
            // Try next fallback URI.
        }
    }
    return false
}

private val YOUTUBE_VIDEO_ID_REGEX = Regex("""^[A-Za-z0-9_-]{6,20}$""")
