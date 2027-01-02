package com.streamflow.app.integrations.scrapers

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ScraperConcurrencyTest {

    @Test
    fun overallTimeoutReturnsVerifiedPartialResultsAndCancelsSlowWork() = runTest {
        val results = parallelUntil(
            items = listOf(1, 2, 3),
            timeoutMs = 10_000L,
            maxConcurrency = 3,
            overallTimeoutMs = 100L,
        ) { item ->
            if (item == 1) {
                "fast-$item"
            } else {
                delay(5_000L)
                "slow-$item"
            }
        }

        assertEquals(listOf("fast-1"), results)
    }

    @Test
    fun enoughStopsEarlyWithoutWaitingForSlowItems() = runTest {
        val results = parallelUntil(
            items = listOf(1, 2, 3),
            timeoutMs = 10_000L,
            maxConcurrency = 3,
            enough = { it.size >= 1 },
        ) { item ->
            if (item == 1) {
                "fast-$item"
            } else {
                delay(5_000L)
                "slow-$item"
            }
        }

        assertEquals(listOf("fast-1"), results)
    }
}
