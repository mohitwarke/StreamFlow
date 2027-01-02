package com.streamflow.app.core.backup

import org.json.JSONArray
import org.json.JSONObject

/**
 * Versioned JSON backup format for StreamFlow user data. Export/import is intentionally
 * limited to non-secret data: websites, watchlist, playlists/addons, playback progress and
 * safe preferences. API keys (TMDB/Debrid) and plugin/auth secrets are never serialized.
 */
object BackupCodec {
    const val CURRENT_VERSION = 1
    const val FORMAT = "streamflow-backup"
    const val MAX_BACKUP_BYTES = 5 * 1024 * 1024

    fun encode(payload: BackupPayload): String {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", payload.version)
        root.put("appVersion", payload.appVersion)
        root.put("exportedAt", payload.exportedAt)
        root.put("websites", JSONArray().apply {
            payload.websites.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("url", item.url)
                    put("category", item.category)
                    put("isFavorite", item.isFavorite)
                    item.lastVisitedAt?.let { put("lastVisitedAt", it) }
                    put("accentColorHex", item.accentColorHex)
                    item.faviconUrl?.let { put("faviconUrl", it) }
                    put("isPreloaded", item.isPreloaded)
                    put("createdAt", item.createdAt)
                    item.preferredUserAgent?.let { put("preferredUserAgent", it) }
                    put("renderMode", item.renderMode)
                })
            }
        })
        root.put("watchlist", JSONArray().apply {
            payload.watchlist.forEach { item ->
                put(JSONObject().apply {
                    put("contentId", item.contentId)
                    put("sourceId", item.sourceId)
                    put("sourceName", item.sourceName)
                    put("title", item.title)
                    item.posterUrl?.let { put("posterUrl", it) }
                    item.description?.let { put("description", it) }
                    put("contentType", item.contentType)
                    put("category", item.category)
                    item.releaseYear?.let { put("releaseYear", it) }
                    item.streamUrl?.let { put("streamUrl", it) }
                    put("addedAt", item.addedAt)
                })
            }
        })
        root.put("nativeSources", JSONArray().apply {
            payload.nativeSources.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("playlistUrl", item.playlistUrl)
                    put("addedAt", item.addedAt)
                })
            }
        })
        root.put("history", JSONArray().apply {
            payload.history.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    item.websiteId?.let { put("websiteId", it) }
                    put("title", item.title)
                    put("url", item.url)
                    put("visitedAt", item.visitedAt)
                })
            }
        })
        root.put("playbackProgress", JSONArray().apply {
            payload.playbackProgress.forEach { item ->
                put(JSONObject().apply {
                    put("mediaKey", item.mediaKey)
                    item.websiteId?.let { put("websiteId", it) }
                    put("title", item.title)
                    put("pageUrl", item.pageUrl)
                    item.streamUrl?.let { put("streamUrl", it) }
                    put("positionMs", item.positionMs)
                    put("durationMs", item.durationMs)
                    put("updatedAt", item.updatedAt)
                    put("isNextEpisode", item.isNextEpisode)
                    item.tmdbId?.let { put("tmdbId", it) }
                    item.seasonNumber?.let { put("seasonNumber", it) }
                    item.episodeNumber?.let { put("episodeNumber", it) }
                })
            }
        })
        val prefs = payload.preferences
        root.put("preferences", JSONObject().apply {
            prefs.userAgentMode?.let { put("userAgentMode", it) }
            prefs.blockPopups?.let { put("blockPopups", it) }
            prefs.clearCacheOnExit?.let { put("clearCacheOnExit", it) }
            prefs.tvPerformanceMode?.let { put("tvPerformanceMode", it) }
            prefs.lowRenderMode?.let { put("lowRenderMode", it) }
            prefs.screenTransitions?.let { put("screenTransitions", it) }
            prefs.themeMode?.let { put("themeMode", it) }
            prefs.defaultVideoQuality?.let { put("defaultVideoQuality", it) }
            prefs.preferredAudioLanguage?.let { put("preferredAudioLanguage", it) }
            prefs.preferredSubtitleLanguage?.let { put("preferredSubtitleLanguage", it) }
            prefs.subtitleTextScale?.let { put("subtitleTextScale", it) }
            prefs.subtitleStylePreset?.let { put("subtitleStylePreset", it) }
            prefs.autoLaunchNativePlayer?.let { put("autoLaunchNativePlayer", it) }
            prefs.disabledScraperIds?.let { put("disabledScraperIds", JSONArray(it)) }
            prefs.enabledPluginIds?.let { put("enabledPluginIds", JSONArray(it)) }
            prefs.searchHistory?.let { put("searchHistory", JSONArray(it)) }
            put("seriesAudioTrackPrefs", mapToJson(prefs.seriesAudioTrackPrefs))
            put("seriesSubtitleTrackPrefs", mapToJson(prefs.seriesSubtitleTrackPrefs))
        })
        return root.toString(2)
    }

    fun decode(raw: String): Result<BackupPayload> = runCatching {
        require(raw.isNotBlank()) { "Backup file is empty." }
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) { "Backup file is too large." }
        val root = JSONObject(raw)
        require(root.optString("format") == FORMAT) { "Not a StreamFlow backup file." }
        val version = root.optInt("version", 0)
        require(version in 1..CURRENT_VERSION) { "Unsupported backup version: $version" }

        val websites = root.optJSONArray("websites").objects().mapNotNull { obj ->
            val id = obj.optString("id").trim()
            val name = obj.optString("name").trim()
            val url = obj.optString("url").trim()
            if (id.isEmpty() || name.isEmpty() || url.isEmpty()) return@mapNotNull null
            BackupWebsite(
                id = id,
                name = name,
                url = url,
                category = obj.optString("category"),
                isFavorite = obj.optBoolean("isFavorite", false),
                lastVisitedAt = obj.optLongOrNull("lastVisitedAt"),
                accentColorHex = obj.optLong("accentColorHex", 0L),
                faviconUrl = obj.optStringOrNull("faviconUrl"),
                isPreloaded = obj.optBoolean("isPreloaded", false),
                createdAt = obj.optLong("createdAt", 0L),
                preferredUserAgent = obj.optStringOrNull("preferredUserAgent"),
                renderMode = obj.optString("renderMode"),
            )
        }
        val watchlist = root.optJSONArray("watchlist").objects().mapNotNull { obj ->
            val contentId = obj.optString("contentId").trim()
            val title = obj.optString("title").trim()
            if (contentId.isEmpty() || title.isEmpty()) return@mapNotNull null
            BackupWatchlistItem(
                contentId = contentId,
                sourceId = obj.optString("sourceId"),
                sourceName = obj.optString("sourceName"),
                title = title,
                posterUrl = obj.optStringOrNull("posterUrl"),
                description = obj.optStringOrNull("description"),
                contentType = obj.optString("contentType"),
                category = obj.optString("category"),
                releaseYear = obj.optIntOrNull("releaseYear"),
                streamUrl = obj.optStringOrNull("streamUrl"),
                addedAt = obj.optLong("addedAt", 0L),
            )
        }
        val sources = root.optJSONArray("nativeSources").objects().mapNotNull { obj ->
            val id = obj.optString("id").trim()
            val playlistUrl = obj.optString("playlistUrl").trim()
            if (id.isEmpty() || playlistUrl.isEmpty()) return@mapNotNull null
            BackupNativeSource(
                id = id,
                name = obj.optString("name").trim().ifEmpty { "Source" },
                playlistUrl = playlistUrl,
                addedAt = obj.optLong("addedAt", 0L),
            )
        }
        val history = root.optJSONArray("history").objects().mapNotNull { obj ->
            val id = obj.optString("id").trim()
            val url = obj.optString("url").trim()
            if (id.isEmpty() || url.isEmpty()) return@mapNotNull null
            BackupHistoryItem(
                id = id,
                websiteId = obj.optStringOrNull("websiteId"),
                title = obj.optString("title").trim().ifEmpty { url },
                url = url,
                visitedAt = obj.optLong("visitedAt", 0L),
            )
        }
        val progress = root.optJSONArray("playbackProgress").objects().mapNotNull { obj ->
            val mediaKey = obj.optString("mediaKey").trim()
            val pageUrl = obj.optString("pageUrl").trim()
            if (mediaKey.isEmpty() || pageUrl.isEmpty()) return@mapNotNull null
            BackupPlaybackProgress(
                mediaKey = mediaKey,
                websiteId = obj.optStringOrNull("websiteId"),
                title = obj.optString("title").trim().ifEmpty { "Untitled" },
                pageUrl = pageUrl,
                streamUrl = obj.optStringOrNull("streamUrl"),
                positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L),
                durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
                updatedAt = obj.optLong("updatedAt", 0L),
                isNextEpisode = obj.optBoolean("isNextEpisode", false),
                tmdbId = obj.optIntOrNull("tmdbId"),
                seasonNumber = obj.optIntOrNull("seasonNumber"),
                episodeNumber = obj.optIntOrNull("episodeNumber"),
            )
        }
        val prefObj = root.optJSONObject("preferences") ?: JSONObject()
        val preferences = BackupPreferences(
            userAgentMode = prefObj.optStringOrNull("userAgentMode"),
            blockPopups = prefObj.optBooleanOrNull("blockPopups"),
            clearCacheOnExit = prefObj.optBooleanOrNull("clearCacheOnExit"),
            tvPerformanceMode = prefObj.optBooleanOrNull("tvPerformanceMode"),
            lowRenderMode = prefObj.optBooleanOrNull("lowRenderMode"),
            screenTransitions = prefObj.optBooleanOrNull("screenTransitions"),
            themeMode = prefObj.optStringOrNull("themeMode"),
            defaultVideoQuality = prefObj.optStringOrNull("defaultVideoQuality"),
            preferredAudioLanguage = prefObj.optStringOrNull("preferredAudioLanguage"),
            preferredSubtitleLanguage = prefObj.optStringOrNull("preferredSubtitleLanguage"),
            subtitleTextScale = prefObj.optStringOrNull("subtitleTextScale"),
            subtitleStylePreset = prefObj.optStringOrNull("subtitleStylePreset"),
            autoLaunchNativePlayer = prefObj.optBooleanOrNull("autoLaunchNativePlayer"),
            disabledScraperIds = prefObj.optJSONArray("disabledScraperIds")?.strings(),
            enabledPluginIds = prefObj.optJSONArray("enabledPluginIds")?.strings(),
            searchHistory = prefObj.optJSONArray("searchHistory")?.strings()?.take(12),
            seriesAudioTrackPrefs = jsonToMap(prefObj.optJSONObject("seriesAudioTrackPrefs")),
            seriesSubtitleTrackPrefs = jsonToMap(prefObj.optJSONObject("seriesSubtitleTrackPrefs")),
        )

        BackupPayload(
            version = version,
            appVersion = root.optString("appVersion"),
            exportedAt = root.optLong("exportedAt", 0L),
            websites = websites,
            watchlist = watchlist,
            nativeSources = sources,
            history = history,
            playbackProgress = progress,
            preferences = preferences,
        )
    }

    private fun mapToJson(map: Map<String, String>): JSONObject {
        val obj = JSONObject()
        map.forEach { (key, value) -> if (key.isNotBlank() && value.isNotBlank()) obj.put(key, value) }
        return obj
    }

    private fun jsonToMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val result = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.optString(key)
            if (key.isNotBlank() && value.isNotBlank()) result[key] = value
        }
        return result
    }

    private fun JSONArray?.objects(): List<JSONObject> {
        if (this == null) return emptyList()
        val list = ArrayList<JSONObject>(length())
        for (i in 0 until length()) {
            optJSONObject(i)?.let(list::add)
        }
        return list
    }

    private fun JSONArray?.strings(): List<String> {
        if (this == null) return emptyList()
        val list = ArrayList<String>(length())
        for (i in 0 until length()) {
            val value = optString(i).trim()
            if (value.isNotEmpty()) list.add(value)
        }
        return list
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().takeIf { it.isNotEmpty() }
    }

    private fun JSONObject.optLongOrNull(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return runCatching { getLong(key) }.getOrNull()
    }

    private fun JSONObject.optIntOrNull(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return runCatching { getInt(key) }.getOrNull()
    }

    private fun JSONObject.optBooleanOrNull(key: String): Boolean? {
        if (!has(key) || isNull(key)) return null
        return runCatching { getBoolean(key) }.getOrNull()
    }
}
