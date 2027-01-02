package com.streamflow.app.integrations.plugins

import android.content.Context
import android.util.Log
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.AcraApplication
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.streamflow.app.integrations.scrapers.ScrapeRequest
import com.streamflow.app.integrations.scrapers.ScraperResult
import com.streamflow.app.integrations.scrapers.ScraperSubtitle
import dalvik.system.DexClassLoader
import dalvik.system.DexFile
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * Loads CloudStream `.cs3` extensions with [DexClassLoader] in-process. Supports modern
 * `@CloudstreamPlugin` + `BasePlugin` extensions as well as legacy `Plugin` subclasses via the
 * compatibility shim in `com.lagradost.cloudstream3.plugins`, and bridges their text-search
 * MainAPI interface to StreamFlow's TMDB-id [ScrapeRequest].
 */
class CloudStreamPluginRuntime(
    private val context: Context?,
) : PluginRuntime {

    override val kind: PluginKind = PluginKind.CLOUDSTREAM

    private data class LoadedExtension(val stamp: Long, val apis: List<MainAPI>)

    private val cache = ConcurrentHashMap<String, LoadedExtension>()
    private val loadLock = Any()
    private val executionGate = PluginExecutionGate()

    override suspend fun execute(
        descriptor: PluginDescriptor,
        file: File,
        request: ScrapeRequest,
    ): List<ScraperResult> {
        val ctx = context ?: return emptyList()
        if (!file.exists() || file.length() <= 0L) return emptyList()
        return executionGate.run(descriptor.id, EXTENSION_TIMEOUT_MS) {
            try {
                AcraApplication.context = ctx
                val apis = loadApis(ctx, file)
                val api = apis.firstOrNull()
                if (api == null) {
                    emptyList()
                } else {
                    kotlinx.coroutines.runBlocking { executeApi(api, descriptor, request) }
                }
            } catch (e: java.io.IOException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "CloudStream extension ${descriptor.name} failed: ${e.javaClass.simpleName}: ${e.message}")
                throw IllegalStateException(e.message ?: e.javaClass.simpleName, e)
            }
        }
    }

    private suspend fun executeApi(
        api: MainAPI,
        descriptor: PluginDescriptor,
        request: ScrapeRequest,
    ): List<ScraperResult> {
        val query = request.title.trim()
        if (query.isEmpty()) return emptyList()
        val results = try {
            api.search(query, 1)?.items.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.io.IOException) {
            throw e
        } catch (error: Throwable) {
            Log.d(TAG, "${descriptor.name} search failed: ${error.message}")
            throw IllegalStateException("${descriptor.name} search failed: ${error.message ?: error.javaClass.simpleName}", error)
        }
        if (results.isEmpty()) return emptyList()
        val match = bestSearchMatch(results, query, request)
        val loaded = try {
            api.load(match.url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.io.IOException) {
            throw e
        } catch (error: Throwable) {
            Log.d(TAG, "${descriptor.name} load failed: ${error.message}")
            throw IllegalStateException("${descriptor.name} load failed: ${error.message ?: error.javaClass.simpleName}", error)
        } ?: return emptyList()
        val data = selectEpisodeData(loaded, request) ?: return emptyList()

        val links = Collections.synchronizedList(mutableListOf<ExtractorLink>())
        val subtitles = Collections.synchronizedList(mutableListOf<SubtitleFile>())
        try {
            api.loadLinks(
                data = data,
                isCasting = false,
                subtitleCallback = { subtitle -> subtitles.add(subtitle) },
                callback = { link -> links.add(link) },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.io.IOException) {
            throw e
        } catch (error: Throwable) {
            if (links.isEmpty()) {
                throw IllegalStateException("${descriptor.name} loadLinks failed: ${error.message ?: error.javaClass.simpleName}", error)
            }
        }
        if (links.isEmpty()) return emptyList()

        val subs = subtitles.mapNotNull { sub ->
            val url = sub.url.trim()
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                return@mapNotNull null
            }
            ScraperSubtitle(
                id = url,
                url = url,
                lang = sub.lang.trim().ifBlank { "Unknown" },
                addonName = descriptor.name,
                isStreamProvided = true,
                headers = sub.headers?.takeIf { it.isNotEmpty() },
                label = sub.lang.trim().takeIf { it.isNotEmpty() },
            )
        }

        return links.mapNotNull { link ->
            val url = link.url.trim()
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                return@mapNotNull null
            }
            val headers = LinkedHashMap<String, String>()
            headers.putAll(link.headers)
            link.referer.trim().takeIf { it.isNotEmpty() }?.let { referer ->
                if (headers.keys.none { it.equals("Referer", ignoreCase = true) }) headers["Referer"] = referer
            }
            ScraperResult(
                title = link.name.trim().takeIf { it.isNotEmpty() }
                    ?: safeLoadTitle(loaded, match),
                name = link.source.trim().takeIf { it.isNotEmpty() } ?: descriptor.name,
                url = url,
                quality = qualityLabel(link.quality),
                language = null,
                provider = descriptor.name,
                type = when (link.type) {
                    ExtractorLinkType.M3U8 -> "hls"
                    ExtractorLinkType.DASH -> "dash"
                    else -> "direct"
                },
                headers = headers.takeIf { it.isNotEmpty() },
                subtitles = subs,
            )
        }.take(MAX_RESULTS)
    }

    private fun safeLoadTitle(loaded: com.lagradost.cloudstream3.LoadResponse, match: SearchResponse): String =
        loaded.name.trim().takeIf { it.isNotEmpty() }
            ?: match.name.trim().takeIf { it.isNotEmpty() }
            ?: "Unknown"

    private fun selectEpisodeData(
        loaded: com.lagradost.cloudstream3.LoadResponse,
        request: ScrapeRequest,
    ): String? {
        if (request.isMovie) {
            return (loaded as? MovieLoadResponse)?.dataUrl?.takeIf { it.isNotBlank() }
        }
        val episodes: List<Episode> = when (loaded) {
            is TvSeriesLoadResponse -> loaded.episodes
            is AnimeLoadResponse -> loaded.episodes.values.flatten()
            else -> emptyList()
        }
        if (episodes.isEmpty()) {
            return (loaded as? MovieLoadResponse)?.dataUrl?.takeIf { it.isNotBlank() }
        }
        val exact = episodes.firstOrNull { ep ->
            ep.episode == request.episode && (ep.season == request.season || ep.season == null)
        }
        val byEpisode = episodes.firstOrNull { it.episode == request.episode }
        val byIndex = episodes.getOrNull(request.episode - 1)
        return (exact ?: byEpisode ?: byIndex)?.data?.takeIf { it.isNotBlank() }
    }

    private fun bestSearchMatch(
        results: List<SearchResponse>,
        query: String,
        request: ScrapeRequest,
    ): SearchResponse {
        val target = normalize(query)
        if (target.isEmpty()) return results.first()
        return results.maxByOrNull { result ->
            val candidate = normalize(result.name.orEmpty())
            val similarity = when {
                candidate == target -> 100
                candidate.isBlank() -> 0
                candidate.contains(target) || target.contains(candidate) -> 75
                else -> tokenSimilarity(target, candidate)
            }
            val typeBonus = if (result.type?.name?.contains(if (request.isMovie) "Movie" else "Tv", true) == true) {
                1
            } else {
                0
            }
            similarity + typeBonus
        } ?: results.first()
    }

    private fun normalize(text: String): String =
        text.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun tokenSimilarity(a: String, b: String): Int {
        val left = a.split(' ').filter { it.isNotBlank() }.toSet()
        val right = b.split(' ').filter { it.isNotBlank() }.toSet()
        if (left.isEmpty() || right.isEmpty()) return 0
        val intersection = left.intersect(right).size
        val union = left.union(right).size
        return (intersection * 100) / union
    }

    private fun qualityLabel(quality: Int): String? = when {
        quality >= 2000 -> "4K"
        quality >= 1440 -> "1440p"
        quality >= 1080 -> "1080p"
        quality >= 720 -> "720p"
        quality >= 480 -> "480p"
        quality >= 360 -> "360p"
        quality > 0 -> "${quality}p"
        else -> null
    }

    @Suppress("DEPRECATION")
    private fun loadApis(ctx: Context, file: File): List<MainAPI> = synchronized(loadLock) {
        val key = file.absolutePath
        val stamp = file.lastModified()
        cache[key]?.takeIf { it.stamp == stamp }?.let { return it.apis }

        if (file.canWrite()) {
            file.setReadOnly()
        }
        val codeCache = File(ctx.codeCacheDir, "cs_dex_cache").apply { mkdirs() }
        val classLoader = DexClassLoader(file.absolutePath, codeCache.absolutePath, null, ctx.classLoader)
        val pluginClassName = readPluginClassName(file)

        val apiBefore = snapshotProviders()
        val loadedApis = mutableListOf<MainAPI>()

        val candidates = LinkedHashSet<String>()
        if (!pluginClassName.isNullOrBlank()) candidates.add(pluginClassName)
        runCatching {
            val dex = DexFile(file)
            try {
                val entries = dex.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement()
                    if (!name.contains('$')) candidates.add(name)
                }
            } finally {
                dex.close()
            }
        }

        var pluginInstance: Any? = null
        var pluginClass: Class<*>? = null
        for (className in candidates) {
            val clazz = runCatching { classLoader.loadClass(className) }.getOrNull() ?: continue
            val isPlugin = runCatching {
                BasePlugin::class.java.isAssignableFrom(clazz) ||
                    Plugin::class.java.isAssignableFrom(clazz) ||
                    clazz.isAnnotationPresent(CloudstreamPlugin::class.java)
            }.getOrDefault(false)
            if (!isPlugin) continue
            pluginClass = clazz
            pluginInstance = runCatching { clazz.getDeclaredConstructor().newInstance() }.getOrNull()
            if (pluginInstance != null) break
        }

        if (pluginInstance != null && pluginClass != null) {
            invokePluginLoad(pluginInstance, pluginClass, ctx, file, loadedApis)
        }

        if (loadedApis.isEmpty()) {
            val newlyRegistered = snapshotProviders().filterNot { provider -> provider in apiBefore }
            if (newlyRegistered.isNotEmpty()) {
                loadedApis.addAll(newlyRegistered)
            } else if (pluginInstance !is BasePlugin && pluginInstance !is Plugin) {
                loadedApis.addAll(scanMainApis(classLoader, candidates))
            }
        }

        if (loadedApis.isEmpty()) {
            loadedApis.addAll(scanMainApis(classLoader, candidates))
        }

        if (loadedApis.isNotEmpty() && loadedApis.any { it.javaClass.classLoader === classLoader }) {
            cache[key] = LoadedExtension(stamp, loadedApis)
        }
        loadedApis
    }

    private fun invokePluginLoad(
        instance: Any,
        clazz: Class<*>,
        ctx: Context,
        file: File,
        out: MutableList<MainAPI>,
    ) {
        when (instance) {
            is BasePlugin -> {
                instance.filename = file.name
                val before = snapshotProviders()
                runCatching { instance.load() }.onFailure { error ->
                    Log.w(TAG, "BasePlugin.load failed for ${file.name}: ${error.message}")
                }
                val added = snapshotProviders().filterNot { it in before }
                out.addAll(added)
            }
            is Plugin -> {
                instance.filename = file.name
                runCatching { instance.load(ctx) }.onFailure { error ->
                    Log.w(TAG, "Legacy Plugin.load failed for ${file.name}: ${error.message}")
                }
                out.addAll(runCatching { instance.registeredMainAPIs }.getOrDefault(emptyList()))
            }
            else -> {
                val before = snapshotProviders()
                runCatching {
                    val load = clazz.methods.firstOrNull { it.name == "load" && it.parameterCount == 0 }
                    if (load != null) load.invoke(instance) else {
                        val ctxLoad = clazz.methods.firstOrNull { it.name == "load" && it.parameterCount == 1 }
                        ctxLoad?.invoke(instance, ctx)
                    }
                }.onFailure { error ->
                    Log.w(TAG, "Reflective plugin load failed for ${file.name}: ${error.message}")
                }
                out.addAll(snapshotProviders().filterNot { it in before })
            }
        }
    }

    private fun scanMainApis(classLoader: ClassLoader, classNames: Set<String>): List<MainAPI> {
        val apis = mutableListOf<MainAPI>()
        for (className in classNames) {
            val clazz = runCatching { classLoader.loadClass(className) }.getOrNull() ?: continue
            if (!MainAPI::class.java.isAssignableFrom(clazz)) continue
            if (java.lang.reflect.Modifier.isAbstract(clazz.modifiers) || clazz.isInterface) continue
            if (clazz.enclosingClass != null) continue
            runCatching {
                @Suppress("UNCHECKED_CAST")
                val instance = clazz.getDeclaredConstructor().newInstance() as MainAPI
                apis.add(instance)
            }
        }
        return apis
    }

    private fun snapshotProviders(): List<MainAPI> = synchronized(APIHolder.allProviders) {
        APIHolder.allProviders.toList()
    }

    private fun readPluginClassName(file: File): String? = runCatching {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("manifest.json") ?: return null
            val json = zip.getInputStream(entry).bufferedReader().use { it.readText() }
            JSONObject(json).optString("pluginClassName").trim().takeIf { it.isNotEmpty() }
        }
    }.getOrNull()

    private companion object {
        const val TAG = "CloudStreamPlugin"
        // Stay below PluginManager's 45s provider budget and surface a typed timeout to the resolver.
        const val EXTENSION_TIMEOUT_MS = 40_000L
        const val MAX_RESULTS = 24
    }
}
