package com.streamflow.app.integrations.debrid

import com.streamflow.app.integrations.scrapers.ScraperHttp
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Resolves Torrentio magnets through the user's configured debrid provider and converts the
 * resulting unrestricted links into direct HTTP candidates for Media3.
 */
class DebridResolver(
    private val http: ScraperHttp = ScraperHttp.shared,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val cacheTtlMs: Long = CACHE_TTL_MS,
    private val realDebridBase: String = REAL_DEBRID_BASE,
    private val premiumizeBase: String = PREMIUMIZE_BASE,
    private val torboxBase: String = TORBOX_BASE,
) {
    private data class CacheEntry(val link: DebridLink?, val expiresAtMs: Long)

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val cacheLock = Mutex()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun validate(providerId: String, apiKey: String): Boolean {
        val provider = DebridProviders.byId(providerId) ?: return false
        val key = apiKey.trim()
        if (key.isEmpty()) return false
        return withTimeoutOrNull(VALIDATE_TIMEOUT_MS) {
            val response = when (provider.id) {
                DEBRID_REAL_DEBRID_ID -> http.fetch(
                    "$realDebridBase/user",
                    authHeaders(key),
                    timeoutMs = VALIDATE_TIMEOUT_MS,
                )
                DEBRID_PREMIUMIZE_ID -> http.fetch(
                    "$premiumizeBase/api/account/info",
                    authHeaders(key),
                    timeoutMs = VALIDATE_TIMEOUT_MS,
                )
                DEBRID_TORBOX_ID -> http.fetch(
                    "$torboxBase/v1/api/user/me",
                    authHeaders(key),
                    timeoutMs = VALIDATE_TIMEOUT_MS,
                )
                else -> null
            } ?: return@withTimeoutOrNull false
            if (!response.ok) return@withTimeoutOrNull false
            when (provider.id) {
                DEBRID_PREMIUMIZE_ID -> parseJson(response.text)?.let {
                    it.strOrNull("status")?.equals("success", ignoreCase = true) == true
                } ?: false
                DEBRID_TORBOX_ID -> parseJson(response.text)?.let { it.optBoolean("success", true) } ?: false
                else -> true
            }
        } ?: false
    }

    suspend fun resolveTorrents(
        config: DebridConfig,
        torrents: List<DebridTorrent>,
        maxAttempts: Int = MAX_ATTEMPTS,
        concurrency: Int = MAX_CONCURRENCY,
    ): List<DebridResolvedTorrent> {
        val credential = config.activeCredential ?: return emptyList()
        val candidates = torrents
            .distinctBy { "${it.hash.lowercase()}:${it.fileIdx ?: -1}:${it.fileName.orEmpty()}" }
            .take(maxAttempts.coerceAtLeast(1))
        if (candidates.isEmpty()) return emptyList()

        return coroutineScope {
            val semaphore = Semaphore(concurrency.coerceAtLeast(1))
            val channel = Channel<DebridResolvedTorrent?>(candidates.size)
            val jobs = candidates.map { torrent ->
                launch {
                    val resolved = semaphore.withPermit {
                        resolveSingle(credential, torrent)?.let { DebridResolvedTorrent(torrent, it) }
                    }
                    channel.send(resolved)
                }
            }
            var firstHit: DebridResolvedTorrent? = null
            for (i in candidates.indices) {
                val item = channel.receive()
                if (item != null) {
                    firstHit = item
                    break
                }
            }
            // Cancel remaining magnet resolutions immediately once the first working link arrives.
            jobs.forEach { it.cancel() }
            if (firstHit != null) listOf(firstHit) else emptyList()
        }
    }

    private suspend fun resolveSingle(credential: DebridCredential, torrent: DebridTorrent): DebridLink? {
        val key = buildString {
            append(credential.provider.id)
            append(':')
            append(credential.apiKey.hashCode())
            append(':')
            append(torrent.hash.lowercase())
            append(':')
            append(torrent.fileIdx ?: -1)
            append(':')
            append(torrent.fileName.orEmpty())
            append(':')
            append(torrent.season ?: 0)
            append(':')
            append(torrent.episode ?: 0)
        }
        val cachedEntry = cacheLock.withLock {
            val entry = cache[key]
            if (entry != null && entry.expiresAtMs > nowMs()) {
                entry
            } else {
                if (entry != null) cache.remove(key)
                null
            }
        }
        if (cachedEntry != null) return cachedEntry.link

        val link = withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
            when (credential.provider.id) {
                DEBRID_REAL_DEBRID_ID -> resolveRealDebrid(credential.apiKey, torrent)
                DEBRID_PREMIUMIZE_ID -> resolvePremiumize(credential.apiKey, torrent)
                DEBRID_TORBOX_ID -> resolveTorbox(credential.apiKey, torrent)
                else -> null
            }
        }
        cacheLock.withLock {
            val now = nowMs()
            cache.entries.removeAll { it.value.expiresAtMs <= now }
            val ttl = if (link != null) cacheTtlMs else NEGATIVE_CACHE_TTL_MS
            cache[key] = CacheEntry(link, now + ttl)
        }
        return link
    }

    private suspend fun resolveRealDebrid(apiKey: String, torrent: DebridTorrent): DebridLink? {
        val add = postForm(
            url = "$realDebridBase/torrents/addMagnet",
            apiKey = apiKey,
            fields = listOf("magnet" to buildMagnet(torrent)),
            timeoutMs = API_TIMEOUT_MS,
        )
        if (add == null || !add.ok) return null
        val id = parseJson(add.text)?.strOrNull("id") ?: return null
        var resolved = false
        try {
            var fileId: String? = null
            var selectedFile: DebridFile? = null
            repeat(5) { attempt ->
                val infoResponse = http.fetch(
                    "$realDebridBase/torrents/info/$id",
                    authHeaders(apiKey),
                    timeoutMs = API_TIMEOUT_MS,
                )
                if (infoResponse == null || !infoResponse.ok) {
                    if (attempt < 4) delay(500)
                    return@repeat
                }
                val info = parseJson(infoResponse.text) ?: return@repeat
                val status = info.strOrNull("status").orEmpty()
                if (fileId == null) {
                    val files = parseRdFiles(info.optJSONArray("files"))
                    if (files.isNotEmpty()) {
                        val file = selectDebridVideoFile(
                            files = files,
                            fileName = torrent.fileName,
                            fileIdx = torrent.fileIdx,
                            season = torrent.season,
                            episode = torrent.episode,
                        ) ?: return null
                        val chosenId = file.id ?: return null
                        val selectResponse = postForm(
                            url = "$realDebridBase/torrents/selectFiles/$id",
                            apiKey = apiKey,
                            fields = listOf("files" to chosenId),
                            timeoutMs = API_TIMEOUT_MS,
                        )
                        if (selectResponse == null || !(selectResponse.ok || selectResponse.code == 202)) return null
                        fileId = chosenId
                        selectedFile = file
                    }
                }
                val links = info.optJSONArray("links")
                if (fileId != null && links != null && links.length() > 0) {
                    val restrictedLink = links.optString(0).trim()
                    if (restrictedLink.isNotEmpty()) {
                        val unrestrict = postForm(
                            url = "$realDebridBase/unrestrict/link",
                            apiKey = apiKey,
                            fields = listOf("link" to restrictedLink),
                            timeoutMs = API_TIMEOUT_MS,
                        )
                        if (unrestrict != null && unrestrict.ok) {
                            val body = parseJson(unrestrict.text)
                            val url = body?.strOrNull("download")
                            if (url != null) {
                                resolved = true
                                return DebridLink(
                                    url = url,
                                    fileName = body.strOrNull("filename")
                                        ?: selectedFile?.path?.substringAfterLast('/'),
                                    sizeBytes = body.optLong("filesize", 0L).takeIf { it > 0L }
                                        ?: selectedFile?.size?.takeIf { it > 0L },
                                    providerId = DEBRID_REAL_DEBRID_ID,
                                )
                            }
                        }
                        return null
                    }
                }
                if (status == "error" || status == "dead" || status == "magnet_error") return null
                if (attempt < 4) delay(if (fileId == null) 450 else 650)
            }
            return null
        } finally {
            if (!resolved) {
                cleanupScope.launch {
                    runCatching {
                        withTimeoutOrNull(CLEANUP_TIMEOUT_MS) {
                            http.fetch(
                                "$realDebridBase/torrents/delete/$id",
                                authHeaders(apiKey),
                                method = "DELETE",
                                timeoutMs = CLEANUP_TIMEOUT_MS,
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun resolvePremiumize(apiKey: String, torrent: DebridTorrent): DebridLink? {
        val response = postForm(
            url = "$premiumizeBase/api/transfer/directdl",
            apiKey = apiKey,
            fields = listOf("src" to buildMagnet(torrent)),
            timeoutMs = API_TIMEOUT_MS,
        )
        if (response == null || !response.ok) return null
        val body = parseJson(response.text) ?: return null
        if (body.strOrNull("status")?.equals("success", ignoreCase = true) != true) return null
        val content = body.optJSONArray("content") ?: return null
        val files = ArrayList<DebridFile>()
        val links = HashMap<String, String>()
        for (i in 0 until content.length()) {
            val item = content.optJSONObject(i) ?: continue
            val path = item.strOrNull("path") ?: continue
            val link = item.strOrNull("link") ?: continue
            files += DebridFile(
                id = path,
                path = path,
                size = item.optLong("size", 0L).coerceAtLeast(0L),
                link = link,
            )
            links[path] = link
        }
        val file = selectDebridVideoFile(
            files = files,
            fileName = torrent.fileName,
            fileIdx = torrent.fileIdx,
            season = torrent.season,
            episode = torrent.episode,
        ) ?: return null
        val url = file.link ?: links[file.path] ?: return null
        return DebridLink(
            url = url,
            fileName = file.path.substringAfterLast('/'),
            sizeBytes = file.size.takeIf { it > 0L },
            providerId = DEBRID_PREMIUMIZE_ID,
        )
    }

    private suspend fun resolveTorbox(apiKey: String, torrent: DebridTorrent): DebridLink? {
        val boundary = "----StreamFlowDebrid${nowMs()}"
        val multipart = multipartBody(
            boundary = boundary,
            fields = listOf(
                "magnet" to buildMagnet(torrent),
                "add_only_if_cached" to "true",
                "allow_zip" to "false",
            ),
        )
        val create = http.fetch(
            "$torboxBase/v1/api/torrents/createtorrent",
            authHeaders(apiKey) + mapOf("Content-Type" to "multipart/form-data; boundary=$boundary"),
            method = "POST",
            body = multipart,
            timeoutMs = API_TIMEOUT_MS,
        )
        if (create == null || !create.ok) return null
        val createBody = parseJson(create.text) ?: return null
        if (createBody.optBoolean("success", false).not()) return null
        val createData = createBody.optJSONObject("data") ?: return null
        val torrentId = createData.intValue("torrent_id") ?: createData.intValue("id") ?: return null

        val list = http.fetch(
            "$torboxBase/v1/api/torrents/mylist?id=$torrentId&bypass_cache=true",
            authHeaders(apiKey),
            timeoutMs = API_TIMEOUT_MS,
        )
        if (list == null || !list.ok) return null
        val listBody = parseJson(list.text) ?: return null
        if (listBody.optBoolean("success", false).not()) return null
        val torrentData = when (val data = listBody.opt("data")) {
            is JSONObject -> data
            is JSONArray -> if (data.length() > 0) data.optJSONObject(0) else null
            else -> null
        } ?: return null
        val files = parseTorboxFiles(torrentData.optJSONArray("files"))
        val file = selectDebridVideoFile(
            files = files,
            fileName = torrent.fileName,
            fileIdx = torrent.fileIdx,
            season = torrent.season,
            episode = torrent.episode,
        ) ?: return null
        val fileId = file.id ?: return null

        val query = encodeForm(
            listOf(
                "token" to apiKey,
                "torrent_id" to torrentId.toString(),
                "file_id" to fileId,
                "zip_link" to "false",
                "append_name" to "false",
                "redirect" to "false",
            )
        )
        val linkResponse = http.fetch(
            "$torboxBase/v1/api/torrents/requestdl?$query",
            authHeaders(apiKey),
            timeoutMs = API_TIMEOUT_MS,
        )
        if (linkResponse == null || !linkResponse.ok) return null
        val linkBody = parseJson(linkResponse.text) ?: return null
        if (linkBody.optBoolean("success", false).not()) return null
        val url = (linkBody.opt("data") as? String)?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) }
        if (url != null) {
            return DebridLink(
                url = url,
                fileName = file.path.substringAfterLast('/'),
                sizeBytes = file.size.takeIf { it > 0L },
                providerId = DEBRID_TORBOX_ID,
            )
        }
        return null
    }

    private suspend fun postForm(
        url: String,
        apiKey: String,
        fields: List<Pair<String, String>>,
        timeoutMs: Long,
    ) = http.fetch(
        url,
        authHeaders(apiKey) + mapOf("Content-Type" to "application/x-www-form-urlencoded"),
        method = "POST",
        body = encodeForm(fields),
        timeoutMs = timeoutMs,
    )

    private fun authHeaders(apiKey: String): Map<String, String> = mapOf(
        "Authorization" to "Bearer $apiKey",
        "Accept" to "application/json",
    )

    private fun buildMagnet(torrent: DebridTorrent): String {
        val displayName = torrent.fileName?.takeIf { it.isNotBlank() }
            ?: torrent.title?.takeIf { it.isNotBlank() }
            ?: torrent.hash
        return "magnet:?xt=urn:btih:${torrent.hash.lowercase()}&dn=${encodeFormValue(displayName)}"
    }

    private fun parseRdFiles(array: JSONArray?): List<DebridFile> {
        if (array == null) return emptyList()
        val files = ArrayList<DebridFile>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val path = item.strOrNull("path") ?: continue
            files += DebridFile(
                id = item.rawString("id"),
                path = path,
                size = item.optLong("bytes", 0L).coerceAtLeast(0L),
                link = item.strOrNull("link"),
            )
        }
        return files
    }

    private fun parseTorboxFiles(array: JSONArray?): List<DebridFile> {
        if (array == null) return emptyList()
        val files = ArrayList<DebridFile>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val path = item.strOrNull("name") ?: item.strOrNull("short_name") ?: continue
            files += DebridFile(
                id = item.rawString("id"),
                path = path,
                size = item.optLong("size", 0L).coerceAtLeast(0L),
            )
        }
        return files
    }

    private fun encodeForm(fields: List<Pair<String, String>>): String =
        fields.joinToString("&") { (key, value) -> "${encodeFormValue(key)}=${encodeFormValue(value)}" }

    private fun encodeFormValue(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private fun multipartBody(boundary: String, fields: List<Pair<String, String>>): String = buildString {
        fields.forEach { (key, value) ->
            append("--").append(boundary).append("\r\n")
            append("Content-Disposition: form-data; name=\"").append(key).append("\"\r\n\r\n")
            append(value).append("\r\n")
        }
        append("--").append(boundary).append("--\r\n")
    }

    private fun parseJson(text: String): JSONObject? =
        runCatching { JSONObject(text) }.getOrNull()

    private fun JSONObject.strOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().takeIf { it.isNotEmpty() }
    }

    private fun JSONObject.rawString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key) ?: return null
        return value.toString().trim().takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun JSONObject.intValue(key: String): Int? {
        val raw = rawString(key) ?: return null
        return raw.toIntOrNull()
    }

    private companion object {
        const val REAL_DEBRID_BASE = "https://api.real-debrid.com/rest/1.0"
        const val PREMIUMIZE_BASE = "https://www.premiumize.me"
        const val TORBOX_BASE = "https://api.torbox.app"

        const val API_TIMEOUT_MS = 6_000L
        const val VALIDATE_TIMEOUT_MS = 8_000L
        const val RESOLVE_TIMEOUT_MS = 10_000L
        const val CLEANUP_TIMEOUT_MS = 3_000L
        const val CACHE_TTL_MS = 5 * 60_000L
        const val NEGATIVE_CACHE_TTL_MS = 60_000L
        const val MAX_ATTEMPTS = 4
        const val MAX_CONCURRENCY = 4
    }
}
