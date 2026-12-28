package com.streamflow.app.integrations.plugins

import com.streamflow.app.integrations.scrapers.ScrapeRequest
import com.streamflow.app.integrations.scrapers.ScraperResult
import java.io.File

/** Executes one installed plugin file (QuickJS script or CloudStream DEX extension). */
interface PluginRuntime {
    val kind: PluginKind
    suspend fun execute(
        descriptor: PluginDescriptor,
        file: File,
        request: ScrapeRequest,
    ): List<ScraperResult>
}

/** Placeholder used when a runtime is unavailable (e.g. CloudStream on pure JVM unit tests). */
object DisabledPluginRuntime : PluginRuntime {
    override val kind: PluginKind = PluginKind.CLOUDSTREAM
    override suspend fun execute(
        descriptor: PluginDescriptor,
        file: File,
        request: ScrapeRequest,
    ): List<ScraperResult> = emptyList()
}
