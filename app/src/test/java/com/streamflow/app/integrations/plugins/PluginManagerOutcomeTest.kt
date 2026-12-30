package com.streamflow.app.integrations.plugins

import com.streamflow.app.integrations.scrapers.ScrapeRequest
import com.streamflow.app.integrations.scrapers.ScraperHttp
import com.streamflow.app.integrations.scrapers.ScraperResult
import com.streamflow.app.playback.ProviderOutcome
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginManagerOutcomeTest {

    private class FakeRuntime(
        var behavior: suspend (PluginDescriptor, File, ScrapeRequest) -> List<ScraperResult>,
    ) : PluginRuntime {
        override val kind: PluginKind = PluginKind.QUICKJS
        override suspend fun execute(
            descriptor: PluginDescriptor,
            file: File,
            request: ScrapeRequest,
        ): List<ScraperResult> = behavior(descriptor, file, request)
    }

    private fun manager(
        tempDir: File,
        pluginId: String,
        runtime: PluginRuntime,
    ): PluginManager {
        val repoUrl = "https://plugins.example.com/manifest.json"
        val descriptor = PluginDescriptor(
            id = pluginId,
            repositoryUrl = repoUrl,
            repoName = "Test Repo",
            kind = PluginKind.QUICKJS,
            name = "Test Plugin",
            description = "test",
            version = "1.0.0",
            fileName = "$pluginId.js",
            downloadUrl = "https://plugins.example.com/$pluginId.js",
            installed = true,
        )
        val pluginFile = File(tempDir, "quickjs/$pluginId.js").apply {
            parentFile?.mkdirs()
            writeText("// test plugin")
        }
        assertTrue(pluginFile.exists())
        val persisted = PluginStateCodec.encode(
            PluginRepositoryState(
                repositories = listOf(
                    PluginRepository(
                        url = repoUrl,
                        name = "Test Repo",
                        kind = PluginKind.QUICKJS,
                        description = "test",
                    ),
                ),
                plugins = listOf(descriptor),
            ),
        )
        return PluginManager(
            storageDir = tempDir,
            http = ScraperHttp(),
            runtimes = mapOf(PluginKind.QUICKJS to runtime),
            readPersistedState = { persisted },
            writePersistedState = {},
        )
    }

    private suspend fun providerFor(
        manager: PluginManager,
        pluginId: String,
    ): com.streamflow.app.playback.StreamCandidateProvider {
        manager.initialize()
        return manager.candidateProviders(
            enabledPluginIds = setOf(pluginId),
            requestProvider = { ScrapeRequest("123", "movie", 1, 1) },
        ).single()
    }

    @Test
    fun mapsPluginRuntimeFailuresToTypedProviderOutcomes() = runBlocking {
        val tempDir = Files.createTempDirectory("streamflow-plugin-manager").toFile()
        try {
            val runtime = FakeRuntime { _, _, _ -> emptyList() }
            val manager = manager(tempDir, "plugin-timeout", runtime)
            val provider = providerFor(manager, "plugin-timeout")

            runtime.behavior = { _, _, _ -> throw PluginTimeoutException("slow") }
            assertEquals(ProviderOutcome.Timeout, provider.fetchOutcome())

            runtime.behavior = { _, _, _ -> throw PluginBusyException("busy") }
            assertEquals(ProviderOutcome.Skipped("plugin-busy"), provider.fetchOutcome())

            runtime.behavior = { _, _, _ -> throw PluginExecutionException("bad script", IllegalStateException()) }
            assertTrue(provider.fetchOutcome() is ProviderOutcome.NetworkError)

            runtime.behavior = { _, _, _ -> throw IOException("offline") }
            val offline = provider.fetchOutcome()
            assertTrue(offline is ProviderOutcome.NetworkError)
            assertEquals("offline", (offline as ProviderOutcome.NetworkError).message)

            runtime.behavior = { _, _, _ -> emptyList() }
            assertEquals(ProviderOutcome.Empty, provider.fetchOutcome())

            runtime.behavior = { _, _, _ ->
                listOf(
                    ScraperResult(
                        title = "Movie 1080p",
                        url = "https://cdn.example.com/movie.m3u8",
                        quality = "1080p",
                        provider = "Plugin",
                        type = "hls",
                    ),
                )
            }
            val success = provider.fetchOutcome() as ProviderOutcome.Success
            assertEquals(1, success.candidates.size)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun concurrentCallForSamePluginIsSkippedUntilFirstCompletes() = runBlocking {
        val tempDir = Files.createTempDirectory("streamflow-plugin-busy").toFile()
        try {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val runtime = FakeRuntime { _, _, _ ->
                started.complete(Unit)
                release.await()
                listOf(
                    ScraperResult(
                        title = "Movie 1080p",
                        url = "https://cdn.example.com/movie.m3u8",
                        quality = "1080p",
                        provider = "Plugin",
                        type = "hls",
                    ),
                )
            }
            val manager = manager(tempDir, "plugin-busy-test", runtime)
            val provider = providerFor(manager, "plugin-busy-test")

            val first = async { provider.fetchOutcome() }
            withTimeout(3_000L) { started.await() }
            assertEquals(ProviderOutcome.Skipped("plugin-busy"), provider.fetchOutcome())

            release.complete(Unit)
            assertTrue(first.await() is ProviderOutcome.Success)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private suspend fun withTimeout(ms: Long, block: suspend () -> Unit) {
        kotlinx.coroutines.withTimeout(ms) { block() }
    }
}
