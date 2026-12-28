package com.streamflow.app.integrations.plugins

import com.streamflow.app.integrations.scrapers.ScraperResult
import com.streamflow.app.integrations.scrapers.ScraperSubtitle
import java.net.URI
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

enum class PluginKind { QUICKJS, CLOUDSTREAM }

/** One installed plugin repository (QuickJS bundle manifest or CloudStream extension repo). */
data class PluginRepository(
    val url: String,
    val name: String,
    val kind: PluginKind,
    val description: String = "",
)

/** One scrapable plugin entry advertised by a repository manifest. */
data class PluginDescriptor(
    val id: String,
    val repositoryUrl: String,
    val repoName: String,
    val kind: PluginKind,
    val name: String,
    val description: String,
    val version: String,
    val fileName: String,
    val downloadUrl: String,
    val supportedTypes: List<String> = emptyList(),
    val isAnimeOnly: Boolean = false,
    val installed: Boolean = false,
    val error: String? = null,
)

data class PluginRepositoryState(
    val repositories: List<PluginRepository> = emptyList(),
    val plugins: List<PluginDescriptor> = emptyList(),
)

data class ParsedPluginManifest(
    val name: String,
    val description: String = "",
    val kind: PluginKind,
    val plugins: List<PluginDescriptor>,
)

object PluginIds {
    fun forPlugin(repositoryUrl: String, kind: PluginKind, key: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("${repositoryUrl.trim()}|${kind.name}|${key.trim()}".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(12)
        return "plugin-$hex"
    }
}

/** Parses QuickJS plugin manifests and CloudStream repository manifests / plugin lists. */
object PluginManifestParser {

    fun parseQuickJsManifest(body: String, manifestUrl: String): ParsedPluginManifest? {
        val json = runCatching { JSONObject(body.trim()) }.getOrNull() ?: return null
        val scrapers = json.optJSONArray("scrapers") ?: return null
        val repoName = json.optString("name").trim().ifBlank { "QuickJS Repository" }
        val repoDescription = json.optString("description").trim()
        val plugins = buildList {
            for (i in 0 until scrapers.length()) {
                val item = scrapers.optJSONObject(i) ?: continue
                val key = item.optString("id").trim().ifBlank { item.optString("name").trim() }
                val fileName = item.optString("filename").trim()
                if (key.isEmpty() || fileName.isEmpty() || !isSafeRelativePath(fileName)) continue
                val name = item.optString("name").trim().ifBlank { key }
                val supportedTypes = item.optJSONArray("supportedTypes").stringList()
                add(
                    PluginDescriptor(
                        id = PluginIds.forPlugin(manifestUrl, PluginKind.QUICKJS, key),
                        repositoryUrl = manifestUrl,
                        repoName = repoName,
                        kind = PluginKind.QUICKJS,
                        name = name,
                        description = item.optString("description").trim(),
                        version = item.optString("version").trim(),
                        fileName = fileName,
                        downloadUrl = resolveUrl(manifestUrl, fileName),
                        supportedTypes = supportedTypes,
                        isAnimeOnly = isAnimeOnly(supportedTypes),
                    ),
                )
            }
        }
        if (plugins.isEmpty()) return null
        return ParsedPluginManifest(
            name = repoName,
            description = repoDescription,
            kind = PluginKind.QUICKJS,
            plugins = plugins,
        )
    }

    /** Parses `/manifest.json` with `pluginLists` (CloudStream repository format). */
    fun parseCloudStreamRepository(body: String, manifestUrl: String): CloudStreamRepoManifest? {
        val json = runCatching { JSONObject(body.trim()) }.getOrNull() ?: return null
        val lists = json.optJSONArray("pluginLists") ?: return null
        val urls = buildList {
            for (i in 0 until lists.length()) {
                val raw = lists.optString(i).trim()
                if (raw.isNotEmpty()) add(resolveUrl(manifestUrl, raw))
            }
        }
        if (urls.isEmpty()) return null
        return CloudStreamRepoManifest(
            name = json.optString("name").trim().ifBlank { "CloudStream Repository" },
            description = json.optString("description").trim(),
            pluginListUrls = urls,
        )
    }

    /** Parses a CloudStream plugin list JSON array (plugin entries point at `.cs3` files). */
    fun parseCloudStreamPluginList(
        body: String,
        listUrl: String,
        repositoryUrl: String = listUrl,
        repoName: String = "CloudStream Repository",
    ): List<PluginDescriptor> {
        val entries = extractCloudStreamEntries(body) ?: return emptyList()
        val plugins = buildList {
            for (i in 0 until entries.length()) {
                val item = entries.optJSONObject(i) ?: continue
                val internalName = item.optString("id").trim().ifBlank { item.optString("internalName").trim() }
                val name = item.optString("name").trim().ifBlank { internalName }
                val rawUrl = item.optString("url").trim()
                if (name.isEmpty() || rawUrl.isEmpty()) continue
                val key = internalName.ifBlank { name }
                val file = rawUrl.substringBefore('?').substringAfterLast('/').ifBlank { "$key.cs3" }
                val supportedTypes = item.optJSONArray("tvTypes").stringList()
                    .ifEmpty { item.optJSONArray("supportedTypes").stringList() }
                add(
                    PluginDescriptor(
                        id = PluginIds.forPlugin(repositoryUrl, PluginKind.CLOUDSTREAM, key),
                        repositoryUrl = repositoryUrl,
                        repoName = repoName,
                        kind = PluginKind.CLOUDSTREAM,
                        name = name,
                        description = item.optString("description").trim(),
                        version = item.optString("version").trim(),
                        fileName = file,
                        downloadUrl = resolveUrl(listUrl, rawUrl),
                        supportedTypes = supportedTypes,
                        isAnimeOnly = isAnimeOnly(supportedTypes),
                    ),
                )
            }
        }
        return plugins
    }

    /** Parses a direct CloudStream plugin array (`[...]`) when the repo URL points straight at it. */
    fun parseCloudStreamDirectList(body: String, listUrl: String): ParsedPluginManifest? {
        val entries = extractCloudStreamEntries(body) ?: return null
        val name = inferRepoName(listUrl)
        val plugins = parseCloudStreamPluginList(body, listUrl, repositoryUrl = listUrl, repoName = name)
        if (plugins.isEmpty()) return null
        return ParsedPluginManifest(name = name, kind = PluginKind.CLOUDSTREAM, plugins = plugins)
    }

    private fun extractCloudStreamEntries(body: String): JSONArray? {
        val trimmed = body.trim()
        if (!trimmed.startsWith("[")) return null
        return runCatching { JSONArray(trimmed) }.getOrNull()
    }

    private fun JSONArray?.stringList(): List<String> {
        if (this == null) return emptyList()
        val out = ArrayList<String>(length())
        for (i in 0 until length()) {
            val value = optString(i).trim()
            if (value.isNotEmpty()) out += value
        }
        return out
    }

    private fun isAnimeOnly(types: List<String>): Boolean {
        if (types.isEmpty()) return false
        return types.all { it.equals("anime", ignoreCase = true) || it.contains("anime", ignoreCase = true) }
    }

    private fun isSafeRelativePath(path: String): Boolean {
        val normalized = path.replace('\\', '/')
        if (normalized.startsWith("http://") || normalized.startsWith("https://")) return true
        if (normalized.startsWith("/")) return false
        return normalized.split('/').none { it == ".." }
    }

    fun resolveUrl(baseUrl: String, relative: String): String {
        val ref = relative.trim()
        if (ref.startsWith("http://", ignoreCase = true) || ref.startsWith("https://", ignoreCase = true)) return ref
        return runCatching { URI(baseUrl).resolve(ref).toString() }.getOrElse {
            val dir = baseUrl.substringBeforeLast('/', "")
            if (ref.startsWith("/")) {
                val root = Regex("^https?://[^/]+", RegexOption.IGNORE_CASE).find(baseUrl)?.value.orEmpty()
                root + ref
            } else {
                "$dir/$ref"
            }
        }
    }

    fun inferRepoName(url: String): String {
        val path = url.substringAfter("://").substringBefore("?").trimEnd('/')
        val segment = path.split('/').lastOrNull { it.isNotBlank() }?.removeSuffix(".json")
        return segment?.takeIf { it.isNotBlank() } ?: "Repository"
    }

    data class CloudStreamRepoManifest(
        val name: String,
        val description: String,
        val pluginListUrls: List<String>,
    )
}

/** JSON (de)serialization for the persisted plugin registry. */
object PluginStateCodec {
    fun encode(state: PluginRepositoryState): String {
        val root = JSONObject()
        root.put(
            "repositories",
            JSONArray().apply {
                state.repositories.forEach { repo ->
                    put(
                        JSONObject()
                            .put("url", repo.url)
                            .put("name", repo.name)
                            .put("kind", repo.kind.name)
                            .put("description", repo.description),
                    )
                }
            },
        )
        root.put(
            "plugins",
            JSONArray().apply {
                state.plugins.forEach { plugin ->
                    put(
                        JSONObject()
                            .put("id", plugin.id)
                            .put("repositoryUrl", plugin.repositoryUrl)
                            .put("repoName", plugin.repoName)
                            .put("kind", plugin.kind.name)
                            .put("name", plugin.name)
                            .put("description", plugin.description)
                            .put("version", plugin.version)
                            .put("fileName", plugin.fileName)
                            .put("downloadUrl", plugin.downloadUrl)
                            .put("supportedTypes", JSONArray(plugin.supportedTypes))
                            .put("isAnimeOnly", plugin.isAnimeOnly)
                            .put("installed", plugin.installed)
                            .put("error", plugin.error ?: JSONObject.NULL),
                    )
                }
            },
        )
        return root.toString()
    }

    fun decode(raw: String?): PluginRepositoryState {
        if (raw.isNullOrBlank()) return PluginRepositoryState()
        return runCatching {
            val root = JSONObject(raw)
            val repositories = mutableListOf<PluginRepository>()
            root.optJSONArray("repositories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val url = o.optString("url").trim()
                    if (url.isEmpty()) continue
                    repositories += PluginRepository(
                        url = url,
                        name = o.optString("name").trim(),
                        kind = runCatching { PluginKind.valueOf(o.optString("kind")) }
                            .getOrDefault(PluginKind.QUICKJS),
                        description = o.optString("description").trim(),
                    )
                }
            }
            val plugins = mutableListOf<PluginDescriptor>()
            root.optJSONArray("plugins")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isEmpty()) continue
                    val types = mutableListOf<String>()
                    o.optJSONArray("supportedTypes")?.let { t ->
                        for (j in 0 until t.length()) {
                            val value = t.optString(j).trim()
                            if (value.isNotEmpty()) types += value
                        }
                    }
                    plugins += PluginDescriptor(
                        id = id,
                        repositoryUrl = o.optString("repositoryUrl").trim(),
                        repoName = o.optString("repoName").trim(),
                        kind = runCatching { PluginKind.valueOf(o.optString("kind")) }
                            .getOrDefault(PluginKind.QUICKJS),
                        name = o.optString("name").trim(),
                        description = o.optString("description").trim(),
                        version = o.optString("version").trim(),
                        fileName = o.optString("fileName").trim(),
                        downloadUrl = o.optString("downloadUrl").trim(),
                        supportedTypes = types,
                        isAnimeOnly = o.optBoolean("isAnimeOnly", false),
                        installed = o.optBoolean("installed", false),
                        error = if (o.isNull("error")) null else o.optString("error").trim().takeIf { it.isNotEmpty() },
                    )
                }
            }
            PluginRepositoryState(repositories, plugins)
        }.getOrDefault(PluginRepositoryState())
    }
}

/** Maps the JSON array returned by JS plugins (`getStreams`) onto native scraper results. */
object PluginResultParser {

    fun parse(json: String, providerName: String? = null): List<ScraperResult> {
        val array = runCatching { JSONArray(json.trim()) }.getOrNull() ?: return emptyList()
        val out = ArrayList<ScraperResult>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val url = when (val raw = item.opt("url")) {
                is String -> clean(raw)
                is JSONObject -> clean(raw.optString("url"))
                else -> null
            } ?: continue
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) continue

            val subtitles = ArrayList<ScraperSubtitle>()
            item.optJSONArray("subtitles")?.let { subs ->
                for (j in 0 until subs.length()) {
                    val sub = subs.optJSONObject(j) ?: continue
                    val subUrl = clean(sub.optString("url")) ?: continue
                    val lang = clean(sub.optString("language")) ?: clean(sub.optString("lang")) ?: "Unknown"
                    subtitles += ScraperSubtitle(
                        id = clean(sub.optString("id")) ?: subUrl,
                        url = subUrl,
                        lang = lang,
                        addonName = clean(sub.optString("name")) ?: providerName,
                        label = clean(sub.optString("label")),
                        isStreamProvided = true,
                        headers = stringMap(sub.optJSONObject("headers")),
                    )
                }
            }

            val behaviorHints = item.optJSONObject("behaviorHints")
            out += ScraperResult(
                title = clean(item.optString("title")) ?: clean(item.optString("name")) ?: "Unknown",
                name = clean(item.optString("name")),
                url = url,
                quality = clean(item.optString("quality")),
                size = clean(item.optString("size")),
                language = clean(item.optString("language")),
                provider = clean(item.optString("provider")) ?: providerName,
                type = clean(item.optString("type")),
                seeders = item.optInt("seeders").takeIf { it > 0 || item.has("seeders") && !item.isNull("seeders") },
                peers = item.optInt("peers").takeIf { it > 0 || item.has("peers") && !item.isNull("peers") },
                infoHash = clean(item.optString("infoHash")),
                fileIdx = if (item.has("fileIdx") && !item.isNull("fileIdx")) item.optInt("fileIdx") else null,
                fileName = clean(item.optString("fileName")) ?: behaviorHints?.let { clean(it.optString("filename")) },
                mimeType = clean(item.optString("mimeType")),
                headers = stringMap(item.optJSONObject("headers")),
                subtitles = subtitles,
                audioDelayMs = behaviorHints?.let { if (it.has("audioDelayMs") && !it.isNull("audioDelayMs")) it.optInt("audioDelayMs") else null },
                audioDelayLanguage = behaviorHints?.let { clean(it.optString("audioDelayLanguage")) },
            )
        }
        return out
    }

    private fun clean(raw: String?): String? {
        val value = raw?.trim() ?: return null
        if (value.isEmpty() || value == "null" || value == "undefined" || value.contains("[object")) return null
        return value
    }

    private fun stringMap(obj: JSONObject?): Map<String, String>? {
        if (obj == null || obj.length() == 0) return null
        val out = LinkedHashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = clean(obj.optString(key)) ?: continue
            out[key] = value
        }
        return out.takeIf { it.isNotEmpty() }
    }
}
