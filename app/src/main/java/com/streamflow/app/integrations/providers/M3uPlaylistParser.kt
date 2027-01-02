package com.streamflow.app.integrations.providers

import com.streamflow.app.browser.BrowserPolicy
import com.streamflow.app.integrations.core.ContentType
import com.streamflow.app.integrations.core.StreamContent

/**
 * Memory-bounded #EXTM3U / #EXTINF playlist parser for user-supplied IPTV / VOD M3U sources.
 * Capped at MAX_ITEMS to keep RAM usage strictly bounded on 2 GB Android TV devices.
 */
object M3uPlaylistParser {

    private const val MAX_ITEMS = 300
    private val LOGO_REGEX = Regex("""tvg-logo="([^"]+)"""")
    private val GROUP_REGEX = Regex("""group-title="([^"]+)"""")
    private val NAME_REGEX = Regex("""tvg-name="([^"]+)"""")

    fun parse(
        rawContent: String,
        sourceId: String,
        sourceName: String,
    ): List<StreamContent> {
        val result = mutableListOf<StreamContent>()
        var pendingTitle: String? = null
        var pendingLogo: String? = null
        var pendingGroup: String? = null

        val lines = rawContent.lineSequence()
        for (rawLine in lines) {
            if (result.size >= MAX_ITEMS) break
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                pendingLogo = LOGO_REGEX.find(line)?.groupValues?.getOrNull(1)
                    ?.takeIf { BrowserPolicy.isNavigationAllowed(it) }
                pendingGroup = GROUP_REGEX.find(line)?.groupValues?.getOrNull(1)
                    ?.trim()
                    ?.ifBlank { null }
                val afterComma = line.substringAfterLast(',', "").trim()
                val tvgName = NAME_REGEX.find(line)?.groupValues?.getOrNull(1)?.trim()
                pendingTitle = afterComma.ifBlank { tvgName }.orEmpty()
                continue
            }

            if (line.startsWith("#")) continue

            if (BrowserPolicy.isNavigationAllowed(line)) {
                val title = pendingTitle?.ifBlank { null } ?: "Stream ${result.size + 1}"
                val group = pendingGroup ?: sourceName
                val linePath = line.substringBefore('?').substringBefore('#')
                val isVod = linePath.endsWith(".mp4", ignoreCase = true) ||
                    linePath.endsWith(".mkv", ignoreCase = true) ||
                    group.contains("movie", ignoreCase = true) ||
                    group.contains("vod", ignoreCase = true)

                result.add(
                    StreamContent(
                        id = "$sourceId-${result.size}-${line.hashCode()}",
                        title = title,
                        posterUrl = pendingLogo,
                        description = "Live / VOD stream from $sourceName ($group)",
                        contentType = if (isVod) ContentType.MOVIE else ContentType.LIVE_CHANNEL,
                        sourceId = sourceId,
                        sourceName = sourceName,
                        category = group,
                        streamUrl = line,
                    ),
                )
            }

            pendingTitle = null
            pendingLogo = null
            pendingGroup = null
        }

        return result
    }
}
