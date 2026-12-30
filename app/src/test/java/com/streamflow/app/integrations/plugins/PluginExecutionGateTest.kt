package com.streamflow.app.integrations.plugins

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginExecutionGateTest {

    @Test
    fun timeoutThrowsTypedTimeoutAndKeepsPluginBusyUntilWorkerExits() = runBlocking {
        val gate = PluginExecutionGate()
        val started = CountDownLatch(1)
        val release = AtomicBoolean(false)
        val exited = CountDownLatch(1)
        val interrupted = AtomicBoolean(false)

        val error = runCatching {
            gate.run("slow-plugin", 120L) {
                started.countDown()
                try {
                    while (!release.get()) {
                        try {
                            Thread.sleep(20L)
                        } catch (_: InterruptedException) {
                            interrupted.set(true)
                        }
                    }
                    "late"
                } finally {
                    exited.countDown()
                }
            }
        }.exceptionOrNull()

        assertTrue("expected PluginTimeoutException but got $error", error is PluginTimeoutException)
        assertTrue(started.await(1, TimeUnit.SECONDS))

        val busy = runCatching {
            gate.run("slow-plugin", 1_000L) { "overlap" }
        }.exceptionOrNull()
        assertTrue("timed-out worker must still block overlap: $busy", busy is PluginBusyException)

        release.set(true)
        assertTrue(exited.await(2, TimeUnit.SECONDS))
        assertTrue(interrupted.get())

        var third: String? = null
        val deadline = System.currentTimeMillis() + 2_000L
        while (third == null && System.currentTimeMillis() < deadline) {
            third = runCatching { gate.run("slow-plugin", 1_000L) { "third" } }.getOrNull()
            if (third == null) delay(10L)
        }
        assertEquals("third", third)
    }

    @Test
    fun callerCancellationInterruptsWorkerAndRethrowsCancellation() = runBlocking(kotlinx.coroutines.Dispatchers.Default) {
        val gate = PluginExecutionGate()
        val started = CountDownLatch(1)
        val release = AtomicBoolean(false)
        val interrupted = CompletableDeferred<Unit>()
        val exited = CountDownLatch(1)

        val job = launch {
            gate.run("cancel-plugin", 30_000L) {
                started.countDown()
                try {
                    while (!release.get()) {
                        try {
                            Thread.sleep(20L)
                        } catch (_: InterruptedException) {
                            interrupted.complete(Unit)
                        }
                    }
                } finally {
                    exited.countDown()
                }
            }
        }

        assertTrue(started.await(1, TimeUnit.SECONDS))
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        withTimeout(2_000L) { interrupted.await() }
        release.set(true)
        assertTrue(exited.await(2, TimeUnit.SECONDS))
    }

    @Test
    fun ioFailuresPropagateAndOtherFailuresBecomeTypedPluginErrors() = runBlocking {
        val gate = PluginExecutionGate()

        val io = runCatching {
            gate.run("io-plugin", 1_000L) { throw IOException("offline") }
        }.exceptionOrNull()
        assertTrue(io is IOException)
        assertFalse(io is PluginTimeoutException)
        assertEquals("offline", io?.message)

        val wrapped = runCatching {
            gate.run("bad-plugin", 1_000L) { throw IllegalStateException("bad script") }
        }.exceptionOrNull()
        assertTrue("expected PluginExecutionException but got $wrapped", wrapped is PluginExecutionException)
        assertTrue(wrapped?.cause is IllegalStateException)

        val ok = gate.run("ok-plugin", 1_000L) { listOf("ok") }
        assertEquals(listOf("ok"), ok)
    }
}
