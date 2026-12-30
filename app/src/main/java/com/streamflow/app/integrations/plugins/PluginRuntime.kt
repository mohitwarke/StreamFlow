package com.streamflow.app.integrations.plugins

import com.streamflow.app.integrations.scrapers.ScrapeRequest
import com.streamflow.app.integrations.scrapers.ScraperResult
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeout

/** Executes one installed plugin file (QuickJS script or CloudStream DEX extension). */
interface PluginRuntime {
    val kind: PluginKind
    suspend fun execute(
        descriptor: PluginDescriptor,
        file: File,
        request: ScrapeRequest,
    ): List<ScraperResult>
}

/** Raised when a plugin exceeds its runtime budget (mapped to [ProviderOutcome.Timeout]). */
class PluginTimeoutException(message: String) : IOException(message)

/** Raised when a previous (possibly timed-out) run of the same plugin is still executing. */
class PluginBusyException(message: String) : IOException(message)

/** Raised when plugin code fails (mapped to a typed provider failure, never a silent empty result). */
class PluginExecutionException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Runs non-interruptible plugin code on a disposable daemon worker thread so callers can stop waiting
 * at the configured timeout without blocking the resolver. The timed-out worker is interrupted and the
 * plugin key stays marked busy until that worker actually exits, preventing overlapping copies.
 */
internal class PluginExecutionGate {
    private class Running {
        val result = CompletableDeferred<Any?>()
        @Volatile var thread: Thread? = null
        @Volatile var finished: Boolean = false
    }

    private class WorkerFailure(cause: Throwable) : RuntimeException(cause.message, cause)

    private val lock = Any()
    private val active = HashMap<String, Running>()

    suspend fun <T> run(key: String, timeoutMs: Long, block: () -> T): T {
        val running = Running()
        synchronized(lock) {
            val existing = active[key]
            if (existing != null && !existing.finished) {
                throw PluginBusyException("Plugin $key is still running from a previous request")
            }
            active[key] = running
        }
        val thread = Thread({
            try {
                running.result.complete(block())
            } catch (t: Throwable) {
                running.result.completeExceptionally(WorkerFailure(t))
            } finally {
                running.finished = true
                synchronized(lock) {
                    if (active[key] === running) active.remove(key)
                }
            }
        }, "streamflow-plugin-$key").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY - 1
        }
        running.thread = thread
        thread.start()

        return try {
            @Suppress("UNCHECKED_CAST")
            withTimeout(timeoutMs) { running.result.await() } as T
        } catch (e: TimeoutCancellationException) {
            thread.interrupt()
            if (!currentCoroutineContext().isActive) throw e
            throw PluginTimeoutException("Plugin $key timed out after ${timeoutMs}ms")
        } catch (e: CancellationException) {
            thread.interrupt()
            throw e
        } catch (e: Throwable) {
            val cause = if (e is WorkerFailure) e.cause ?: e else e
            when (cause) {
                is IOException -> throw cause
                else -> throw PluginExecutionException(cause.message ?: cause.javaClass.simpleName, cause)
            }
        }
    }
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
