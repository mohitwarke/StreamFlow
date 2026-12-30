package com.streamflow.app.integrations.plugins

import android.util.Log
import com.streamflow.app.core.common.UrlValidationResult
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.integrations.addons.ResolvedStreamCandidate
import com.streamflow.app.integrations.scrapers.NativeScraper
import com.streamflow.app.integrations.scrapers.NativeScrapers
import com.streamflow.app.integrations.scrapers.ScrapeRequest
import com.streamflow.app.integrations.scrapers.ScraperHttp
import com.streamflow.app.integrations.scrapers.ScraperResult
import com.streamflow.app.playback.ProviderOutcome
import com.streamflow.app.playback.StreamCandidateProvider
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Manages user-installed plugin repositories (QuickJS JavaScript bundles and CloudStream `.cs3`
 * extension repositories), downloads plugin files on demand and exposes enabled plugins as
 * [StreamCandidateProvider]s alongside native scrapers and addons.
 */
class PluginManager(
    private val storageDir: File,
    private val http: ScraperHttp = ScraperHttp.shared,
    private val runtimes: Map<PluginKind, PluginRuntime> = mapOf(
        PluginKind.QUICKJS to QuickJsPluginRuntime(http),
    ),
    private val readPersistedState: suspend () -> String = { "" },
    private val writePersistedState: suspend (String) -> Unit = {},
) {
    private val _state = MutableStateFlow(PluginRepositoryState())
    val state: StateFlow<PluginRepositoryState> = _state.asStateFlow()

    private val stateMutex = Mutex()
    private val inFlightPluginIds = ConcurrentHashMap.newKeySet<String>()
    private var initialized = false

    private sealed interface SharedRequestResult {
        data class Resolved(val request: ScrapeRequest?) : SharedRequestResult
        data object Retry : SharedRequestResult
    }

    private class SharedRequestAttempt {
        val result = CompletableDeferred<SharedRequestResult>()
    }

    suspend fun initialize() {
        stateMutex.withLock {
            if (initialized) return@withLock
            val loaded = PluginStateCodec.decode(readPersistedState())
            val reconciled = loaded.copy(
                plugins = loaded.plugins.map { plugin ->
                    val installed = plugin.installed && fileFor(plugin).exists()
                    if (installed == plugin.installed) plugin else plugin.copy(installed = installed)
                },
            )
            _state.value = reconciled
            initialized = true
            if (reconciled != loaded) persist(reconciled)
        }
    }

    suspend fun addRepository(rawUrl: String): Result<PluginRepository> {
        initialize()
        val normalized = normalizeUrl(rawUrl) ?: return Result.failure(
            IllegalArgumentException("Enter a valid http:// or https:// plugin repository URL."),
        )
        if (_state.value.repositories.any { it.url == normalized }) {
            return refreshRepository(normalized).map { repo ->
                _state.value.repositories.firstOrNull { it.url == normalized } ?: repo
            }
        }
        val fetched = fetchRepository(normalized).getOrElse { return Result.failure(it) }
        updateState { current ->
            val oldById = current.plugins.filter { it.repositoryUrl == normalized }.associateBy { it.id }
            val mergedPlugins = fetched.plugins.map { plugin ->
                val old = oldById[plugin.id]
                plugin.copy(installed = old?.installed == true && fileFor(old).exists())
            }
            current.copy(
                repositories = current.repositories.filterNot { it.url == normalized } + fetched.repository,
                plugins = current.plugins.filterNot { it.repositoryUrl == normalized } + mergedPlugins,
            )
        }
        return Result.success(fetched.repository)
    }

    suspend fun refreshRepository(url: String): Result<PluginRepository> {
        initialize()
        val repo = _state.value.repositories.firstOrNull { it.url == url }
            ?: return Result.failure(IllegalArgumentException("Repository not found."))
        val fetched = fetchRepository(url).getOrElse { return Result.failure(it) }
        val oldById = _state.value.plugins.filter { it.repositoryUrl == url }.associateBy { it.id }
        val removed = oldById.values.filter { old -> fetched.plugins.none { it.id == old.id } }
        removed.forEach { descriptor ->
            runCatching { fileFor(descriptor).delete() }
            logDebug("Removed plugin ${descriptor.name} from ${repo.name}")
        }
        val mergedPlugins = fetched.plugins.map { plugin ->
            val old = oldById[plugin.id]
            val wasInstalled = old?.installed == true && fileFor(old).exists()
            plugin.copy(installed = wasInstalled)
        }
        updateState { current ->
            current.copy(
                repositories = current.repositories.map { if (it.url == url) fetched.repository else it },
                plugins = current.plugins.filterNot { it.repositoryUrl == url } + mergedPlugins,
            )
        }
        // Best-effort update of already-installed plugins to the latest repository version.
        for (plugin in mergedPlugins.filter { it.installed }) {
            val old = oldById[plugin.id]
            if (old == null || old.downloadUrl != plugin.downloadUrl || old.version != plugin.version) {
                downloadAndWrite(plugin)
            }
        }
        return Result.success(fetched.repository)
    }

    suspend fun removeRepository(url: String) {
        initialize()
        val removed = _state.value.plugins.filter { it.repositoryUrl == url }
        removed.forEach { descriptor ->
            val file = fileFor(descriptor)
            runCatching {
                file.setWritable(true)
                file.delete()
            }
        }
        updateState { current ->
            current.copy(
                repositories = current.repositories.filterNot { it.url == url },
                plugins = current.plugins.filterNot { it.repositoryUrl == url },
            )
        }
    }

    suspend fun installPlugin(pluginId: String): Result<PluginDescriptor> {
        initialize()
        val descriptor = _state.value.plugins.firstOrNull { it.id == pluginId }
            ?: return Result.failure(IllegalArgumentException("Plugin not found."))
        val result = downloadAndWrite(descriptor)
        result.onFailure { error ->
            updateState { current ->
                current.copy(
                    plugins = current.plugins.map { plugin ->
                        if (plugin.id == pluginId) {
                            plugin.copy(installed = fileFor(plugin).exists(), error = error.message)
                        } else {
                            plugin
                        }
                    },
                )
            }
        }
        if (result.isFailure) return Result.failure(result.exceptionOrNull() ?: IllegalStateException("Download failed"))
        var updated: PluginDescriptor? = null
        updateState { current ->
            current.copy(
                plugins = current.plugins.map { plugin ->
                    if (plugin.id == pluginId) {
                        plugin.copy(installed = true, error = null).also { updated = it }
                    } else {
                        plugin
                    }
                },
            )
        }
        return Result.success(updated ?: descriptor.copy(installed = true))
    }

    suspend fun uninstallPlugin(pluginId: String) {
        initialize()
        val descriptor = _state.value.plugins.firstOrNull { it.id == pluginId } ?: return
        val file = fileFor(descriptor)
        runCatching {
            file.setWritable(true)
            file.delete()
        }
        updateState { current ->
            current.copy(
                plugins = current.plugins.map { plugin ->
                    if (plugin.id == pluginId) plugin.copy(installed = false, error = null) else plugin
                },
            )
        }
    }

    suspend fun probeRepository(rawUrl: String): Result<PluginRepository> {
        val normalized = normalizeUrl(rawUrl)
            ?: return Result.failure(IllegalArgumentException("Enter a valid http:// or https:// plugin repository URL."))
        return fetchRepository(normalized).map { it.repository }
    }

    fun candidateProviders(
        enabledPluginIds: Set<String>,
        requestProvider: suspend () -> ScrapeRequest?,
    ): List<StreamCandidateProvider> {
        val eligible = _state.value.plugins.filter { plugin ->
            plugin.installed && plugin.id in enabledPluginIds && fileFor(plugin).exists()
        }
        if (eligible.isEmpty() || enabledPluginIds.isEmpty()) return emptyList()

        val requestLock = Any()
        var requestAttempt: SharedRequestAttempt? = null
        var cachedRequest: ScrapeRequest? = null
        var requestResolved = false
        suspend fun sharedRequest(): ScrapeRequest? {
            while (true) {
                var owner = false
                val attempt: SharedRequestAttempt
                synchronized(requestLock) {
                    if (requestResolved) return cachedRequest
                    val existing = requestAttempt
                    if (existing != null) {
                        attempt = existing
                    } else {
                        attempt = SharedRequestAttempt()
                        requestAttempt = attempt
                        owner = true
                    }
                }
                if (owner) {
                    var outcome: SharedRequestResult = SharedRequestResult.Retry
                    try {
                        val resolved = withTimeoutOrNull(4_000L) { requestProvider() }
                        synchronized(requestLock) {
                            cachedRequest = resolved
                            requestResolved = true
                            if (requestAttempt === attempt) requestAttempt = null
                        }
                        outcome = SharedRequestResult.Resolved(resolved)
                    } catch (e: CancellationException) {
                        // Cancelling the first provider must not poison the shared lookup for the others.
                        synchronized(requestLock) {
                            if (requestAttempt === attempt) requestAttempt = null
                        }
                        throw e
                    } catch (_: Throwable) {
                        synchronized(requestLock) {
                            cachedRequest = null
                            requestResolved = true
                            if (requestAttempt === attempt) requestAttempt = null
                        }
                        outcome = SharedRequestResult.Resolved(null)
                    } finally {
                        attempt.result.complete(outcome)
                    }
                }
                when (val result = attempt.result.await()) {
                    is SharedRequestResult.Resolved -> return result.request
                    SharedRequestResult.Retry -> continue
                }
            }
        }

        return eligible.map { descriptor ->
            val runtime = runtimes[descriptor.kind] ?: DisabledPluginRuntime
            val adapter = PluginNativeScraper(descriptor)
            val file = fileFor(descriptor)
            object : StreamCandidateProvider {
                override val providerId: String = descriptor.id
                override val displayName: String = descriptor.name
                override val budgetMs: Long = when (descriptor.kind) {
                    PluginKind.QUICKJS -> QUICKJS_PROVIDER_BUDGET_MS
                    PluginKind.CLOUDSTREAM -> CLOUDSTREAM_PROVIDER_BUDGET_MS
                }
                override val isPriority: Boolean = false
                override val isLastResort: Boolean = false
                override val isPlugin: Boolean = true
                override val isAnimeOnly: Boolean = descriptor.isAnimeOnly
                override val supportsRetry: Boolean = false

                override suspend fun fetchCandidates(): List<ResolvedStreamCandidate> =
                    (fetchOutcome() as? ProviderOutcome.Success)?.candidates.orEmpty()

                override suspend fun fetchOutcome(): ProviderOutcome {
                    val request = sharedRequest() ?: return ProviderOutcome.Skipped("missing-request")
                    if (descriptor.isAnimeOnly) {
                        if (request.tmdbId.isBlank()) return ProviderOutcome.Skipped("no-tmdb-id")
                        val isAnime = withTimeoutOrNull(ANIME_CHECK_WAIT_MS) {
                            http.isAnimeTmdbOrNull(request.tmdbId, isMovie = request.isMovie)
                        } ?: return ProviderOutcome.NetworkError("anime-lookup-failed")
                        if (!isAnime) return ProviderOutcome.Skipped("not-anime")
                    }
                    // Prevent overlapping executions of the same blocking plugin file after a timeout.
                    // The runtime gate also keeps the plugin busy until a timed-out worker actually exits.
                    if (!inFlightPluginIds.add(descriptor.id)) {
                        return ProviderOutcome.Skipped("plugin-busy")
                    }
                    val results = try {
                        runtime.execute(descriptor, file, request)
                    } catch (error: PluginTimeoutException) {
                        logDebug("Plugin ${descriptor.name} timed out: ${error.message}")
                        return ProviderOutcome.Timeout
                    } catch (error: PluginBusyException) {
                        logDebug("Plugin ${descriptor.name} is still running: ${error.message}")
                        return ProviderOutcome.Skipped("plugin-busy")
                    } catch (e: CancellationException) {
                        if (!currentCoroutineContext().isActive) throw e
                        // A runtime-internal timeout/cancellation must not cancel the whole resolution.
                        logDebug("Plugin ${descriptor.name} cancelled internally: ${e.message}")
                        return ProviderOutcome.Timeout
                    } catch (error: IOException) {
                        logDebug("Plugin ${descriptor.name} network error: ${error.message}")
                        return ProviderOutcome.NetworkError(error.message)
                    } catch (error: Throwable) {
                        logDebug("Plugin ${descriptor.name} failed: ${error.message}")
                        return ProviderOutcome.NetworkError(error.message)
                    } finally {
                        inFlightPluginIds.remove(descriptor.id)
                    }
                    val mapped = results
                        .mapNotNull { result -> NativeScrapers.resultToCandidate(adapter, result, 0) }
                        .distinctBy { it.url }
                        .take(MAX_RESULTS_PER_PLUGIN)
                    return if (mapped.isEmpty()) ProviderOutcome.Empty else ProviderOutcome.Success(mapped)
                }
            }
        }
    }

    private suspend fun fetchRepository(url: String): Result<FetchedRepository> {
        val response = fetchText(url)
            ?: return Result.failure(IllegalStateException("Could not reach plugin repository."))
        if (!response.ok) {
            return Result.failure(IllegalStateException("Repository returned HTTP ${response.code}."))
        }
        val body = response.text.trim()
        if (body.isEmpty()) return Result.failure(IllegalStateException("Repository manifest is empty."))

        val quickJs = PluginManifestParser.parseQuickJsManifest(body, url)
        if (quickJs != null) {
            return Result.success(
                FetchedRepository(
                    repository = PluginRepository(
                        url = url,
                        name = quickJs.name,
                        kind = PluginKind.QUICKJS,
                        description = quickJs.description,
                    ),
                    plugins = quickJs.plugins.map { it.copy(repositoryUrl = url, repoName = quickJs.name) },
                ),
            )
        }

        val csRepo = PluginManifestParser.parseCloudStreamRepository(body, url)
        if (csRepo != null) {
            val all = mutableListOf<PluginDescriptor>()
            for (listUrl in csRepo.pluginListUrls) {
                val listResponse = fetchText(listUrl) ?: continue
                if (!listResponse.ok) continue
                all.addAll(
                    PluginManifestParser.parseCloudStreamPluginList(
                        body = listResponse.text,
                        listUrl = listUrl,
                        repositoryUrl = url,
                        repoName = csRepo.name,
                    ),
                )
            }
            if (all.isEmpty()) {
                return Result.failure(IllegalStateException("Repository has no plugins."))
            }
            return Result.success(
                FetchedRepository(
                    repository = PluginRepository(
                        url = url,
                        name = csRepo.name,
                        kind = PluginKind.CLOUDSTREAM,
                        description = csRepo.description,
                    ),
                    plugins = all.distinctBy { it.id },
                ),
            )
        }

        val direct = PluginManifestParser.parseCloudStreamDirectList(body, url)
        if (direct != null) {
            return Result.success(
                FetchedRepository(
                    repository = PluginRepository(
                        url = url,
                        name = direct.name,
                        kind = PluginKind.CLOUDSTREAM,
                        description = direct.description,
                    ),
                    plugins = direct.plugins.map { it.copy(repositoryUrl = url, repoName = direct.name) },
                ),
            )
        }
        return Result.failure(IllegalStateException("Unsupported plugin repository format."))
    }

    private suspend fun fetchText(url: String): com.streamflow.app.integrations.scrapers.ScraperResponse? {
        return http.fetch(
            url = url,
            headers = mapOf(
                "User-Agent" to DEFAULT_UA,
                "Accept" to "application/json,text/plain,*/*",
                "Cache-Control" to "no-cache",
            ),
            timeoutMs = 15_000L,
            maxBytes = MAX_MANIFEST_BYTES,
        )
    }

    private suspend fun downloadAndWrite(descriptor: PluginDescriptor): Result<File> = withContext(Dispatchers.IO) {
        val maxBytes = when (descriptor.kind) {
            PluginKind.QUICKJS -> MAX_QUICKJS_BYTES
            PluginKind.CLOUDSTREAM -> MAX_CLOUDSTREAM_BYTES
        }
        val response = http.fetch(
            url = descriptor.downloadUrl,
            headers = mapOf(
                "User-Agent" to DEFAULT_UA,
                "Accept" to "*/*",
                "Cache-Control" to "no-cache",
            ),
            method = "GET",
            timeoutMs = 30_000L,
            maxBytes = maxBytes,
        ) ?: return@withContext Result.failure(IllegalStateException("Download failed."))
        if (!response.ok) {
            return@withContext Result.failure(IllegalStateException("Plugin download returned HTTP ${response.code}."))
        }
        val bytes = response.body
        if (bytes.isEmpty()) return@withContext Result.failure(IllegalStateException("Downloaded plugin is empty."))
        if (bytes.size >= maxBytes) {
            return@withContext Result.failure(IllegalStateException("Plugin file exceeds size limit."))
        }
        val head = String(bytes, 0, minOf(bytes.size, 64), Charsets.UTF_8).trimStart().lowercase()
        if (head.startsWith("<!doctype html") || head.startsWith("<html")) {
            return@withContext Result.failure(IllegalStateException("Server returned HTML instead of a plugin file."))
        }
        val target = fileFor(descriptor)
        target.parentFile?.mkdirs()
        val partial = File(target.parentFile, "${target.name}.part")
        runCatching {
            partial.writeBytes(bytes)
            if (target.exists()) {
                target.setWritable(true)
                target.delete()
            }
            if (!partial.renameTo(target)) {
                target.writeBytes(bytes)
                partial.delete()
            }
        }.onFailure { error ->
            partial.delete()
            return@withContext Result.failure(IllegalStateException(error.message ?: "Could not save plugin file."))
        }
        logDebug("Installed ${descriptor.name} (${bytes.size} bytes)")
        Result.success(target)
    }

    private fun fileFor(descriptor: PluginDescriptor): File {
        val dir = File(storageDir, if (descriptor.kind == PluginKind.QUICKJS) "quickjs" else "cloudstream")
        val extension = when (descriptor.kind) {
            PluginKind.QUICKJS -> ".js"
            PluginKind.CLOUDSTREAM -> ".cs3"
        }
        return File(dir, "${descriptor.id}$extension")
    }

    private fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return when (val validation = UrlValidator.validateAndNormalize(trimmed)) {
            is UrlValidationResult.Valid -> validation.normalizedUrl
            is UrlValidationResult.Invalid -> null
        }
    }

    private suspend fun updateState(transform: (PluginRepositoryState) -> PluginRepositoryState) {
        stateMutex.withLock {
            val next = transform(_state.value)
            _state.value = next
            persist(next)
        }
    }

    private suspend fun persist(state: PluginRepositoryState) {
        runCatching { writePersistedState(PluginStateCodec.encode(state)) }
    }

    private fun logDebug(message: String) {
        runCatching { Log.d(TAG, message) }
    }

    private data class FetchedRepository(
        val repository: PluginRepository,
        val plugins: List<PluginDescriptor>,
    )

    private class PluginNativeScraper(private val descriptor: PluginDescriptor) : NativeScraper {
        override val id: String = descriptor.id
        override val name: String = descriptor.name
        override val description: String = descriptor.description
        override val budgetMs: Long = when (descriptor.kind) {
            PluginKind.QUICKJS -> QUICKJS_PROVIDER_BUDGET_MS
            PluginKind.CLOUDSTREAM -> CLOUDSTREAM_PROVIDER_BUDGET_MS
        }
        override suspend fun getStreams(req: ScrapeRequest): List<ScraperResult> = emptyList()
    }

    private companion object {
        const val TAG = "PluginManager"
        const val DEFAULT_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
        const val MAX_MANIFEST_BYTES = 2_000_000
        const val MAX_QUICKJS_BYTES = 5_000_000
        const val MAX_CLOUDSTREAM_BYTES = 12_000_000
        const val QUICKJS_PROVIDER_BUDGET_MS = 35_000L
        const val CLOUDSTREAM_PROVIDER_BUDGET_MS = 45_000L
        const val ANIME_CHECK_WAIT_MS = 2_000L
        const val MAX_RESULTS_PER_PLUGIN = 24
    }
}
