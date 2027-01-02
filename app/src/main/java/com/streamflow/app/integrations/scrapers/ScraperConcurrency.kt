package com.streamflow.app.integrations.scrapers

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs [block] for every item concurrently (bounded to [maxConcurrency]), each under its own [timeoutMs].
 * Non-null results are collected in completion order; as soon as [enough] says the collected list is sufficient
 * (or everything settled) the remaining work is cancelled and the list returned. When [overallTimeoutMs] is set,
 * collection stops at that deadline and returns any results already verified instead of dropping the whole batch.
 */
suspend fun <T, R : Any> parallelUntil(
    items: List<T>,
    timeoutMs: Long,
    maxConcurrency: Int = 6,
    enough: (List<R>) -> Boolean = { false },
    overallTimeoutMs: Long? = null,
    block: suspend (T) -> R?,
): List<R> {
    if (items.isEmpty()) return emptyList()
    return coroutineScope {
        val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
        val channel = Channel<R?>(items.size)
        val jobs = items.map { item ->
            launch {
                val result: R? = try {
                    semaphore.withPermit {
                        withTimeout(timeoutMs) { block(item) }
                    }
                } catch (_: TimeoutCancellationException) {
                    null
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                channel.send(result)
            }
        }
        val got = ArrayList<R>()
        suspend fun collect() {
            for (i in items.indices) {
                val r = channel.receive()
                if (r != null) got += r
                if (enough(got)) break
            }
        }
        if (overallTimeoutMs != null) {
            withTimeoutOrNull(overallTimeoutMs) { collect() }
        } else {
            collect()
        }
        jobs.forEach { it.cancel() }
        got
    }
}

/** String field, or null when missing / JSON null / blank (org.json's optString would return "null"). */
fun org.json.JSONObject.str(name: String): String? =
    if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }
