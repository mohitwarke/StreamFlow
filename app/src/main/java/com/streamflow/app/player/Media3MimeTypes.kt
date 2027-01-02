package com.streamflow.app.player

/**
 * Normalizes declared stream MIME types to the exact values Media3's DefaultMediaSourceFactory
 * matches (case-sensitively) when choosing an adaptive media source.
 *
 * Common provider declarations such as `application/vnd.apple.mpegurl` are not in Media3's
 * allowlist; passing them through makes DefaultMediaSourceFactory pick a progressive source, which
 * then fails with `UnrecognizedInputFormatException` / `NoDeclaredBrand` on an HLS manifest.
 */
object Media3MimeTypes {
    const val HLS = "application/x-mpegURL"
    const val DASH = "application/dash+xml"
    const val SMOOTH_STREAMING = "application/vnd.ms-sstr+xml"

    /** Normalizes HLS/DASH/SmoothStreaming aliases to Media3's exact constants; other values pass through. */
    fun normalize(declared: String?): String? {
        val clean = declared
            ?.trim()
            ?.substringBefore(';')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return when (clean.lowercase()) {
            "application/x-mpegurl",
            "application/vnd.apple.mpegurl",
            "application/mpegurl",
            "audio/mpegurl",
            "audio/x-mpegurl",
            "application/vnd.apple.mpegurl.audio",
            -> HLS
            "application/dash+xml" -> DASH
            "application/vnd.ms-sstr+xml" -> SMOOTH_STREAMING
            else -> clean
        }
    }

    /**
     * Resolves the MIME passed to [androidx.media3.common.MediaItem.Builder.setMimeType]. An
     * adaptive declaration wins; otherwise a manifest-looking URL forces the matching adaptive MIME
     * so a missing or wrong declared type cannot route a manifest to progressive extraction.
     */
    fun resolveForMedia3(url: String?, declared: String?): String? {
        val normalized = normalize(declared)
        if (normalized == HLS || normalized == DASH || normalized == SMOOTH_STREAMING) return normalized
        val lowerUrl = url?.trim()?.lowercase().orEmpty()
        val path = lowerUrl.substringBefore('?').substringBefore('#')
        return when {
            path.endsWith(".m3u8") ||
                lowerUrl.contains("m3u8-proxy") ||
                lowerUrl.contains("hls-proxy") ||
                normalized?.lowercase()?.contains("mpegurl") == true -> HLS
            path.endsWith(".mpd") || normalized?.lowercase()?.contains("dash+xml") == true -> DASH
            path.endsWith(".ism/manifest") || lowerUrl.contains(".isml/manifest") -> SMOOTH_STREAMING
            else -> normalized
        }
    }
}
