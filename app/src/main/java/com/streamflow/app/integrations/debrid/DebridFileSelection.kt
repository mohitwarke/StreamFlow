package com.streamflow.app.integrations.debrid

internal data class DebridFile(
    val id: String?,
    val path: String,
    val size: Long,
    val link: String? = null,
)

private val VIDEO_EXTENSIONS = setOf(".mp4", ".m4v", ".mkv", ".webm", ".mov")

private fun String.normalizedPath(): String = trim().replace('\\', '/').removePrefix("/")

private fun DebridFile.normalizedPath(): String = path.normalizedPath()

internal fun DebridFile.isPlayableVideo(): Boolean {
    val fileName = normalizedPath().substringAfterLast('/')
    if (!fileName.contains('.')) return false
    val lower = fileName.substringAfterLast('.').lowercase()
    return ".$lower" in VIDEO_EXTENSIONS
}

/**
 * Picks the video file to play from a debrid torrent.
 * Selection order: explicit file name, season/episode pattern, Stremio fileIdx, then largest video.
 */
internal fun selectDebridVideoFile(
    files: List<DebridFile>,
    fileName: String? = null,
    fileIdx: Int? = null,
    season: Int? = null,
    episode: Int? = null,
): DebridFile? {
    val playable = files.filter { it.isPlayableVideo() }
    if (playable.isEmpty()) return null

    val requestedName = fileName?.normalizedPath()?.takeIf { it.isNotBlank() }
    if (requestedName != null) {
        playable.firstOrNull { it.normalizedPath().equals(requestedName, ignoreCase = true) }?.let { return it }
        val requestedBase = requestedName.substringAfterLast('/')
        playable.firstOrNull { it.normalizedPath().substringAfterLast('/').equals(requestedBase, ignoreCase = true) }
            ?.let { return it }
    }

    if (season != null && episode != null && season > 0 && episode > 0) {
        val pattern = Regex(
            "(?<![a-z0-9])(?:s0*${season}e0*${episode}|0*${season}x0*${episode})(?![0-9])",
            RegexOption.IGNORE_CASE,
        )
        val episodeMatches = playable.filter {
            pattern.containsMatchIn(it.normalizedPath().substringAfterLast('/'))
        }
        if (episodeMatches.isNotEmpty()) return episodeMatches.maxByOrNull { it.size }
    }

    if (fileIdx != null && fileIdx >= 0) {
        val indexed = files.getOrNull(fileIdx)
        if (indexed != null && indexed.isPlayableVideo()) return indexed
    }

    return playable.maxByOrNull { it.size }
}
